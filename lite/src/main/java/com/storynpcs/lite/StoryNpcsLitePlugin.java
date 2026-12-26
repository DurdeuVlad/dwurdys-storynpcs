package com.storynpcs.lite;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueSession;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.dialog.Dialog;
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
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Scoreboard;

import java.io.IOException;
import java.io.InputStream;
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
import java.util.jar.JarFile;
import java.util.logging.Level;

/** Joins the quest and dialogue rules to a Paper server. */
public final class StoryNpcsLitePlugin extends JavaPlugin implements Listener {
    private static final double TALK_DISTANCE = 8;

    private final DefinitionRegistry registry = new DefinitionRegistry();
    private final Map<UUID, DialogueSession> talking = new HashMap<>();
    private final Map<UUID, Scoreboard> sidebars = new HashMap<>();
    private final Map<UUID, List<Component>> shown = new HashMap<>();
    private NamespacedKey npcKey;
    private ProgressionRepository progress;
    private LiteQuests quests;
    private LiteDialogues dialogues;

    @Override public void onEnable() {
        npcKey = new NamespacedKey(this, "npc");
        saveDefaultConfig();
        try {
            copyStarterPack();
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Could not write the starter pack", e);
        }
        load();
        progress = new ProgressionRepository(getDataFolder().toPath().resolve("players"));
        quests = new LiteQuests(registry, progress, Clock.systemUTC(), getLogger());
        dialogues = new LiteDialogues(registry, quests, getLogger());
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::everySecond, 20, 20);
        getServer().getOnlinePlayers().forEach(player -> quests.resume(wrap(player)));
    }

    @Override public void onDisable() {
        getServer().getOnlinePlayers().forEach(this::hideSidebar);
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
        return new BukkitQuestPlayer(player, registry);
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
            if (getConfig().getBoolean("resource-pack-skins") && !display.getSkinTexture().isBlank()) {
                mannequin.setProfile(ResolvableProfile.resolvableProfile()
                        .skinPatch(patch -> patch.body(BukkitQuestPlayer.skinKey(display.getSkinTexture()))).build());
            }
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
        Location face = event.getRightClicked().getLocation();
        face.setDirection(player.getLocation().subtract(face).toVector());
        event.getRightClicked().setRotation(face.getYaw(), 0);
        QuestPlayer who = wrap(player);
        // First the talk, so that a dialogue already knows a quest that was handed in just now.
        quests.talkedTo(who, npc.getId().toString());
        dialogues.open(who, npc, event.getRightClicked().getUniqueId())
                .ifPresent(session -> show(player, session, npc));
        sidebar(player);
    }

    @EventHandler public void onDeath(EntityDeathEvent event) {
        LivingEntity victim = event.getEntity();
        NpcDefinition npc = npc(victim);
        if (npc != null) {
            event.getDrops().clear();
            event.setDroppedExp(npc.getStats().getXpReward());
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
        List<ActionButton> buttons = new ArrayList<>();
        for (DialogueEdge edge : dialogues.options(wrap(player), session)) {
            buttons.add(ActionButton.builder(Component.text(personal(edge.getText(), player))).width(300)
                    .action(DialogAction.customClick((response, audience) -> choose(player, session, edge, npc),
                            ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(10)).build()))
                    .build());
        }
        String speaker = node.getSpeaker() == null || node.getSpeaker().isBlank()
                ? npc.getDisplay().getName() : node.getSpeaker();
        player.showDialog(Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text(speaker)).pause(false)
                        .body(List.of(DialogBody.plainMessage(Component.text(personal(node.getText(), player)), 300)))
                        .build())
                .type(buttons.isEmpty()
                        ? DialogType.notice(ActionButton.builder(Component.translatable("gui.done")).build())
                        : DialogType.multiAction(buttons).columns(1).build())));
        if (buttons.isEmpty()) talking.remove(player.getUniqueId(), session);
    }

    /** A click from the player's window. An old window, or one opened from too far away, does nothing. */
    private void choose(Player player, DialogueSession session, DialogueEdge edge, NpcDefinition npc) {
        if (!player.isOnline() || talking.get(player.getUniqueId()) != session) return;
        Entity speaker = Bukkit.getEntity(session.getNpcEntityUuid());
        if (speaker == null || !speaker.getWorld().equals(player.getWorld())
                || speaker.getLocation().distanceSquared(player.getLocation()) > TALK_DISTANCE * TALK_DISTANCE) {
            talking.remove(player.getUniqueId());
            return;
        }
        var next = dialogues.choose(wrap(player), session, edge);
        talking.remove(player.getUniqueId(), session);
        next.ifPresentOrElse(s -> show(player, s, npc), player::closeDialog);
        sidebar(player);
    }

    private static String personal(String text, Player player) {
        return text == null ? "" : text.replace("@player", player.getName());
    }

    // ---- tracker ----

    private void everySecond() {
        for (Player player : getServer().getOnlinePlayers()) {
            if (!player.isDead() && player.getGameMode() != GameMode.SPECTATOR) quests.scan(wrap(player));
            sidebar(player);
        }
    }

    private void sidebar(Player player) {
        if (!getConfig().getBoolean("sidebar")) return;
        QuestPlayer who = wrap(player);
        List<Component> lines = new ArrayList<>();
        for (LiteQuests.Active active : quests.active(who).stream().limit(3).toList()) {
            lines.add(Component.text(active.quest().getTitle(), NamedTextColor.GOLD));
            LiteQuests.objectives(active.quest()).stream().limit(5).forEach(o -> {
                int count = quests.visibleCount(who, active, o);
                lines.add(Component.text(" ").append(QuestWords.objective(o, registry))
                        .append(Component.text(" " + count + "/" + o.getRequiredCount()))
                        .color(count >= o.getRequiredCount() ? NamedTextColor.GREEN : NamedTextColor.WHITE));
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
                Component.text("Quests", NamedTextColor.YELLOW));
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
                reloadConfig();
                boolean loaded = load();
                Bukkit.getWorlds().forEach(world -> refresh(world.getEntities()));
                sender.sendMessage(loaded ? "Files loaded." : "Mistakes in the files. The old ones stay, see the server log.");
            }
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

    private static boolean tell(CommandSender sender, String text) {
        sender.sendMessage(text);
        return true;
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("list", "spawn", "remove", "reload").stream().filter(s -> s.startsWith(args[0])).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) {
            return registry.getAllNpcs().stream().map(n -> n.getId().toString()).filter(s -> s.contains(args[1])).toList();
        }
        return List.of();
    }
}
