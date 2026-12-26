package com.storynpcs.lite;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueSession;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.persistence.TradeStateRepository;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.PlayerPurchaseEvent;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.Merchant;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Scoreboard;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.jar.JarFile;
import java.util.logging.Level;

/** Joins the quest and dialogue rules to a Paper server. */
public final class StoryNpcsLitePlugin extends JavaPlugin implements Listener {
    private final Settings settings = new Settings();
    private Messages messages;
    private final DefinitionRegistry registry = new DefinitionRegistry();
    private final Map<UUID, DialogueSession> talking = new HashMap<>();
    private final Map<UUID, Scoreboard> sidebars = new HashMap<>();
    private final Map<UUID, List<Component>> shown = new HashMap<>();
    private NamespacedKey npcKey;
    private NamespacedKey homeKey;
    private ProgressionRepository progress;
    private LiteQuests quests;
    private LiteDialogues dialogues;
    private LiteShops shops;
    private Respawns respawns;
    private final Map<Merchant, List<LiteShops.Offer>> openShops = new WeakHashMap<>();

    @Override public void onEnable() {
        npcKey = new NamespacedKey(this, "npc");
        homeKey = new NamespacedKey(this, "home");
        saveDefaultConfig();
        if (!Files.exists(getDataFolder().toPath().resolve("messages.yml"))) saveResource("messages.yml", false);
        messages = new Messages(standardMessages());
        loadSettings();
        try {
            copyStarterPack();
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Could not write the starter pack", e);
        }
        load();
        progress = new ProgressionRepository(getDataFolder().toPath().resolve("players"));
        quests = new LiteQuests(registry, progress, Clock.systemUTC(), getLogger());
        shops = new LiteShops(registry, quests, new TradeStateRepository(getDataFolder().toPath().resolve("shops")));
        dialogues = new LiteDialogues(registry, quests, shops, getLogger());
        respawns = new Respawns(getDataFolder().toPath().resolve("respawns.yml").toFile(), getLogger());
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::everySecond, 20, 20);
        getServer().getOnlinePlayers().forEach(player -> quests.resume(wrap(player)));
    }

    @Override public void onDisable() {
        getServer().getOnlinePlayers().forEach(this::hideSidebar);
    }

    private YamlConfiguration standardMessages() {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(getResource("messages.yml"), StandardCharsets.UTF_8));
    }

    /** Throws when the file can't be read, so that nobody saves an empty one over it. */
    private YamlConfiguration read(String name) throws IOException, InvalidConfigurationException {
        YamlConfiguration out = new YamlConfiguration();
        out.load(getDataFolder().toPath().resolve(name).toFile());
        return out;
    }

    /** Reads config.yml and messages.yml. Of a file with a mistake in it, what was running stays. */
    private boolean loadSettings() {
        boolean fine = true;
        try {
            settings.read(read("config.yml")::get, getLogger()::warning);
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().log(Level.SEVERE, "config.yml was not loaded", e);
            fine = false;
        }
        try {
            messages.use(read("messages.yml"), standardMessages());
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().log(Level.SEVERE, "messages.yml was not loaded", e);
            fine = false;
        }
        return fine;
    }

    /** Shows changed settings, texts and NPC files to everyone who is online. */
    private void refreshAll() {
        Bukkit.getWorlds().forEach(world -> refresh(world.getEntities()));
        for (Player player : getServer().getOnlinePlayers()) {
            hideSidebar(player);
            sidebar(player);
        }
    }

    private Path definitions() {
        return getDataFolder().toPath().resolve("definitions");
    }

    private void copyStarterPack() throws IOException {
        if (Files.exists(definitions())) return;
        try (JarFile jar = new JarFile(getFile())) {
            for (var entry : (Iterable<java.util.jar.JarEntry>) jar.stream()::iterator) {
                if (entry.isDirectory() || !entry.getName().startsWith("definitions/")) continue;
                Path to = getDataFolder().toPath().resolve(entry.getName());
                Files.createDirectories(to.getParent());
                try (InputStream in = jar.getInputStream(entry)) {
                    Files.copy(in, to);
                }
            }
        }
    }

    /** Reads all files. With a mistake in them the pack that was running stays. */
    private boolean load() {
        DefinitionRegistry fresh = new DefinitionRegistry();
        ValidationResult result;
        try {
            result = new YamlDefinitionLoader(fresh).loadDirectory(definitions());
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Could not read " + definitions(), e);
            return false;
        }
        if (!result.isValid()) {
            getLogger().severe("The files have mistakes and were not loaded:\n" + result.formatReport());
            return false;
        }
        registry.clear();
        registry.copyFrom(fresh);
        getLogger().info("Loaded " + registry.getAllNpcs().size() + " NPCs, " + registry.getAllDialogues().size()
                + " dialogues, " + registry.getAllQuests().size() + " quests");
        List<String> missing = LiteCheck.missing(registry);
        if (!missing.isEmpty()) {
            getLogger().warning("Only in the full StoryNPCs mod, left out here:\n  " + String.join("\n  ", missing));
        }
        return true;
    }

    private QuestPlayer wrap(Player player) {
        return new BukkitQuestPlayer(player, registry, settings, messages);
    }

    // ---- NPCs ----

    private String npcId(Entity entity) {
        return entity.getPersistentDataContainer().get(npcKey, PersistentDataType.STRING);
    }

    private NpcDefinition npc(Entity entity) {
        String id = npcId(entity);
        return id == null ? null : QuestWords.id(id).flatMap(registry::getNpc).orElse(null);
    }

    /** Talkers stand still as mannequins. NPCs that attack on sight get the body and the wits of a zombie. */
    private Entity spawn(NpcDefinition npc, Location at) {
        boolean fighter = npc.getAi().isAttackOnSight();
        Class<? extends LivingEntity> body = fighter ? Zombie.class : Mannequin.class;
        return at.getWorld().spawn(at, body, entity -> {
            entity.getPersistentDataContainer().set(npcKey, PersistentDataType.STRING, npc.getId().toString());
            entity.getPersistentDataContainer().set(homeKey, PersistentDataType.STRING,
                    at.getX() + " " + at.getY() + " " + at.getZ() + " " + at.getYaw());
            entity.setPersistent(true);
            dress(entity, npc);
            set(entity, Attribute.MAX_HEALTH, npc.getStats().getMaxHealth());
            entity.setHealth(entity.getAttribute(Attribute.MAX_HEALTH).getValue());
            if (entity instanceof Zombie zombie) {
                zombie.setBaby(npc.getDisplay().getModelSize() < 5);
                zombie.setShouldBurnInDay(false);
                zombie.setCanPickupItems(false);
                set(zombie, Attribute.ATTACK_DAMAGE, npc.getStats().getAttackDamage());
                set(zombie, Attribute.FOLLOW_RANGE, npc.getStats().getAggroRange());
                set(zombie, Attribute.SPAWN_REINFORCEMENTS, 0);
            }
        });
    }

    /** Where an admin placed the NPC, however far it ran since. */
    private Location home(Entity entity) {
        String home = entity.getPersistentDataContainer().get(homeKey, PersistentDataType.STRING);
        if (home == null) return entity.getLocation();
        String[] p = home.split(" ");
        return new Location(entity.getWorld(), Double.parseDouble(p[0]), Double.parseDouble(p[1]),
                Double.parseDouble(p[2]), Float.parseFloat(p[3]), 0);
    }

    private static void set(LivingEntity entity, Attribute attribute, double value) {
        var instance = entity.getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    private void dress(LivingEntity entity, NpcDefinition npc) {
        var display = npc.getDisplay();
        entity.customName(Component.text(display.getName()));
        entity.setCustomNameVisible(display.isShowName());
        entity.setRemoveWhenFarAway(false);
        if (entity instanceof Mannequin mannequin) {
            mannequin.setImmovable(true);
            mannequin.setInvulnerable(true);
            mannequin.setDescription(display.getTitle().isBlank() ? null : Component.text(display.getTitle()));
            mannequin.setProfile(settings.on(Settings.SKINS) && !display.getSkinTexture().isBlank()
                    ? ResolvableProfile.resolvableProfile()
                            .skinPatch(patch -> patch.body(BukkitQuestPlayer.skinKey(display.getSkinTexture()))).build()
                    : Mannequin.defaultProfile());
        }
        var equipment = entity.getEquipment();
        if (npc.getInventory() == null || equipment == null) return;
        npc.getInventory().getEquipment().forEach((slot, item) -> {
            EquipmentSlot to = switch (slot.name()) {
                case "RIGHT_HAND" -> EquipmentSlot.HAND;
                case "LEFT_HAND" -> EquipmentSlot.OFF_HAND;
                case "HEAD", "CHEST", "LEGS", "FEET" -> EquipmentSlot.valueOf(slot.name());
                default -> null;
            };
            NamespacedKey key = item == null || item.itemId() == null ? null
                    : NamespacedKey.fromString(item.itemId().toString());
            var material = key == null ? null : Registry.MATERIAL.get(key);
            if (to == null || material == null || !material.isItem() || material.isAir()) return;
            equipment.setItem(to, ItemStack.of(material));
            if (entity instanceof Zombie) equipment.setDropChance(to, 0);
        });
    }

    /** NPCs placed earlier take over what changed in their file: name, skin and equipment. */
    private void refresh(Iterable<? extends Entity> entities) {
        for (Entity entity : entities) {
            NpcDefinition npc = npc(entity);
            if (npc != null && entity instanceof LivingEntity living) dress(living, npc);
        }
    }

    @EventHandler public void onEntitiesLoad(EntitiesLoadEvent event) {
        refresh(event.getEntities());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(PlayerInteractEntityEvent event) {
        NpcDefinition npc = npc(event.getRightClicked());
        if (npc == null) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND || event.getPlayer().getGameMode() == GameMode.SPECTATOR) return;
        Player player = event.getPlayer();
        if (settings.on(Settings.TURN)) {
            Location face = event.getRightClicked().getLocation();
            face.setDirection(player.getLocation().subtract(face).toVector());
            event.getRightClicked().setRotation(face.getYaw(), 0);
        }
        QuestPlayer who = wrap(player);
        // First the talk, so that a dialogue already knows a quest that was handed in just now.
        quests.talkedTo(who, npc.getId().toString());
        dialogues.open(who, npc, event.getRightClicked().getUniqueId())
                .ifPresentOrElse(session -> show(player, session, npc), () -> openShop(player, npc));
        sidebar(player);
    }

    @EventHandler public void onDeath(EntityDeathEvent event) {
        LivingEntity victim = event.getEntity();
        NpcDefinition npc = npc(victim);
        if (npc != null) {
            event.getDrops().clear();
            event.setDroppedExp(npc.getStats().getXpReward());
            int seconds = npc.getStats().getRespawnTimeSeconds();
            if (seconds > 0 && settings.on(Settings.RESPAWNING)) respawns.add(npc.getId().toString(), home(victim), seconds);
        }
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;
        quests.killed(wrap(killer), victim.getType().getKey().toString(), tag -> hasTag(victim.getType(), tag),
                npc == null ? null : npc.getId().toString(),
                npc == null || npc.getFactionId() == null ? null : npc.getFactionId().toString());
        sidebar(killer);
    }

    private static boolean hasTag(EntityType type, String id) {
        NamespacedKey key = NamespacedKey.fromString(id);
        Tag<EntityType> tag = key == null ? null : Bukkit.getTag(Tag.REGISTRY_ENTITY_TYPES, key, EntityType.class);
        return tag != null && tag.isTagged(type);
    }

    // ---- conversations ----

    private void show(Player player, DialogueSession session, NpcDefinition npc) {
        var node = session.getCurrentNode();
        talking.put(player.getUniqueId(), session);
        if (node.getSound() != null && !node.getSound().isBlank()) player.playSound(player, node.getSound(), 1, 1);
        int width = settings.amount(Settings.WIDTH);
        List<ActionButton> buttons = new ArrayList<>();
        for (DialogueEdge edge : dialogues.options(wrap(player), npc, session)) {
            buttons.add(ActionButton.builder(Component.text(personal(edge.getText(), player))).width(width)
                    .action(DialogAction.customClick((response, audience) -> choose(player, session, edge, npc),
                            ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(10)).build()))
                    .build());
        }
        String speaker = node.getSpeaker() == null || node.getSpeaker().isBlank()
                ? npc.getDisplay().getName() : node.getSpeaker();
        player.showDialog(Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text(speaker)).pause(false)
                        .body(List.of(DialogBody.plainMessage(Component.text(personal(node.getText(), player)), width)))
                        .build())
                .type(buttons.isEmpty()
                        ? DialogType.notice(ActionButton.builder(Component.translatable("gui.done")).build())
                        : DialogType.multiAction(buttons).columns(1).build())));
        if (buttons.isEmpty()) talking.remove(player.getUniqueId(), session);
    }

    /** A click from the player's window. An old window, or one opened from too far away, does nothing. */
    private void choose(Player player, DialogueSession session, DialogueEdge edge, NpcDefinition npc) {
        double reach = settings.amount(Settings.REACH);
        if (!player.isOnline() || talking.get(player.getUniqueId()) != session) return;
        Entity speaker = Bukkit.getEntity(session.getNpcEntityUuid());
        if (speaker == null || !speaker.getWorld().equals(player.getWorld())
                || speaker.getLocation().distanceSquared(player.getLocation()) > reach * reach) {
            talking.remove(player.getUniqueId());
            return;
        }
        var next = dialogues.choose(wrap(player), npc, session, edge);
        boolean toShop = edge.getActions() != null && edge.getActions().stream().anyMatch(LiteDialogues::opensShop);
        talking.remove(player.getUniqueId(), session);
        if (toShop && next.isPresent()) {
            player.closeDialog();
            openShop(player, npc);
        } else {
            next.ifPresentOrElse(s -> show(player, s, npc), player::closeDialog);
        }
        sidebar(player);
    }

    private static String personal(String text, Player player) {
        return text == null ? "" : text.replace("@player", player.getName());
    }

    // ---- shops ----

    private void openShop(Player player, NpcDefinition npc) {
        if (!shops.hasShop(npc)) return;
        if (!settings.on(Settings.SHOPS)) {
            player.sendMessage(messages.get("shopClosed"));
            return;
        }
        List<LiteShops.Offer> offers = new ArrayList<>();
        List<MerchantRecipe> recipes = new ArrayList<>();
        try {
            for (LiteShops.Offer offer : shops.offers(wrap(player), npc, gameTime())) {
                TradeListing l = offer.listing();
                ItemStack result = item(l.getOfferItemId(), l.getOfferCount());
                ItemStack price = item(l.getPriceItemId(), l.getPriceCount());
                ItemStack second = l.hasTwoInputs() ? item(l.getSecondaryPriceItemId(), l.getSecondaryPriceCount()) : null;
                if (result == null || price == null || l.hasTwoInputs() && second == null) {
                    getLogger().warning("Shop of " + npc.getId() + ": unknown item, or more than one stack of it, in the offer " + l.ensureStableId());
                    continue;
                }
                MerchantRecipe recipe = new MerchantRecipe(result, offer.sold(),
                        l.getMaxUses() > 0 ? l.getMaxUses() : Integer.MAX_VALUE, false);
                recipe.addIngredient(price);
                if (second != null) recipe.addIngredient(second);
                recipes.add(recipe);
                offers.add(offer);
            }
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "The shop of " + npc.getId() + " can't read its stock", e);
            return;
        }
        if (recipes.isEmpty()) {
            player.sendMessage(messages.get("shopEmpty"));
            return;
        }
        String name = npc.getTrader().getMarketName();
        Merchant merchant = Bukkit.createMerchant();
        merchant.setRecipes(recipes);
        openShops.put(merchant, offers);
        MenuType.MERCHANT.builder().merchant(merchant).checkReachable(false)
                .title(Component.text(name == null || name.isBlank() ? npc.getDisplay().getName() : name))
                .build(player).open();
    }

    private static ItemStack item(String id, int amount) {
        NamespacedKey key = id == null ? null : NamespacedKey.fromString(id.trim());
        var material = key == null ? null : Registry.MATERIAL.get(key);
        if (material == null || !material.isItem() || material.isAir()) return null;
        int count = Math.max(1, amount);
        return count > material.getMaxStackSize() ? null : ItemStack.of(material, count);
    }

    private static long gameTime() {
        return Bukkit.getWorlds().getFirst().getGameTime();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPurchase(PlayerPurchaseEvent event) {
        List<LiteShops.Offer> offers = openShops.get(event.getMerchant());
        if (offers == null) return;
        Player player = event.getPlayer();
        LiteShops.Offer offer = offers.stream().filter(o -> matches(o.listing(), event.getTrade())).findFirst().orElse(null);
        boolean sold = false;
        try {
            sold = settings.on(Settings.SHOPS) && offer != null && shops.sell(wrap(player), offer, gameTime());
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Could not write the stock of a shop", e);
        }
        if (sold) return;
        event.setCancelled(true);
        player.sendMessage(messages.get(settings.on(Settings.SHOPS) ? "shopSoldOut" : "shopClosed"));
        getServer().getScheduler().runTask(this, () -> player.closeInventory());
    }

    private static boolean matches(TradeListing l, MerchantRecipe recipe) {
        List<ItemStack> price = recipe.getIngredients();
        ItemStack second = price.size() > 1 && !price.get(1).isEmpty() ? price.get(1) : null;
        return recipe.getResult().equals(item(l.getOfferItemId(), l.getOfferCount()))
                && !price.isEmpty() && price.getFirst().equals(item(l.getPriceItemId(), l.getPriceCount()))
                && java.util.Objects.equals(second,
                        l.hasTwoInputs() ? item(l.getSecondaryPriceItemId(), l.getSecondaryPriceCount()) : null)
                && recipe.getMaxUses() == (l.getMaxUses() > 0 ? l.getMaxUses() : Integer.MAX_VALUE);
    }

    // ---- tracker ----

    private void everySecond() {
        if (settings.on(Settings.RESPAWNING)) respawns.due((id, place) -> QuestWords.id(id).flatMap(registry::getNpc).ifPresent(npc -> spawn(npc, place)));
        for (Player player : getServer().getOnlinePlayers()) {
            if (!player.isDead() && player.getGameMode() != GameMode.SPECTATOR) quests.scan(wrap(player));
            sidebar(player);
        }
    }

    private void sidebar(Player player) {
        if (!settings.on(Settings.SIDEBAR)) return;
        QuestPlayer who = wrap(player);
        List<Component> lines = new ArrayList<>();
        for (LiteQuests.Active active : quests.active(who).stream().limit(settings.amount(Settings.SIDEBAR_QUESTS)).toList()) {
            lines.add(messages.get("sidebarQuest", Messages.word("quest", active.quest().getTitle())));
            LiteQuests.objectives(active.quest()).stream()
                    .limit(settings.amount(Settings.SIDEBAR_OBJECTIVES)).forEach(o -> {
                int count = quests.visibleCount(who, active, o);
                lines.add(Component.text(" ").append(QuestWords.progress(o, count, registry, messages)
                        .colorIfAbsent(count >= o.getRequiredCount() ? NamedTextColor.GREEN : NamedTextColor.WHITE)));
            });
        }
        if (lines.equals(shown.getOrDefault(player.getUniqueId(), List.of()))) return;
        if (lines.isEmpty()) {
            hideSidebar(player);
            return;
        }
        shown.put(player.getUniqueId(), lines);
        Scoreboard board = sidebars.computeIfAbsent(player.getUniqueId(),
                id -> Bukkit.getScoreboardManager().getNewScoreboard());
        var old = board.getObjective("quests");
        if (old != null) old.unregister();
        var objective = board.registerNewObjective("quests", Criteria.DUMMY,
                messages.get("sidebarTitle"));
        objective.numberFormat(NumberFormat.blank());
        for (int i = 0; i < lines.size(); i++) {
            var score = objective.getScore("line" + i);
            score.setScore(lines.size() - i);
            score.customName(lines.get(i));
        }
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        player.setScoreboard(board);
    }

    private void hideSidebar(Player player) {
        shown.remove(player.getUniqueId());
        Scoreboard board = sidebars.remove(player.getUniqueId());
        if (board != null && player.getScoreboard().equals(board)) {
            player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        quests.resume(wrap(event.getPlayer()));
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        talking.remove(id);
        shown.remove(id);
        sidebars.remove(id);
        progress.unload(id);
    }

    // ---- command ----

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String what = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (what) {
            case "list" -> sender.sendMessage("NPCs: " + String.join(", ",
                    registry.getAllNpcs().stream().map(n -> n.getId().toString()).sorted().toList()));
            case "reload" -> {
                boolean loaded = loadSettings() & load();
                refreshAll();
                sender.sendMessage(loaded ? "Files loaded." : "Mistakes in the files. The old ones stay, see the server log.");
            }
            case "config" -> config(sender, args);
            case "remove" -> {
                if (!(sender instanceof Player player)) return tell(sender, "Only in the game: look at the NPC.");
                Entity target = player.getTargetEntity(8);
                if (target == null || npcId(target) == null) return tell(sender, "Look at an NPC first.");
                target.remove();
                sender.sendMessage("Removed " + target.getName() + ".");
            }
            case "spawn" -> {
                NpcDefinition npc = args.length < 2 ? null
                        : QuestWords.id(args[1]).flatMap(registry::getNpc).orElse(null);
                if (npc == null) return tell(sender, "Which one? See /storynpcs list.");
                Location at;
                if (args.length >= 5) {
                    try {
                        at = new Location(sender instanceof Player p ? p.getWorld() : Bukkit.getWorlds().getFirst(),
                                Double.parseDouble(args[2]), Double.parseDouble(args[3]), Double.parseDouble(args[4]),
                                args.length > 5 ? Float.parseFloat(args[5]) : 0, 0);
                    } catch (NumberFormatException e) {
                        return tell(sender, "The place needs numbers: x y z, and the way to look if you like.");
                    }
                } else if (sender instanceof Player player) {
                    at = player.getLocation();
                    at.setPitch(0);
                } else {
                    return tell(sender, "From the console, add the place: x y z.");
                }
                spawn(npc, at);
                sender.sendMessage("Placed " + npc.getDisplay().getName() + ".");
            }
            default -> { return false; }
        }
        return true;
    }

    private void config(CommandSender sender, String[] args) {
        String what = args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT);
        if (what.isEmpty()) {
            sender.sendMessage("Settings, * means changed. Change one with /storynpcs config set <key> <value>.");
            for (Settings.Key key : Settings.ALL) {
                Object now = settings.get(key);
                sender.sendMessage((now.equals(key.standard()) ? "  " : "* ") + key.path() + " = " + now);
            }
            return;
        }
        Settings.Key key = args.length < 3 ? null : Settings.find(args[2]);
        boolean set = what.equals("set");
        if (key == null || !set && !what.equals("get") && !what.equals("reset") || set && args.length < 4) {
            sender.sendMessage("Use /storynpcs config, config get <key>, config set <key> <value> or config reset <key>.");
            return;
        }
        if (what.equals("get")) {
            sender.sendMessage(key.path() + " = " + settings.get(key) + ". Default " + key.standard()
                    + ", can be " + key.allowed() + ".");
            return;
        }
        Object value = set ? key.parse(args[3]) : key.standard();
        if (value == null) {
            sender.sendMessage(key.path() + " has to be " + key.allowed() + ".");
            return;
        }
        try {
            // From the file as it is now, so that what an admin typed into it meanwhile is kept.
            YamlConfiguration file = read("config.yml");
            file.set(key.path(), value);
            file.save(getDataFolder().toPath().resolve("config.yml").toFile());
            settings.read(file::get, getLogger()::warning);
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().log(Level.SEVERE, "config.yml was not changed", e);
            sender.sendMessage("Nothing changed: config.yml can't be read or written, see the server log.");
            return;
        }
        refreshAll();
        sender.sendMessage(key.path() + " is now " + value + ". It applies immediately and is saved.");
    }

    private static boolean tell(CommandSender sender, String text) {
        sender.sendMessage(text);
        return true;
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("list", "spawn", "remove", "reload", "config").stream().filter(s -> s.startsWith(args[0])).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) {
            return registry.getAllNpcs().stream().map(n -> n.getId().toString()).filter(s -> s.contains(args[1])).toList();
        }
        if (args[0].equalsIgnoreCase("config")) {
            if (args.length == 2) return List.of("get", "set", "reset").stream().filter(s -> s.startsWith(args[1])).toList();
            if (args.length == 3) {
                return Settings.ALL.stream().map(Settings.Key::path)
                        .filter(s -> s.toLowerCase(Locale.ROOT).contains(args[2].toLowerCase(Locale.ROOT))).toList();
            }
            Settings.Key key = Settings.find(args[2]);
            if (args.length == 4 && args[1].equalsIgnoreCase("set") && key != null) {
                return key.standard() instanceof Boolean ? List.of("true", "false") : List.of(key.standard().toString());
            }
        }
        return List.of();
    }
}
