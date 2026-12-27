package com.storynpcs.runtime.smith;

import com.storynpcs.StoryNpcs;
import com.storynpcs.api.event.GearUpgradeEvent;
import com.storynpcs.api.event.GearUpgradeEvent.Outcome;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.panel.PlayerPanels.CostRow;
import com.storynpcs.domain.panel.PlayerPanels.GearRow;
import com.storynpcs.domain.panel.PlayerPanels.SmithView;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.domain.role.smith.BlacksmithRole;
import com.storynpcs.domain.role.smith.UpgradeCost;
import com.storynpcs.domain.role.smith.UpgradeStep;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.item.GearUpgrade;
import com.storynpcs.item.Payment;
import com.storynpcs.runtime.ConditionHints;
import com.storynpcs.runtime.NpcGestures;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** What a blacksmith can do for the gear of one player, for which price, and how it ends. */
public final class Smithy {

    private static final String KEY = "message.storynpcs.smith.";

    private final StoryNpcs mod;
    private final ServerPlayer player;
    private final StoryNpcEntity npc;
    private final NpcDefinition smith;
    private final BlacksmithRole role;
    private final UpgradeRules rules;

    /** @param npc an NPC with a blacksmith role */
    public Smithy(StoryNpcs mod, ServerPlayer player, StoryNpcEntity npc) {
        this.mod = mod;
        this.player = player;
        this.npc = npc;
        this.smith = npc.getDefinition().orElseThrow();
        this.role = smith.getBlacksmith();
        this.rules = mod.getUpgradeBonus().rules();
    }

    // ---- the window ----

    /** @param answer what {@link #upgrade} said, or null */
    public SmithView view(@Nullable Component answer) {
        return new SmithView(npc.getName().getString(), answer == null ? "" : json(answer), role.getFailBonus(),
                slots().filter(slot -> takes(gear(slot))).mapToObj(this::row).toList());
    }

    /** What is in the hands and worn comes first. */
    private IntStream slots() {
        Inventory bags = player.getInventory();
        List<Integer> first = new ArrayList<>(List.of(bags.selected, Inventory.SLOT_OFFHAND));
        for (int slot = bags.items.size() + bags.armor.size() - 1; slot >= bags.items.size(); slot--) first.add(slot);
        return IntStream.concat(first.stream().mapToInt(slot -> slot),
                IntStream.range(0, bags.items.size()).filter(slot -> slot != bags.selected));
    }

    private ItemStack gear(int slot) { return player.getInventory().getItem(slot); }

    private boolean takes(ItemStack stack) {
        if (!rules.isGear(stack)) return false;
        boolean armor = LivingEntity.getEquipmentSlotForItem(stack).isArmor();
        return switch (role.getTakes()) {
            case EVERYTHING -> true;
            case WEAPONS -> !armor;
            case ARMOR -> armor;
            case CHOSEN -> role.getItems().stream().anyMatch(item -> is(stack, item));
        };
    }

    /** @param target an item id, a tag with # in front, or * */
    public static boolean is(ItemStack stack, String target) {
        return QuestTargets.matchesThing(target, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), tag -> {
            ResourceLocation id = ResourceLocation.tryParse(tag);
            return id != null && stack.is(TagKey.create(Registries.ITEM, id));
        });
    }

    private GearRow row(int slot) {
        ItemStack stack = gear(slot);
        GearUpgrade upgrade = GearUpgrade.of(stack);
        UpgradeStep step = role.stepTo(upgrade.level() + 1).orElse(null);
        if (step == null) {
            return new GearRow(slot, "", upgrade.level(), 0, "", List.of(), null, false, List.of(),
                    json(PlayerText.of(KEY + "no_better")), "");
        }
        int chance = role.chance(step, upgrade.failures());
        String risk = chance < 100 ? step.getOnFail().name() : "";
        List<UpgradeCost> costs = role.costs(step, false);
        boolean protectable = isProtectable(step, chance);
        List<UpgradeCost> guarded = role.costs(step, true);
        String offer = slot + ":" + Integer.toHexString(Objects.hash(stack.getItem(), upgrade, chance, risk,
                costs, protectable ? role.getProtection() : null));
        return aside(slot, guarded, () -> new GearRow(slot, offer, upgrade.level(), chance, risk,
                costs.stream().map(this::cost).toList(), protectable ? cost(role.getProtection()) : null,
                protectable && missing(guarded).isEmpty(), changes(stack),
                refusal(step, costs).map(this::json).orElse(""), condition(step).map(this::json).orElse("")));
    }

    private CostRow cost(UpgradeCost cost) {
        return new CostRow(cost.item(), cost.count(), Payment.held(player, cost.item()));
    }

    private boolean isProtectable(UpgradeStep step, int chance) {
        return role.getProtection() != null && chance < 100 && step.getOnFail() != UpgradeStep.OnFail.NOTHING;
    }

    private String json(Component text) { return Component.Serializer.toJson(text); }

    /** What the next level makes better, each as "Armor: 8 > 8.4". */
    private List<String> changes(ItemStack stack) {
        GearUpgrade now = GearUpgrade.of(stack);
        ItemStack better = stack.copy();
        new GearUpgrade(now.level() + 1, 0).putOn(better);
        List<Component> lines = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            var after = better.getAttributeModifiers(slot);
            stack.getAttributeModifiers(slot).forEach((attribute, before) -> after.get(attribute).stream()
                    .filter(one -> one.getId().equals(before.getId()) && one.getAmount() != before.getAmount()).findFirst()
                    .ifPresent(one -> lines.add(change(Component.translatable(attribute.getDescriptionId()),
                            number(attribute, before), number(attribute, one)))));
        }
        if (rules.percent() > 0) {
            Component from = Component.literal("+" + now.level() * rules.percent() + "%");
            Component to = Component.literal("+" + (now.level() + 1) * rules.percent() + "%");
            if (rules.raisesShots(stack)) lines.add(change(PlayerText.of("gui.storynpcs.smith.shots"), from, to));
            if (rules.raisesMining(stack)) lines.add(change(PlayerText.of("gui.storynpcs.smith.mining"), from, to));
        }
        return lines.stream().map(this::json).toList();
    }

    private static Component change(Component what, Component from, Component to) {
        return PlayerText.of("gui.storynpcs.smith.change", what, from, to);
    }

    /** As the item itself shows it, where the damage of a weapon includes that of a bare hand. */
    private Component number(Attribute attribute, AttributeModifier modifier) {
        double amount = modifier.getAmount();
        if (modifier.getId().equals(Item.BASE_ATTACK_DAMAGE_UUID)) amount += player.getAttributeBaseValue(attribute);
        if (modifier.getOperation() != AttributeModifier.Operation.ADDITION) {
            return Component.literal(ItemStack.ATTRIBUTE_MODIFIER_FORMAT.format(amount * 100) + "%");
        }
        return Component.literal(ItemStack.ATTRIBUTE_MODIFIER_FORMAT.format(
                attribute == Attributes.KNOCKBACK_RESISTANCE ? amount * 10 : amount));
    }

    // ---- why not ----

    private Optional<Component> refusal(UpgradeStep step, List<UpgradeCost> costs) {
        return condition(step).or(() -> missing(costs));
    }

    /** The first condition that the player does not meet. */
    private Optional<Component> condition(UpgradeStep step) {
        var service = mod.getApplicationService();
        return step.getConditions().stream()
                .filter(one -> !service.meetsConditions(player.getUUID(), List.of(one))).findFirst()
                .map(one -> ConditionHints.of(mod, one).orElseGet(() -> PlayerText.of(KEY + "locked")));
    }

    private Optional<Component> missing(List<UpgradeCost> costs) {
        for (UpgradeCost cost : costs) {
            if (Payment.stack(player.level().registryAccess(), cost.item(), 1).isEmpty()) {
                return Optional.of(PlayerText.of("message.storynpcs.trainer.no_such_price",
                        cost.item().itemId().toString()));
            }
            // A plain item also counts those with data, which another part of the price may need.
            int needed = !cost.item().data().isEmpty() ? cost.count() : costs.stream()
                    .filter(other -> other.item().itemId().equals(cost.item().itemId()))
                    .mapToInt(UpgradeCost::count).reduce(0, UpgradeCost::sum);
            Optional<MutableComponent> missing = Payment.missing(player, cost.item(), needed);
            if (missing.isPresent()) return Optional.of(missing.get());
        }
        return Optional.empty();
    }

    /**
     * Does something while the item and all others that have a level are out of the bags, so that
     * nobody pays with them by accident. A price that asks for a level gets them.
     */
    private <T> T aside(int slot, List<UpgradeCost> costs, Supplier<T> action) {
        boolean asksForLevels = costs.stream()
                .anyMatch(cost -> cost.item().data().contains(GearUpgrade.KEY));
        var bags = player.getInventory().items;
        Map<Integer, ItemStack> kept = new HashMap<>();
        for (int i = 0; i < bags.size(); i++) {
            if (i == slot || !asksForLevels && GearUpgrade.of(bags.get(i)).level() > 0) {
                kept.put(i, bags.set(i, ItemStack.EMPTY));
            }
        }
        List<ItemStack> change = new ArrayList<>();
        try {
            return action.get();
        } finally {
            kept.forEach((i, stack) -> change.add(bags.set(i, stack)));
            for (ItemStack money : change) {
                if (!money.isEmpty() && !player.getInventory().add(money)) player.drop(money, false);
            }
        }
    }

    // ---- the work ----

    public Component upgrade(String offer, boolean isProtected) {
        return upgrade(offer, isProtected, () -> npc.getRandom().nextInt(100));
    }

    /**
     * Takes the price and tries. Returns what to tell the player.
     *
     * @param offer {@link GearRow#offer} as the player saw it: nothing happens when the item, its
     *              chance, its risk or its price are different now
     * @param roll  0 to 99; it works when this is below the chance
     */
    public Component upgrade(String offer, boolean isProtected, IntSupplier roll) {
        GearRow row = offer.isEmpty() ? null : slots().filter(slot -> takes(gear(slot))).mapToObj(this::row)
                .filter(one -> one.offer().equals(offer)).findFirst().orElse(null);
        if (row == null || isProtected && row.protection() == null) return no(PlayerText.of(KEY + "changed"));
        ItemStack stack = gear(row.slot());
        GearUpgrade before = GearUpgrade.of(stack);
        UpgradeStep step = role.stepTo(before.level() + 1).orElseThrow();
        List<UpgradeCost> costs = role.costs(step, isProtected);
        Optional<Component> refusal = aside(row.slot(), costs, () -> {
            Optional<Component> reason = refusal(step, costs);
            if (reason.isEmpty()) {
                // The named ones first, before a plain part of the price takes them.
                costs.stream().sorted(Comparator.comparing(cost -> cost.item().data().isEmpty()))
                        .forEach(cost -> Payment.take(player, cost.item(), cost.count()));
            }
            return reason;
        });
        if (refusal.isPresent()) return no(refusal.get());

        Component name = stack.getHoverName();
        Item item = stack.getItem();
        Outcome outcome = roll.getAsInt() < row.chance() ? Outcome.SUCCESS : isProtected ? Outcome.PROTECTED
                : switch (step.getOnFail()) {
                    case NOTHING -> Outcome.FAILED;
                    case LEVEL_LOST -> before.level() == 0 ? Outcome.FAILED : Outcome.LEVEL_LOST;
                    case BREAKS -> Outcome.BROKEN;
                };
        GearUpgrade after = switch (outcome) {
            case SUCCESS -> new GearUpgrade(before.level() + 1, 0);
            case FAILED, PROTECTED -> before.failed(false);
            case LEVEL_LOST -> before.failed(true);
            case BROKEN -> GearUpgrade.NONE;
        };
        if (outcome == Outcome.BROKEN) player.getInventory().setItem(row.slot(), ItemStack.EMPTY);
        else after.putOn(stack);
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();

        NpcGestures.forge(npc, player, outcome);
        mod.getEventPublisher().publish(new GearUpgradeEvent(player.getUUID(), smith.getId(),
                BuiltInRegistries.ITEM.getKey(item).toString(), before.level(), after.level(), outcome));
        if (outcome == Outcome.SUCCESS) {
            mod.getQuestWorldTracker().onUpgraded(player, item);
            announce(stack, after.level());
            return PlayerText.of(KEY + "success", name, after.level()).withStyle(ChatFormatting.GREEN);
        }
        MutableComponent answer = PlayerText.of(KEY + outcome.name().toLowerCase(java.util.Locale.ROOT), name, after.level());
        int next = role.chance(step, after.failures());
        if ((outcome == Outcome.FAILED || outcome == Outcome.PROTECTED) && next > row.chance()) {
            answer.append(" ").append(PlayerText.of(KEY + "likelier", next));
        }
        return no(answer);
    }

    private static Component no(Component reason) { return reason.copy().withStyle(ChatFormatting.RED); }

    /** Tells the whole server about a great item. */
    private void announce(ItemStack stack, int level) {
        long from = ServerSettings.BLACKSMITHS_ANNOUNCE_FROM.get();
        if (from == 0 || level < from) return;
        player.server.getPlayerList().broadcastSystemMessage(PlayerText.of(KEY + "announce", player.getDisplayName(),
                stack.getDisplayName(), level, npc.getName()).withStyle(ChatFormatting.GOLD), false);
    }

    /** The highest level among what a player carries and wears. @param target as in {@link #is} */
    public static int highestLevel(ServerPlayer player, String target) {
        Inventory bags = player.getInventory();
        return Stream.of(bags.items, bags.armor, bags.offhand).flatMap(List::stream)
                .filter(stack -> !stack.isEmpty() && is(stack, target))
                .mapToInt(stack -> GearUpgrade.of(stack).level()).max().orElse(0);
    }
}
