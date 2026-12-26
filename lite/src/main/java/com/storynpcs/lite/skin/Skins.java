package com.storynpcs.lite.skin;

import com.destroystokyo.paper.event.player.PlayerConnectionCloseEvent;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDisplay.SkinSource;
import com.storynpcs.lite.entity.Viewers;
import io.papermc.paper.event.connection.configuration.AsyncPlayerConnectionConfigureEvent;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.resource.ResourcePackStatus;
import net.kyori.adventure.text.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Minecraft only shows skins that a player uploaded to Mojang, or pictures of a resource pack.
 * So the skins of all NPCs go into a small pack that every player is offered. Whoever does not
 * take it sees ordinary player skins instead.
 */
public final class Skins implements Listener {
    private static final UUID PACK = UUID.nameUUIDFromBytes("storynpcs:skins".getBytes(StandardCharsets.UTF_8));
    private static final int LOOK_FOR_CHANGES_TICKS = 100;
    private static final Duration LONGEST_WAIT = Duration.ofSeconds(15);
    private static final Duration LONGEST_QUESTION = Duration.ofMinutes(2);
    private static final Duration ZONE_IS_NEW = Duration.ofMinutes(1);
    private static final String COMES_WITH_THE_MOD = "assets/storynpcs/textures/entity/";
    private static final String NOT_A_SKIN = "goes without this skin: ";

    /** What the skins are made from. As long as it stays equal, so does the pack. */
    private record Sources(Map<NamespacedId, Path> painted, Map<NamespacedId, Long> paintedAt, Set<String> web,
                           Map<Path, Long> own) {}

    /** By player, the pictures that client has. Network threads ask too. */
    private static final Map<UUID, Set<Identifier>> WORN = new ConcurrentHashMap<>();

    /** Until when new skins go to everybody at once. */
    private static volatile long sendUntil = System.nanoTime();

    private final JavaPlugin plugin;
    private final Path pluginFile;
    private final Path ownSkins;
    private final Path fromWeb;
    private final Path packFile;
    private final Map<UUID, SkinPack> offered = new ConcurrentHashMap<>();
    private final Set<UUID> unanswered = ConcurrentHashMap.newKeySet();
    private final Set<String> complained = new LinkedHashSet<>();
    private volatile SkinPack pack;
    private Sources sources;
    private boolean working;

    public Skins(JavaPlugin plugin, Path pluginFile) {
        this.plugin = plugin;
        this.pluginFile = pluginFile;
        Path folder = plugin.getDataFolder().toPath();
        ownSkins = folder.resolve("skins");
        fromWeb = folder.resolve("cache").resolve("skins");
        packFile = folder.resolve("skins.zip");
    }

    public void open() throws IOException {
        Files.createDirectories(ownSkins);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        PackHost.open(() -> pack);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::lookForChanges, 1, LOOK_FOR_CHANGES_TICKS);
    }

    public void close() {
        PackHost.close();
        WORN.clear();
    }

    /** Whether this client can show that picture. */
    public static boolean has(UUID player, Identifier picture) {
        return WORN.getOrDefault(player, Set.of()).contains(picture);
    }

    /** A zone brings its own skins along, and whoever stands there wants to see its people as they are. */
    public static void zoneComes() { sendUntil = System.nanoTime() + ZONE_IS_NEW.toNanos(); }

    private static boolean wanted() { return Boolean.TRUE.equals(setting("skins.sendPack")); }

    private static Object setting(String name) { return ServerSettings.find(name).orElseThrow().get(); }

    // ---- to the players ----

    /**
     * Asks before the player is in the world. There the question cannot get lost behind another
     * window, and the game loads the pictures while nothing happens yet.
     */
    @EventHandler public void on(AsyncPlayerConnectionConfigureEvent event) {
        var connection = event.getConnection();
        UUID player = connection.getProfile().getId();
        SkinPack now = pack;
        if (player == null || !offer(player, now, connection.getAudience(), connection.getVirtualHost())) return;
        long end = System.nanoTime() + LONGEST_QUESTION.toNanos();
        try {
            while (isOpen(player) && connection.isConnected() && System.nanoTime() < end) Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Somebody who came in before the first pack was ready. */
    @EventHandler public void on(PlayerJoinEvent event) { offer(event.getPlayer()); }

    @EventHandler public void on(PlayerConnectionCloseEvent event) {
        WORN.remove(event.getPlayerUniqueId());
        offered.remove(event.getPlayerUniqueId());
        unanswered.remove(event.getPlayerUniqueId());
    }

    private boolean isOpen(UUID player) { return unanswered.contains(player); }

    /** Sends the skins of now to everybody whose client has others; returns to how many. */
    public int offerAll() {
        int count = 0;
        for (Player player : plugin.getServer().getOnlinePlayers()) if (offer(player)) count++;
        return count;
    }

    private boolean offer(Player player) {
        return offer(player.getUniqueId(), pack, player, player.getVirtualHost());
    }

    private boolean offer(UUID player, SkinPack now, Audience client, InetSocketAddress typed) {
        if (now == null || now.textures().isEmpty() || !wanted() || now.equals(offered.get(player))
                || !ClientVersion.showsPackSkins(player)) return false;
        String address = address(typed, now);
        if (address == null) {
            complain("The address players join by is not known here, so set skins.packUrl to send them the skins.");
            return false;
        }
        offered.put(player, now);
        unanswered.add(player);
        client.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                .packs(ResourcePackInfo.resourcePackInfo(PACK, URI.create(address), now.sha1()))
                .prompt(Component.text(net.minecraft.locale.Language.getInstance().getOrDefault("message.storynpcs.lite.skins")))
                .required(Boolean.TRUE.equals(setting("skins.required"))).replace(false)
                .callback((id, status, who) -> {
                    if (status.intermediate() || !now.equals(offered.get(player))) return;
                    answered(player, now, status, address);
                }).build());
        return true;
    }

    private void answered(UUID player, SkinPack skins, ResourcePackStatus status, String address) {
        if (status == ResourcePackStatus.SUCCESSFULLY_LOADED) WORN.put(player, skins.textures());
        else WORN.remove(player);
        if (status == ResourcePackStatus.FAILED_DOWNLOAD || status == ResourcePackStatus.INVALID_URL) {
            complain("A player could not download the skins from " + address + ". Behind a proxy such as Velocity, put "
                    + packFile + " on a web server and set skins.packUrl.");
        }
        unanswered.remove(player);
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            Player inGame = plugin.getServer().getPlayer(player);
            if (inGame != null) Viewers.refreshFor(((CraftPlayer) inGame).getHandle());
        });
    }

    /** What the player typed to get here also leads to the skins. */
    private static String address(InetSocketAddress typed, SkinPack pack) {
        String elsewhere = String.valueOf(setting("skins.packUrl"));
        if (!elsewhere.isBlank()) return elsewhere;
        if (typed == null) return null;
        String name = typed.getHostString().split("\0", 2)[0].replaceFirst("\\.$", "");
        return "http://" + (name.contains(":") ? "[" + name + "]" : name) + ":" + typed.getPort() + PackHost.path(pack);
    }

    // ---- from the NPCs ----

    private void lookForChanges() {
        StoryNpcs mod = StoryNpcsAccess.mod(MinecraftServer.getServer());
        if (working || !wanted() || mod == null || mod.getRegistry() == null || mod.getSkinSync() == null) return;
        Map<NamespacedId, Path> painted = new LinkedHashMap<>();
        var store = mod.getSkinSync().store();
        for (NamespacedId id : store.ids()) store.fileOf(id).ifPresent(file -> painted.put(id, file));
        Set<String> web = new LinkedHashSet<>();
        for (var npc : mod.getRegistry().getAllNpcs()) {
            var look = npc.getDisplay();
            if (look != null && look.getSkinSource() == SkinSource.URL && look.getSkinUrl() != null
                    && !look.getSkinUrl().isBlank()) web.add(look.getSkinUrl().trim());
        }
        working = true;
        Sources before = sources;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            Sources now = null;
            SkinPack made = null;
            try {
                now = new Sources(painted, times(painted), web, ownFiles());
                if (!now.equals(before)) made = make(now);
            } catch (IOException | RuntimeException e) {
                complain("The skins could not be put together: " + e);
            }
            Sources seen = now;
            SkinPack result = made;
            plugin.getServer().getScheduler().runTask(plugin, () -> done(seen, result));
        });
    }

    private void done(Sources seen, SkinPack made) {
        working = false;
        if (seen != null) sources = seen;
        if (made == null || pack != null && pack.sha1().equals(made.sha1())) return;
        boolean first = pack == null;
        pack = made;
        if (first || System.nanoTime() - sendUntil < 0) offerAll();
        else plugin.getLogger().info("The skins of NPCs changed. Players get them when they join, or now with /storynpcs skins.");
    }

    private static Map<NamespacedId, Long> times(Map<NamespacedId, Path> files) throws IOException {
        Map<NamespacedId, Long> times = new HashMap<>();
        for (var file : files.entrySet()) {
            if (Files.isRegularFile(file.getValue())) times.put(file.getKey(), Files.getLastModifiedTime(file.getValue()).toMillis());
        }
        return times;
    }

    private Map<Path, Long> ownFiles() throws IOException {
        Map<Path, Long> files = new LinkedHashMap<>();
        try (var all = Files.walk(ownSkins)) {
            for (Path file : all.filter(path -> path.toString().endsWith(".png")).sorted().toList()) {
                files.put(file, Files.getLastModifiedTime(file).toMillis());
            }
        }
        return files;
    }

    private SkinPack make(Sources from) throws IOException {
        Map<Identifier, byte[]> pictures = new HashMap<>();
        try (var jar = new JarFile(pluginFile.toFile())) {
            for (JarEntry entry : java.util.Collections.list(jar.entries())) {
                String name = entry.getName();
                if (!name.startsWith(COMES_WITH_THE_MOD) || !name.endsWith(".png")) continue;
                try (InputStream in = jar.getInputStream(entry)) {
                    pictures.put(SkinPack.own(withoutPng(name.substring(COMES_WITH_THE_MOD.length()))), in.readAllBytes());
                }
            }
        }
        for (Path file : from.own().keySet()) {
            String name = withoutPng(ownSkins.relativize(file).toString().replace('\\', '/'));
            Identifier id = SkinPack.own(name);
            if (id == null) complain("Rename " + file + ": only small letters, digits and _ - . work in the name of a skin.");
            else add(pictures, id, file.toString(), () -> Files.readAllBytes(file));
        }
        for (var skin : from.painted().entrySet()) {
            if (from.paintedAt().containsKey(skin.getKey())) {
                add(pictures, SkinPack.painted(skin.getKey()), skin.getValue().toString(), () -> Files.readAllBytes(skin.getValue()));
            }
        }
        for (String url : from.web()) add(pictures, SkinPack.fromWeb(url), url, () -> download(url));
        SkinPack made = SkinPack.of(pictures);
        Files.write(packFile, made.zip());
        return made;
    }

    private interface Picture { byte[] read() throws IOException; }

    private void add(Map<Identifier, byte[]> pictures, Identifier id, String where, Picture picture) {
        try {
            pictures.put(id, SkinPack.complete(picture.read()));
        } catch (IOException e) {
            complain("An NPC " + NOT_A_SKIN + where + ", because " + e.getMessage());
        }
    }

    private static String withoutPng(String name) { return name.substring(0, name.length() - ".png".length()); }

    /** Each address once; what is kept in the folder is not asked for again. */
    private byte[] download(String url) throws IOException {
        Path kept = fromWeb.resolve(SkinPack.sha1(url.getBytes(StandardCharsets.UTF_8)) + ".png");
        if (Files.isRegularFile(kept)) return Files.readAllBytes(kept);
        URI address = URI.create(url);
        if (!"https".equals(address.getScheme()) && !"http".equals(address.getScheme())) throw new IOException("it is no web address");
        try (var web = HttpClient.newBuilder().connectTimeout(LONGEST_WAIT).followRedirects(HttpClient.Redirect.NORMAL).build()) {
            var answer = web.send(HttpRequest.newBuilder(address).timeout(LONGEST_WAIT).build(), HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = answer.body()) {
                if (answer.statusCode() != 200) throw new IOException("the web server answered " + answer.statusCode());
                byte[] picture = body.readNBytes(com.storynpcs.domain.skin.SkinPng.MAX_BYTES + 1);
                SkinPack.complete(picture);
                Files.createDirectories(fromWeb);
                Files.write(kept, picture);
                return picture;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("the server is stopping");
        }
    }

    /** Each thing once, or the log would fill with it. */
    private void complain(String about) {
        synchronized (complained) {
            if (!complained.add(about)) return;
        }
        plugin.getLogger().warning(about);
    }
}
