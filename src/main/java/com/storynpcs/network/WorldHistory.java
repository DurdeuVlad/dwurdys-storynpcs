package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.history.FileHistory;
import com.storynpcs.history.FileHistory.Entry;
import com.storynpcs.history.FileHistory.Kind;
import com.storynpcs.service.FileRestorer;
import com.storynpcs.yaml.YamlDefinitionLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/** The earlier versions of a world's files for the people who run it: names them, and brings one back. */
public final class WorldHistory {

    /** What came of restoring. */
    public record Outcome(boolean success, Component message) {}

    private final MinecraftServer server;
    private final StoryNpcs mod;
    private final FileHistory history;

    public WorldHistory(MinecraftServer server, StoryNpcs mod) {
        this.server = server;
        this.mod = mod;
        this.history = Objects.requireNonNull(mod.getApplicationService().fileHistory(), "history");
    }

    /** Shown below what is wrong with files that somebody has just broken. */
    public static Component hint() {
        return Component.translatableEscape("message.storynpcs.earlier_versions",
                Component.literal("/storynpcs history").withStyle(style -> style.withColor(ChatFormatting.YELLOW)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/storynpcs history"))));
    }

    // ---- looking ----

    /** The files that have something to go back to, the last one changed first. */
    public List<Entry> changed() {
        return history.entries().stream().filter(entry -> entry.versions().size() > 1).toList();
    }

    /** One file with its versions, after looking whether somebody has just changed it by hand. */
    public Optional<Entry> entry(String file) {
        if (history.entry(file).isPresent()) history.before(history.pathOf(file));
        return history.entry(file);
    }

    /** The name in the history of what an entry of the StoryNPCs screen is, or was, made of. */
    Optional<String> fileOf(String type, NamespacedId id) {
        return mod.getLoader().getDefinitionFiles(type, id).stream().findFirst().flatMap(history::nameOf)
                .or(() -> lostFileOf(type, id)).filter(WorldHistory::fitsTheScreen);
    }

    /** The file that had this in it before it was deleted, or broken by hand. */
    private Optional<String> lostFileOf(String type, NamespacedId id) {
        Pattern itsId = Pattern.compile("^id: *[\"']?" + Pattern.quote(id.toString()) + "[\"']? *(#.*)?$", Pattern.MULTILINE);
        return history.entries().stream().filter(entry -> entry.file().startsWith(type + "/"))
                .filter(entry -> itsId.matcher(newestText(entry)).find()).map(Entry::file).findFirst();
    }

    /** What stands in the newest version that is one; empty when it cannot be read. */
    private String newestText(Entry entry) {
        var version = entry.versions().stream().filter(one -> one.kind() != Kind.DELETED).findFirst();
        if (version.isEmpty()) return "";
        try {
            return new String(history.read(entry.file(), version.get().number()), StandardCharsets.UTF_8);
        } catch (IOException gone) {
            return "";
        }
    }

    /** A file in a very long path is for the command only: its name would not travel. */
    private static boolean fitsTheScreen(String file) { return file.length() <= MutationProtocolCodecs.MAX_ID_CHARS; }

    static String typeOf(WorldSection section) {
        return switch (section) {
            case NPCS -> "npcs";
            case TRAVEL -> "transports";
            case REGIONS -> "regions";
            case BOARDS -> "boards";
            case DUNGEONS -> "dungeons";
            case TITLES -> "titles";
            case SITES -> "sites";
            case CHECKS -> "checks";
            case SPAWNERS -> "spawners";
            case WILD -> "naturalspawns";
            case SCENES -> "scenes";
            case EVENTS -> "events";
            case RECIPES -> "recipes";
            case DIALOGUES -> "dialogues";
            case QUESTS -> "quests";
            case FACTIONS -> "factions";
            case PLAYERS, HISTORY -> throw new IllegalArgumentException(section + " is not made of files");
        };
    }

    List<ClientboundWorldListPayload.Row> rows() {
        var definitions = mod.getLoader().definitionsByFile();
        Instant now = Instant.now();
        return changed().stream().filter(entry -> fitsTheScreen(entry.file())).map(entry -> new ClientboundWorldListPayload.Row(entry.file(),
                name(entry.file(), definitions), WorldEntries.joined(kind(entry.file()), happened(entry.newest(), now),
                        text("versions", entry.versions().stream().filter(one -> one.kind() != Kind.DELETED).count())),
                entry.isDeleted())).toList();
    }

    public Component name(String file) { return name(file, mod.getLoader().definitionsByFile()); }

    private Component name(String file, Map<Path, YamlDefinitionLoader.Single> definitions) {
        var found = definitions.get(history.pathOf(file));
        String title = found == null ? null : titleOf(found);
        if (title == null || title.isBlank()) title = writtenTitle(file);
        if (title != null && !title.isBlank()) return Component.literal(title);
        String name = file.substring(file.lastIndexOf('/') + 1, file.lastIndexOf('.'));
        // The files of ids that are no file names, such as other@mill%2Fmiller.
        name = name.substring(name.indexOf('@') + 1).replace("%2F", "/");
        name = name.substring(name.lastIndexOf('/') + 1).replace('_', ' ').trim();
        return Component.literal(name.isEmpty() ? file : Character.toUpperCase(name.charAt(0)) + name.substring(1));
    }

    private String titleOf(YamlDefinitionLoader.Single found) {
        var registry = mod.getRegistry();
        NamespacedId id = found.id();
        return switch (found.type()) {
            case "npcs" -> registry.getNpc(id).filter(npc -> npc.getDisplay() != null)
                    .map(npc -> npc.getDisplay().getName()).orElse(null);
            case "dialogues" -> registry.getDialogue(id).map(one -> one.getTitle()).orElse(null);
            case "quests" -> registry.getQuest(id).map(one -> one.getTitle()).orElse(null);
            case "factions" -> registry.getFaction(id).map(one -> one.getName()).orElse(null);
            case "transports" -> registry.getTransportLocation(id).map(one -> one.getName()).orElse(null);
            case "regions" -> registry.getRegion(id).map(one -> one.getName()).orElse(null);
            case "titles" -> registry.getTitle(id).map(one -> one.getName()).orElse(null);
            case "checks" -> registry.getCheck(id).map(one -> one.getName()).orElse(null);
            case "boards" -> registry.getBoard(id).map(one -> one.getName()).orElse(null);
            case "dungeons" -> registry.getDungeon(id).map(one -> one.getName()).orElse(null);
            case "sites" -> registry.getSite(id).map(one -> one.getName()).orElse(null);
            case "events" -> registry.getEvent(id).map(one -> one.getName()).orElse(null);
            default -> null;
        };
    }

    /** What stands in the file: for things that are deleted or broken, and called npc_7.yaml. */
    private String writtenTitle(String file) {
        String folder = file.substring(0, Math.max(0, file.indexOf('/')));
        Pattern title = switch (folder) {
            case "npcs" -> NAME_INSIDE;
            case "dialogues", "quests" -> TITLE;
            case "factions", "transports", "scenes", "recipes", "animations", "regions", "titles", "checks", "boards", "events" -> NAME;
            default -> null;
        };
        if (title == null) return null;
        var found = title.matcher(history.entry(file).map(this::newestText).orElse(""));
        return found.find() ? found.group(1).trim() : null;
    }

    private static final Pattern NAME = title("^name");
    private static final Pattern TITLE = title("^title");
    private static final Pattern NAME_INSIDE = title("^ +name");

    private static Pattern title(String key) {
        return Pattern.compile(key + ": *[\"']?([^\"'#\\r\\n]+)", Pattern.MULTILINE);
    }

    /** What sort of thing a file is, such as "NPC". */
    static Component kind(String file) {
        int end = file.indexOf('/');
        String folder = end < 0 ? "" : file.substring(0, end).toLowerCase(Locale.ROOT);
        return FOLDERS.contains(folder) ? text("kind." + folder) : text("kind.file");
    }

    static final List<String> FOLDERS = List.of("npcs", "dialogues", "factions", "quests", "transports", "regions", "titles", "checks", "events", "boards", "dungeons", "sites", "templates",
            "spawners", "worldtools", "recipes", "scenes", "transforms", "naturalspawns", "guilayouts", "presets",
            "scripts", "animations", "skins", FileRestorer.BUILDINGS);

    /** "changed 5 min ago by Vlad". */
    public static Component happened(FileHistory.Version version, Instant now) {
        String key = "happened." + version.kind().name().toLowerCase(Locale.ROOT);
        Component ago = ago(Duration.between(version.at(), now));
        return version.author().isEmpty() ? text(key, ago) : text(key + ".by", ago, version.author());
    }

    private static Component ago(Duration time) {
        if (time.toMinutes() < 1) return text("ago.now");
        if (time.toHours() < 1) return text("ago.minutes", time.toMinutes());
        if (time.toDays() < 1) return text("ago.hours", time.toHours());
        return text("ago.days", time.toDays());
    }

    static Component text(String key, Object... args) { return WorldEntries.text("history." + key, args); }

    /** What restoring this version would do. */
    public FileRestorer.Comparison compare(String file, int number) throws IOException {
        return mod.getApplicationService().compareFile(file, number);
    }

    // ---- bringing back ----

    /** Puts a version back in use and shows it to everybody in the world. */
    public Outcome restore(String file, int number, String actorType, int permissionLevel) {
        Component name = name(file);
        // What a spawner has put into the world belongs to it only as long as it spawns the same.
        var before = mod.getLoader().definitionsByFile().get(history.pathOf(file));
        NamespacedId spawned = before == null ? null : spawnedBy(before.type(), before.id());
        FileRestorer.Restored restored = mod.getApplicationService().restoreFile(file, number, actorType, permissionLevel);
        if (restored.result().hasErrors()) {
            var error = restored.result().getErrors().get(0);
            return new Outcome(false, "RESTORE_IN_USE".equals(error.code()) ? text("in_use")
                    : text("refused", name, error.message()));
        }
        switch (restored.type()) {
            case "npcs" -> refresh(restored.id());
            case "recipes" -> mod.getApplicationService().notifyRecipesLoaded("restore");
            case "scripts" -> mod.getScriptRuntime().reload(mod.getRegistry().getAllScripts());
            case "skins" -> mod.getSkinSync().refresh(server);
            case "spawners", "naturalspawns", "scenes" -> {
                if (spawned != null && !spawned.equals(spawnedBy(restored.type(), restored.id()))) {
                    family(restored.type()).gone().accept(restored.id());
                }
            }
            default -> { }
        }
        return new Outcome(true, text("done", name(file), kind(file)));
    }

    private void refresh(NamespacedId npcId) {
        for (var level : server.getAllLevels()) {
            for (Entity entity : com.google.common.collect.Lists.newArrayList(level.getAllEntities())) {
                if (entity instanceof StoryNpcEntity npc && npcId.toString().equals(npc.getDefinitionId())) {
                    npc.applyDefinition();
                }
            }
        }
    }

    private WorldEntries.Family<?> family(String type) {
        return new WorldEntries(server, mod).of(switch (type) {
            case "spawners" -> WorldSection.SPAWNERS;
            case "naturalspawns" -> WorldSection.WILD;
            default -> WorldSection.SCENES;
        });
    }

    private NamespacedId spawnedBy(String type, NamespacedId id) {
        return List.of("spawners", "naturalspawns", "scenes").contains(type) ? spawnedBy(family(type), id) : null;
    }

    private static <T> NamespacedId spawnedBy(WorldEntries.Family<T> family, NamespacedId id) {
        return family.find(id).map(family.spawns()).orElse(null);
    }

    // ---- the screen ----

    public ClientboundHistoryPayload versions(Entry entry) {
        List<ClientboundHistoryPayload.Row> rows = new ArrayList<>();
        for (FileHistory.Version version : entry.versions()) {
            rows.add(new ClientboundHistoryPayload.Row(version.number(), version.at().toEpochMilli(),
                    text("did." + version.kind().name().toLowerCase(Locale.ROOT) + (version.author().isEmpty() ? "" : ".by"),
                            version.author()), version.kind() != Kind.DELETED));
        }
        return new ClientboundHistoryPayload(entry.file(), name(entry.file()), kind(entry.file()), rows);
    }
}
