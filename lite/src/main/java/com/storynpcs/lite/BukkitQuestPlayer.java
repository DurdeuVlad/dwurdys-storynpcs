package com.storynpcs.lite;

import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.yaml.DefinitionRegistry;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

import static com.storynpcs.lite.Messages.word;

/** A player on a Paper server, as the quest rules see them. */
final class BukkitQuestPlayer implements QuestPlayer {
    private final Player player;
    private final DefinitionRegistry registry;
    private final Settings settings;
    private final Messages messages;

    BukkitQuestPlayer(Player player, DefinitionRegistry registry, Settings settings, Messages messages) {
        this.player = player;
        this.registry = registry;
        this.settings = settings;
        this.messages = messages;
    }

    @Override public UUID id() { return player.getUniqueId(); }

    private List<ItemStack> carriedStacks() {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack stack : player.getInventory().getStorageContents()) if (stack != null) out.add(stack);
        out.add(player.getInventory().getItemInOffHand());
        return out;
    }

    static boolean isItem(ItemStack stack, String target) {
        if (stack == null || stack.isEmpty() || target == null) return false;
        if (target.startsWith("#")) {
            NamespacedKey key = NamespacedKey.fromString(target.substring(1).trim());
            Tag<Material> tag = key == null ? null : Bukkit.getTag(Tag.REGISTRY_ITEMS, key, Material.class);
            return tag != null && tag.isTagged(stack.getType());
        }
        return stack.getType().getKey().equals(NamespacedKey.fromString(target.trim()));
    }

    /** Items that must carry a certain name or enchantment are written in the mod's own format, which Lite can't compare. */
    private static boolean counts(ItemStack stack, QuestObjective o) {
        return o.getItemData().isBlank() && isItem(stack, o.getTarget());
    }

    @Override public int held(QuestObjective o) {
        return carriedStacks().stream().filter(s -> counts(s, o)).mapToInt(ItemStack::getAmount).sum();
    }

    @Override public boolean take(QuestObjective o, int amount) {
        if (held(o) < amount) return false;
        var inventory = player.getInventory();
        ItemStack[] storage = inventory.getStorageContents();
        int missing = amount;
        for (int i = 0; i < storage.length && missing > 0; i++) {
            if (!counts(storage[i], o)) continue;
            int part = Math.min(missing, storage[i].getAmount());
            storage[i] = storage[i].getAmount() == part ? null : storage[i].asQuantity(storage[i].getAmount() - part);
            missing -= part;
        }
        inventory.setStorageContents(storage);
        if (missing > 0) {
            ItemStack hand = inventory.getItemInOffHand();
            inventory.setItemInOffHand(hand.getAmount() == missing ? null : hand.asQuantity(hand.getAmount() - missing));
        }
        return true;
    }

    @Override public int carried(String itemId) {
        return carriedStacks().stream().filter(s -> isItem(s, itemId)).mapToInt(ItemStack::getAmount).sum();
    }

    @Override public boolean isAt(String target) {
        var place = QuestTargets.parsePlace(target).orElse(null);
        if (place == null) return false;
        Location at = player.getLocation();
        String dimension = at.getWorld().getKey().toString();
        return switch (place.kind()) {
            case DIMENSION -> dimension.equals(place.id());
            case COORDINATES -> (place.dimension() == null || place.dimension().equals(dimension))
                    && near(at, place.x(), place.y(), place.z(), place.radius());
            case TRANSPORT_LOCATION -> registry.getTransportLocation(
                            com.storynpcs.domain.common.NamespacedId.of(place.id()))
                    .map(l -> dimension.equals(l.getDimensionId() == null
                                    ? "minecraft:overworld" : l.getDimensionId().toString())
                            && near(at, l.getX(), l.getY(), l.getZ(), place.radius()))
                    .orElse(false);
            case BIOME -> !place.id().startsWith("#")
                    && at.getBlock().getBiome().getKey().toString().equals(place.id());
            case STRUCTURE, QUEST_LOCATION -> false; // LiteCheck names these when the files load
        };
    }

    private static boolean near(Location at, double x, double y, double z, double radius) {
        double dx = at.getX() - x, dy = at.getY() - y, dz = at.getZ() - z;
        return dx * dx + dy * dy + dz * dz <= radius * radius;
    }

    @Override public int level() { return player.getLevel(); }

    @Override public boolean isNight() {
        long time = player.getWorld().getTime();
        return time >= 12_542L && time <= 23_459L; // the time players can sleep, as in the mod
    }

    @Override public boolean hasPermission(String node) {
        return node.chars().allMatch(Character::isDigit) ? player.isOp() : player.hasPermission(node);
    }

    @Override public OptionalInt score(String name) {
        var objective = Bukkit.getScoreboardManager().getMainScoreboard().getObjective(name);
        return objective == null ? OptionalInt.empty() : OptionalInt.of(objective.getScore(player).getScore());
    }

    @Override public void giveItem(String itemId, int amount) {
        NamespacedKey key = NamespacedKey.fromString(itemId.trim());
        Material material = key == null ? null : Registry.MATERIAL.get(key);
        if (material == null || !material.isItem()) throw new IllegalArgumentException("unknown item " + itemId);
        for (int left = amount; left > 0; ) {
            int part = Math.min(left, material.getMaxStackSize());
            left -= part;
            player.getInventory().addItem(ItemStack.of(material, part)).values()
                    .forEach(rest -> player.getWorld().dropItem(player.getLocation(), rest));
        }
    }

    @Override public void giveExperience(int amount) { player.giveExp(amount); }

    @Override public void runCommand(String command) {
        String safeName = player.getName().replaceAll("[^a-zA-Z0-9_.]", "");
        String line = command.trim().replace("%player%", safeName);
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line.startsWith("/") ? line.substring(1) : line);
    }

    @Override public void questStarted(Quest quest) {
        title("questStarted", quest);
        if (settings.on(Settings.SOUNDS)) player.playSound(player, "minecraft:ui.toast.in", 1, 1);
    }

    @Override public void questProgress(Quest quest, QuestObjective o, int count) {
        if (!settings.on(Settings.PROGRESS)) return;
        player.sendActionBar(QuestWords.progress(o, count, registry, messages)
                .colorIfAbsent(count >= o.getRequiredCount() ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
    }

    @Override public void questCompleted(Quest quest) {
        title("questCompleted", quest);
        if (settings.on(Settings.SOUNDS)) player.playSound(player, "minecraft:ui.toast.challenge_complete", 1, 1);
        player.sendMessage(messages.get("questCompletedChat", word("quest", quest.getTitle())));
        if (quest.getCompletionText() != null && !quest.getCompletionText().isBlank()) {
            player.sendMessage(Component.text(quest.getCompletionText().replace("@player", player.getName())));
        }
        if (settings.on(Settings.REWARDS)) QuestWords.rewards(quest, registry, messages).forEach(player::sendMessage);
    }

    private void title(String message, Quest quest) {
        if (settings.on(Settings.TITLES)) player.showTitle(Title.title(messages.get(message), Component.text(quest.getTitle())));
    }

    /** The mod's texture name as Minecraft's profile skins write it: no folder "textures", no ".png". */
    static Key skinKey(String texture) {
        return Key.key(texture.replaceFirst(":textures/", ":").replaceFirst("\\.png$", ""));
    }
}
