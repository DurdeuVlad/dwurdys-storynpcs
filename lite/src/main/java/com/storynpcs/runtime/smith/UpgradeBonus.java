package com.storynpcs.runtime.smith;

import com.mojang.serialization.Codec;
import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.item.GearUpgrade;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.Tool;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.bukkit.craftbukkit.inventory.CraftItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Replaces the mod's class of this name, which changes the numbers of an item whenever the game
 * asks for them, on both sides. A client without the mod only knows what stands on the item. So the numbers for
 * its level are written on it, together with what stood there before, and written anew when the
 * rules of the server, the item or its name have changed.
 */
public final class UpgradeBonus {
    /** Custom data: for what the numbers were written, and what an author had written in their place. */
    private static final String WRITTEN = "storynpcs_strength";
    private static final String STATE = "for";
    private static final Identifier MINING = Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, "upgrade_mining");
    private static final int TICKS = 20;

    /** Of the server that runs; here for items that know no server. */
    private static volatile UpgradeBonus running;

    public void register(IEventBus bus) {
        running = this;
        bus.addListener(this::onHit);
        bus.addListener(this::onTick);
    }

    public UpgradeRules rules() { return ServerSettings.isLoaded() ? UpgradeRules.ofSettings() : UpgradeRules.NONE; }

    public void onSettingsChanged(MinecraftServer server) { server.getPlayerList().getPlayers().forEach(this::look); }

    /** Items come to a player in many ways, and most of them ask nobody. */
    private void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % TICKS == 0) onSettingsChanged(event.getServer());
    }

    private void look(ServerPlayer player) {
        var bags = player.getInventory();
        for (int slot = 0; slot < bags.getContainerSize(); slot++) renew(bags.getItem(slot));
        renew(player.containerMenu.getCarried());
    }

    /** Arrows and thrown tridents know the weapon they came from. */
    private void onHit(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof Projectile shot)) return;
        ItemStack weapon = shot.getWeaponItem();
        if (weapon != null && GearUpgrade.of(weapon).level() > 0 && rules().raisesShots(weapon)) {
            event.setAmount((float) (event.getAmount() * rules().factor(weapon)));
        }
    }

    // ---- what stands on the item ----

    /** The numbers of an item, without the hidden one that makes a tool dig faster. */
    public static ItemAttributeModifiers modifiers(ItemStack stack) {
        var all = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        return new ItemAttributeModifiers(all.modifiers().stream().filter(entry -> !entry.modifier().id().equals(MINING)).toList());
    }

    /** What the item is called without its level. */
    public static Component plainName(ItemStack stack) {
        ItemStack plain = stack.copy();
        undo(plain);
        return plain.getHoverName();
    }

    /** What a smithing table or an anvil makes of an item keeps the numbers of the old one. */
    public static org.bukkit.inventory.ItemStack renewed(org.bukkit.inventory.ItemStack result) {
        if (result == null || result.isEmpty()) return result;
        ItemStack stack = CraftItemStack.asNMSCopy(result);
        return renew(stack) ? CraftItemStack.asBukkitCopy(stack) : result;
    }

    /** Writes the numbers for the level on the item, or takes them off. @return whether anything changed */
    public static boolean renew(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(GearUpgrade.ID) && !data.contains(WRITTEN)) return false;
        int level = GearUpgrade.of(stack).level();
        UpgradeRules rules = running == null ? UpgradeRules.NONE : running.rules();
        int state = level == 0 ? 0 : Objects.hash(level, rules, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                stack.has(DataComponents.CUSTOM_NAME));
        if (data.copyTag().getCompoundOrEmpty(WRITTEN).getIntOr(STATE, 0) == state) return false;
        undo(stack);
        if (level > 0) write(stack, level, rules, state);
        return true;
    }

    private static void write(ItemStack stack, int level, UpgradeRules rules, int state) {
        CompoundTag before = new CompoundTag();
        before.putInt(STATE, state);
        remember(stack, before, DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.CODEC);
        remember(stack, before, DataComponents.TOOL, Tool.CODEC);
        remember(stack, before, DataComponents.ITEM_NAME, ComponentSerialization.CODEC);
        double factor = rules.factor(level);
        List<ItemAttributeModifiers.Entry> numbers = new ArrayList<>();
        for (var entry : modifiers(stack).modifiers()) {
            var plain = entry.modifier();
            numbers.add(!rules.raises(entry) ? entry : new ItemAttributeModifiers.Entry(entry.attribute(),
                    new AttributeModifier(plain.id(), plain.amount() * factor, plain.operation()), entry.slot(), entry.display()));
        }
        if (rules.raisesMining(stack) && factor > 1) {
            Tool tool = stack.get(DataComponents.TOOL);
            stack.set(DataComponents.TOOL, new Tool(tool.rules().stream().map(rule -> new Tool.Rule(rule.blocks(),
                    rule.speed().map(speed -> speed > 1 ? (float) (speed * factor) : speed), rule.correctForDrops())).toList(),
                    tool.defaultMiningSpeed(), tool.damagePerBlock(), tool.canDestroyBlocksInCreative()));
            // What the enchantment adds grows with it.
            numbers.add(new ItemAttributeModifiers.Entry(Attributes.MINING_EFFICIENCY, new AttributeModifier(MINING, factor - 1,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), EquipmentSlotGroup.MAINHAND, ItemAttributeModifiers.Display.hidden()));
        }
        if (!numbers.isEmpty()) stack.set(DataComponents.ATTRIBUTE_MODIFIERS, new ItemAttributeModifiers(numbers));
        Component plus = Component.literal("+" + level).withStyle(style -> style.withColor(ChatFormatting.GOLD).withItalic(false)
                .withInsertion(WRITTEN));
        if (stack.has(DataComponents.CUSTOM_NAME)) {
            // A name from an anvil stays as it is, so the level goes below it.
            List<Component> lines = new ArrayList<>(List.of(plus));
            lines.addAll(stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines());
            stack.set(DataComponents.LORE, new ItemLore(lines));
        } else {
            stack.set(DataComponents.ITEM_NAME, Component.empty().append(plus).append(" ").append(stack.getItemName()));
        }
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> data.put(WRITTEN, before));
    }

    private static void undo(ItemStack stack) {
        CompoundTag before = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompoundOrEmpty(WRITTEN);
        if (before.isEmpty()) return;
        restore(stack, before, DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.CODEC);
        restore(stack, before, DataComponents.TOOL, Tool.CODEC);
        restore(stack, before, DataComponents.ITEM_NAME, ComponentSerialization.CODEC);
        ItemLore lore = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY);
        List<Component> own = lore.lines().stream().filter(line -> !WRITTEN.equals(line.getStyle().getInsertion())).toList();
        if (own.size() < lore.lines().size()) reset(stack, DataComponents.LORE, own.isEmpty() ? Optional.empty() : Optional.of(new ItemLore(own)));
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> data.remove(WRITTEN));
    }

    private static RegistryOps<net.minecraft.nbt.Tag> ops() {
        return MinecraftServer.getServer().registryAccess().createSerializationContext(NbtOps.INSTANCE);
    }

    /** Only what an author put there; what every item of this kind has is known. */
    private static <T> void remember(ItemStack stack, CompoundTag before, DataComponentType<T> type, Codec<T> codec) {
        T now = stack.get(type);
        if (now == null || now.equals(stack.getPrototype().get(type))) return;
        codec.encodeStart(ops(), now).result().ifPresent(tag -> before.put(type.toString(), tag));
    }

    private static <T> void restore(ItemStack stack, CompoundTag before, DataComponentType<T> type, Codec<T> codec) {
        var own = before.get(type.toString());
        reset(stack, type, own == null ? Optional.empty() : codec.parse(ops(), own).result());
    }

    private static <T> void reset(ItemStack stack, DataComponentType<T> type, Optional<T> own) {
        T value = own.orElse(stack.getPrototype().get(type));
        if (value == null) stack.remove(type);
        else stack.set(type, value);
    }
}
