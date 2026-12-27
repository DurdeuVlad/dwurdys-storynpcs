package com.storynpcs.gametest;

import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.panel.PlayerPanels.GearRow;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.role.smith.BlacksmithRole;
import com.storynpcs.domain.role.smith.UpgradeCost;
import com.storynpcs.domain.role.smith.UpgradeStep;
import com.storynpcs.domain.role.smith.UpgradeStep.OnFail;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.item.GearUpgrade;
import com.storynpcs.item.Payment;
import com.storynpcs.runtime.smith.Smithy;
import com.storynpcs.service.QuestProgressionMutationRequest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Blacksmiths: what they take, what comes out, and what the levels are worth. */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SmithGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final int WORKS = 0;
    private static final int FAILS = 99;

    private SmithGameTests() {}

    /** Every try is paid for, and each way to fail does what it says. */
    @GameTest(template = TEMPLATE, batch = "smith_tries")
    public static void triesArePaidAndEndAsTheOwnerSaid(GameTestHelper helper) {
        BlacksmithRole role = new BlacksmithRole();
        UpgradeStep breaks = new UpgradeStep(3, 50, 1);
        breaks.setOnFail(OnFail.BREAKS);
        UpgradeStep loses = new UpgradeStep(2, 50, 1);
        loses.setOnFail(OnFail.LEVEL_LOST);
        role.setSteps(List.of(new UpgradeStep(1, 50, 1, UpgradeCost.of("minecraft:iron_ingot", 2)), loses, breaks));
        role.setProtection(UpgradeCost.of("minecraft:nether_star", 1));
        role.setMaxLevel(3);
        Forge forge = new Forge(helper, "tries", role);
        ServerPlayer player = forge.player;
        player.getInventory().setItem(4, new ItemStack(Items.DIAMOND_SWORD));

        forge.tryOnce(4, false, WORKS);
        forge.is(4, 0, 0, "nothing without the price");
        give(player, Items.EMERALD, 20);
        give(player, Items.IRON_INGOT, 3);
        forge.tryOnce(4, false, FAILS);
        forge.is(4, 0, 1, "a failed try leaves the item as it was");
        forge.has(Items.EMERALD, 19, "and costs the price");
        forge.has(Items.IRON_INGOT, 1, "with the material");
        helper.assertTrue(forge.row(4).chance() == 60, "the next try is likelier");
        forge.tryOnce(4, false, WORKS);
        forge.is(4, 0, 1, "nothing without the material");
        forge.has(Items.EMERALD, 19, "and nothing is taken then");
        give(player, Items.IRON_INGOT, 10);
        forge.tryOnce(4, false, 59);
        forge.is(4, 1, 0, "just within the chance, and the luck starts over");

        forge.tryOnce(4, false, FAILS);
        forge.is(4, 0, 1, "a level is lost");
        forge.tryOnce(4, false, FAILS);
        forge.is(4, 0, 2, "but none below nothing");
        forge.tryOnce(4, false, WORKS);
        forge.tryOnce(4, false, WORKS);
        forge.is(4, 2, 0, "up to two");

        helper.assertTrue(forge.row(4).risk().equals("BREAKS") && !forge.row(4).canProtect(), "it can break now");
        int emeralds = player.getInventory().countItem(Items.EMERALD);
        forge.tryOnce(4, true, FAILS);
        forge.is(4, 2, 0, "without the protection nobody tries");
        forge.has(Items.EMERALD, emeralds, "and nobody pays");
        give(player, Items.NETHER_STAR, 1);
        forge.tryOnce(4, true, FAILS);
        forge.is(4, 2, 1, "protected");
        forge.has(Items.NETHER_STAR, 0, "the protection is used up");
        String old = forge.row(4).offer();
        forge.smithy.upgrade(old, false, () -> WORKS);
        forge.is(4, 3, 0, "three");
        helper.assertTrue(forge.row(4).offer().isEmpty() && !forge.row(4).locked().isEmpty(), "this is as far as it goes");
        emeralds = player.getInventory().countItem(Items.EMERALD);
        forge.smithy.upgrade(old, false, () -> WORKS);
        forge.is(4, 3, 0, "an old offer does nothing");
        forge.has(Items.EMERALD, emeralds, "and costs nothing");

        player.getInventory().setItem(4, leveled(Items.DIAMOND_SWORD, 2));
        forge.tryOnce(4, false, FAILS);
        helper.assertTrue(player.getInventory().getItem(4).isEmpty(), "it broke");
        forge.close();
    }

    /** Nobody pays with the item that they want back, nor with another one that has a level. */
    @GameTest(template = TEMPLATE, batch = "smith_own")
    public static void gearIsNeverItsOwnMaterial(GameTestHelper helper) {
        BlacksmithRole role = new BlacksmithRole();
        role.setSteps(List.of(new UpgradeStep(1, 100, 0, UpgradeCost.of("minecraft:iron_sword", 1))));
        Forge forge = new Forge(helper, "own", role);
        forge.player.getInventory().setItem(1, new ItemStack(Items.IRON_SWORD));
        forge.player.getInventory().setItem(2, leveled(Items.IRON_SWORD, 5));
        helper.assertTrue(forge.row(1).costs().getFirst().held() == 0, "it does not count itself");
        forge.tryOnce(1, false, WORKS);
        forge.is(1, 0, 0, "there is nothing to pay with");
        forge.is(2, 5, 0, "and the good one is safe");
        forge.player.getInventory().setItem(3, new ItemStack(Items.IRON_SWORD));
        forge.tryOnce(1, false, WORKS);
        forge.is(1, 1, 0, "with a third one it works");
        forge.is(2, 5, 0, "which is the one that was used");
        helper.assertTrue(forge.player.getInventory().getItem(3).isEmpty(), "up");
        forge.close();
    }

    /** A price in coins comes out of the wallet. */
    @GameTest(template = TEMPLATE, batch = "smith_coins")
    public static void coinsPayForAnUpgrade(GameTestHelper helper) {
        BlacksmithRole role = new BlacksmithRole();
        UpgradeStep step = new UpgradeStep(1, 100, 5_000);
        step.setPriceItem(ItemKind.COIN);
        role.setSteps(List.of(step));
        Forge forge = new Forge(helper, "coins", role);
        forge.player.getInventory().setItem(1, new ItemStack(Items.IRON_SWORD));
        Payment.give(forge.player, ItemKind.COIN, 5_100);
        forge.tryOnce(1, false, WORKS);
        forge.is(1, 1, 0, "paid from the wallet");
        helper.assertTrue(forge.row(1).costs().getFirst().held() == 100, "100 are left");
        forge.tryOnce(1, false, WORKS);
        forge.is(1, 1, 0, "too little for another one");
        helper.assertTrue(forge.row(1).condition().isEmpty(), "money is all that is missing");
        step.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.GEAR_LEVEL, "*", ">=", "5")));
        helper.assertFalse(forge.row(1).condition().isEmpty(), "what else is missing is said without the money too");
        Payment.give(forge.player, ItemKind.COIN, 5_000);
        forge.tryOnce(1, false, WORKS);
        forge.is(1, 1, 0, "a condition is not met");
        forge.has(Items.IRON_SWORD, 1, "nothing is taken");
        forge.close();
    }

    /** What the window lists, for each kind of blacksmith. */
    @GameTest(template = TEMPLATE, batch = "smith_takes")
    public static void eachBlacksmithTakesItsOwnGear(GameTestHelper helper) {
        BlacksmithRole role = new BlacksmithRole();
        Forge forge = new Forge(helper, "takes", role);
        var bags = forge.player.getInventory();
        bags.selected = 0;
        List<Item> items = List.of(Items.DIAMOND_SWORD, Items.STICK, Items.BOW, Items.IRON_PICKAXE, Items.GOLDEN_HOE,
                Items.LEATHER_BOOTS, Items.WATER_BUCKET, Items.TRIDENT);
        for (int i = 0; i < items.size(); i++) bags.setItem(i, new ItemStack(items.get(i)));
        bags.setItem(38, new ItemStack(Items.IRON_CHESTPLATE));
        helper.assertTrue(forge.slots().equals(List.of(0, 38, 2, 3, 4, 5, 7)), "all gear, got " + forge.slots());
        role.setTakes(BlacksmithRole.Takes.ARMOR);
        helper.assertTrue(forge.slots().equals(List.of(38, 5)), "armor, got " + forge.slots());
        role.setTakes(BlacksmithRole.Takes.WEAPONS);
        helper.assertTrue(forge.slots().equals(List.of(0, 2, 3, 4, 7)), "weapons and tools, got " + forge.slots());
        role.setTakes(BlacksmithRole.Takes.CHOSEN);
        role.setItems(List.of("#minecraft:swords", "minecraft:bow", "minecraft:stick"));
        helper.assertTrue(forge.slots().equals(List.of(0, 2)), "chosen, got " + forge.slots());
        forge.close();
    }

    /** The numbers of a level: on what is worn, on shots and on tools. */
    @GameTest(template = TEMPLATE, batch = "smith_bonus")
    public static void levelsMakeGearStronger(GameTestHelper helper) {
        Forge forge = new Forge(helper, "bonus", new BlacksmithRole());
        ServerPlayer player = forge.player;
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        player.setItemSlot(EquipmentSlot.MAINHAND, leveled(Items.DIAMOND_SWORD, 4));
        player.tick();
        player.doTick();
        near(helper, player.getAttributeValue(Attributes.ARMOR), 8, "plain armor");
        // 1 of the hand, 6 of the sword and 20 percent of that.
        near(helper, player.getAttributeValue(Attributes.ATTACK_DAMAGE), 1 + 6 * 1.2, "a sword +4");
        near(helper, player.getAttributeValue(Attributes.ATTACK_SPEED), 1.6, "what slows a sword down stays");
        new GearUpgrade(2, 0).putOn(player.getItemBySlot(EquipmentSlot.CHEST));
        player.doTick();
        near(helper, player.getAttributeValue(Attributes.ARMOR), 8.8, "worn armor +2");
        ServerSettings.BLACKSMITHS_PERCENT_PER_LEVEL.set(10L);
        forge.mod.getUpgradeBonus().onSettingsChanged(player.server);
        near(helper, player.getAttributeValue(Attributes.ARMOR), 9.6, "a changed setting reaches worn armor at once");
        ServerSettings.BLACKSMITHS_PERCENT_PER_LEVEL.set(5L);
        forge.mod.getUpgradeBonus().onSettingsChanged(player.server);
        near(helper, player.getAttributeValue(Attributes.ARMOR), 8.8, "and back");
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        player.doTick();
        near(helper, player.getAttributeValue(Attributes.ARMOR), 0, "nothing stays when it is taken off");

        float plain = hurtByArrow(helper, player, new ItemStack(Items.BOW));
        float better = hurtByArrow(helper, player, leveled(Items.BOW, 9));
        near(helper, better, plain * 1.45, "an arrow from a bow +9");

        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        float speed = player.getDigSpeed(Blocks.STONE.defaultBlockState(), null);
        float dirt = player.getDigSpeed(Blocks.DIRT.defaultBlockState(), null);
        new GearUpgrade(9, 0).putOn(player.getMainHandItem());
        near(helper, player.getDigSpeed(Blocks.STONE.defaultBlockState(), null), speed * 1.45, "a pickaxe +9 on stone");
        near(helper, player.getDigSpeed(Blocks.DIRT.defaultBlockState(), null), dirt, "but not on dirt");
        forge.close();
    }

    private static float hurtByArrow(GameTestHelper helper, ServerPlayer player, ItemStack bow) {
        var target = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(1, 1, 1));
        AbstractArrow arrow = new net.minecraft.world.entity.projectile.Arrow(player.level(), player,
                new ItemStack(Items.ARROW), bow);
        float before = target.getHealth();
        target.hurt(player.damageSources().arrow(arrow, player), 10);
        float lost = before - target.getHealth();
        target.discard();
        return lost;
    }

    /** The level is part of the item: it survives saving and turning diamond into netherite. */
    @GameTest(template = TEMPLATE, batch = "smith_saved")
    public static void theLevelStaysOnTheItem(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        ItemStack sword = leveled(Items.DIAMOND_SWORD, 7);
        helper.assertTrue(ItemStack.isSameItemSameComponents(sword, ItemStack.parseOptional(registries,
                (net.minecraft.nbt.CompoundTag) sword.save(registries))), "saved and read again");
        helper.assertTrue(GearUpgrade.of(sword.transmuteCopy(Items.NETHERITE_SWORD)).level() == 7, "as a smithing table does it");
        new GearUpgrade(0, 0).putOn(sword);
        helper.assertTrue(ItemStack.isSameItemSameComponents(sword, new ItemStack(Items.DIAMOND_SWORD)),
                "at zero it is a plain sword again, which stacks and sells like one");
        ItemStack fromOlderWorld = new ItemStack(Items.DIAMOND_SWORD);
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, fromOlderWorld, tag -> {
            var upgrade = new net.minecraft.nbt.CompoundTag();
            upgrade.putInt("level", 4);
            upgrade.putInt("failures", 2);
            tag.put("storynpcs:upgrade", upgrade);
        });
        helper.assertTrue(GearUpgrade.of(fromOlderWorld).equals(new GearUpgrade(4, 2)), "a world of Minecraft 1.20.1 keeps its levels");
        new GearUpgrade(5, 0).putOn(fromOlderWorld);
        helper.assertTrue(ItemStack.isSameItemSameComponents(fromOlderWorld, leveled(Items.DIAMOND_SWORD, 5)),
                "after the next try it is like any other: " + fromOlderWorld.getComponentsPatch());
        helper.assertTrue(new GearUpgrade(5000, -3).equals(new GearUpgrade(99, 0)), "wrong numbers do not lose the item");
        helper.succeed();
    }

    /** Quests can ask for an upgrade, and conversations for a level. */
    @GameTest(template = TEMPLATE, batch = "smith_story")
    public static void questsAndConditionsKnowUpgrades(GameTestHelper helper) {
        Forge forge = new Forge(helper, "story", new BlacksmithRole());
        ServerPlayer player = forge.player;
        var service = forge.mod.getApplicationService();
        Quest quest = new Quest(NamespacedId.of("storynpcs:test/smith_quest"), "Sharper");
        quest.setObjectives(List.of(new QuestObjective("sword", QuestObjective.Type.UPGRADE_ITEM, "#minecraft:swords", 2),
                new QuestObjective("any", QuestObjective.Type.UPGRADE_ITEM, "*", 3)));
        helper.assertFalse(service.saveQuest(quest).hasErrors(), "the quest should save");
        helper.assertTrue(service.mutateQuestProgression(QuestProgressionMutationRequest.start("system", null,
                player.getUUID(), quest.getId(), service.currentQuestProgressionRevision(player.getUUID()),
                UUID.randomUUID())).applied(), "the quest should start");
        give(player, Items.EMERALD, 20);
        give(player, Items.IRON_INGOT, 20);
        player.getInventory().setItem(20, new ItemStack(Items.IRON_SWORD));
        player.getInventory().setItem(21, new ItemStack(Items.IRON_HELMET));
        helper.assertFalse(meets(forge, "#minecraft:swords", ">=", "1"), "no level yet");
        forge.tryOnce(20, false, WORKS);
        forge.tryOnce(21, false, WORKS);
        var counts = forge.mod.getProgressionRepository().getOrCreate(player.getUUID()).peekQuestState(quest.getId())
                .getObjectiveCounts();
        helper.assertTrue(counts.getOrDefault("sword", 0) == 1 && counts.getOrDefault("any", 0) == 2,
                "one sword, two of anything, got " + counts);
        helper.assertTrue(meets(forge, "#minecraft:swords", ">=", "1"), "a sword with a level");
        helper.assertTrue(meets(forge, "*", "<", "2"), "nothing higher");
        helper.assertFalse(meets(forge, "minecraft:bow", ">=", "1"), "no bow");
        player.setItemSlot(EquipmentSlot.HEAD, leveled(Items.GOLDEN_HELMET, 6));
        helper.assertTrue(meets(forge, "*", "==", "6"), "what is worn counts too");
        forge.close();
    }

    private static boolean meets(Forge forge, String target, String operator, String value) {
        return forge.mod.getApplicationService().meetsConditions(forge.player.getUUID(),
                List.of(new DialogueCondition(DialogueCondition.Type.GEAR_LEVEL, target, operator, value)));
    }

    // ---- helpers ----

    private static void near(GameTestHelper helper, double is, double should, String what) {
        helper.assertTrue(Math.abs(is - should) < 0.01, what + " should be " + should + ", is " + is);
    }

    private static ItemStack leveled(Item item, int level) {
        ItemStack stack = new ItemStack(item);
        new GearUpgrade(level, 0).putOn(stack);
        return stack;
    }

    private static void give(ServerPlayer player, Item item, int count) {
        player.getInventory().add(new ItemStack(item, count));
    }

    /** A blacksmith, a player in front of it, and what they do. */
    private static final class Forge {
        final GameTestHelper helper;
        final StoryNpcs mod;
        final ServerPlayer player;
        final Smithy smithy;

        @SuppressWarnings("removal")
        Forge(GameTestHelper helper, String name, BlacksmithRole role) {
            this.helper = helper;
            this.mod = StoryNpcsAccess.mod(helper.getLevel());
            this.player = helper.makeMockServerPlayerInLevel();
            NpcDefinition brunna = new NpcDefinition(NamespacedId.of("storynpcs:test/smith_" + name), "Brunna");
            brunna.setBlacksmith(role);
            mod.getApplicationService().deleteNpc(brunna.getId()); // the test world is kept between runs
            mod.getApplicationService().createNpc(brunna);
            StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), BlockPos.ZERO);
            npc.setDefinitionId(brunna.getId().toString());
            this.smithy = new Smithy(mod, player, npc);
        }

        List<Integer> slots() { return smithy.view(null).gear().stream().map(GearRow::slot).toList(); }

        GearRow row(int slot) {
            return smithy.view(null).gear().stream().filter(row -> row.slot() == slot).findFirst()
                    .orElseThrow(() -> new IllegalStateException("nothing in slot " + slot));
        }

        Component tryOnce(int slot, boolean isProtected, int roll) {
            return smithy.upgrade(row(slot).offer(), isProtected, () -> roll);
        }

        void is(int slot, int level, int failures, String why) {
            GearUpgrade is = GearUpgrade.of(player.getInventory().getItem(slot));
            helper.assertTrue(is.equals(new GearUpgrade(level, failures)), why + ", got " + is);
        }

        void has(Item item, int count, String why) {
            int held = player.getInventory().countItem(item);
            helper.assertTrue(held == count, why + ", got " + held);
        }

        void close() {
            player.getServer().getPlayerList().remove(player);
            helper.succeed();
        }
    }
}
