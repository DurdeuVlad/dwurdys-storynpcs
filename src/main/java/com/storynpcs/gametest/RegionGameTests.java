package com.storynpcs.gametest;

import com.mojang.authlib.GameProfile;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.level.LevelSource;
import com.storynpcs.domain.level.NpcLevel;
import com.storynpcs.domain.level.NpcRank;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.region.RegionRule;
import com.storynpcs.domain.region.RegionRule.Decision;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.item.CreatorToolItem;
import com.storynpcs.item.StoryNpcsItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

import java.util.List;
import java.util.UUID;

/** Named parts of the world: their levels, their rules and who may come in. */
public class RegionGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void rulesForbidPlayersToChangeTheRegion(GameTestHelper helper) {
        Region region = region(helper, "rules", 1);
        region.setRule(RegionRule.BUILD, Decision.DENY);
        region.setRule(RegionRule.CONTAINERS, Decision.DENY);
        region.setRule(RegionRule.USE, Decision.DENY);
        save(helper, region);
        ServerPlayer player = player(helper, "Builder");
        BlockPos floor = new BlockPos(1, 1, 1);
        helper.setBlock(floor, Blocks.STONE);
        helper.assertFalse(player.gameMode.destroyBlock(helper.absolutePos(floor)), "breaking is refused");
        helper.assertBlockPresent(Blocks.STONE, floor);

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIRT, 5));
        use(helper, player, floor);
        helper.assertBlockPresent(Blocks.AIR, floor.above());
        helper.assertTrue(player.getMainHandItem().getCount() == 5, "and nothing is used up");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        look(helper, player, floor);
        player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
        helper.assertBlockPresent(Blocks.AIR, floor.above());

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.setBlock(floor.above(), Blocks.CHEST);
        use(helper, player, floor.above());
        helper.assertTrue(player.containerMenu == player.inventoryMenu, "the chest stays shut");
        helper.setBlock(floor.above(), Blocks.OAK_DOOR);
        use(helper, player, floor.above());
        helper.assertFalse(helper.getBlockState(floor.above()).getValue(DoorBlock.OPEN), "and the door");

        region.setRules(null);
        save(helper, region);
        use(helper, player, floor.above());
        helper.assertTrue(helper.getBlockState(floor.above()).getValue(DoorBlock.OPEN), "without the rule it opens");
        helper.setBlock(floor.above(), Blocks.AIR);
        helper.assertTrue(player.gameMode.destroyBlock(helper.absolutePos(floor)), "and blocks break");
        finish(helper, region, player);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void playersCannotHurtEachOther(GameTestHelper helper) {
        Region region = region(helper, "peace", 1);
        region.setRule(RegionRule.PVP, Decision.DENY);
        save(helper, region);
        ServerPlayer attacker = player(helper, "Attacker");
        ServerPlayer victim = player(helper, "Victim");
        var server = helper.getLevel().getServer();
        boolean fights = helper.getLevel().getGameRules().get(GameRules.PVP);
        // Players cannot be hurt right after they join.
        helper.runAfterDelay(65, () -> {
            helper.getLevel().getGameRules().set(GameRules.PVP, true, server);
            float before = victim.getHealth();
            victim.hurt(attacker.damageSources().playerAttack(attacker), 4);
            helper.assertTrue(victim.getHealth() == before, "no fights in this region");
            // The server of the tests gives its operators no level by itself.
            server.getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(attacker.nameAndId(), net.minecraft.server.permissions.LevelBasedPermissionSet.OWNER, true));
            helper.assertTrue(com.storynpcs.permission.Right.REGIONS.has(attacker), "an operator now");
            victim.hurt(attacker.damageSources().playerAttack(attacker), 4);
            server.getPlayerList().getOps().remove(attacker.nameAndId());
            helper.assertTrue(victim.getHealth() == before, "not even with an operator");
            victim.hurt(attacker.damageSources().fall(), 1);
            helper.assertTrue(victim.getHealth() < before, "but falling hurts");
            victim.setHealth(before);
            victim.invulnerableTime = 0;
            region.setRules(null);
            save(helper, region);
            victim.hurt(attacker.damageSources().playerAttack(attacker), 4);
            helper.getLevel().getGameRules().set(GameRules.PVP, fights, server);
            helper.assertTrue(victim.getHealth() < before, "without the rule they fight");
            finish(helper, region, attacker, victim);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void theWorldKeepsToTheRulesToo(GameTestHelper helper) {
        Region region = region(helper, "quiet", 1);
        region.setRule(RegionRule.EXPLOSIONS, Decision.DENY);
        region.setRule(RegionRule.MONSTERS, Decision.DENY);
        region.setRule(RegionRule.MOB_GRIEFING, Decision.DENY);
        save(helper, region);
        BlockPos dirt = new BlockPos(1, 1, 1);
        helper.setBlock(dirt, Blocks.DIRT);
        Vec3 place = helper.absoluteVec(new Vec3(1.5, 2.2, 1.5));
        helper.getLevel().explode(null, place.x, place.y, place.z, 2, Level.ExplosionInteraction.TNT);
        helper.assertBlockPresent(Blocks.DIRT, dirt);
        helper.assertFalse(spawns(helper, EntityType.ZOMBIE, EntitySpawnReason.NATURAL), "no zombie comes by itself");
        helper.assertTrue(spawns(helper, EntityType.ZOMBIE, EntitySpawnReason.SPAWNER), "but one from a spawner");
        helper.assertTrue(spawns(helper, EntityType.COW, EntitySpawnReason.NATURAL), "and a cow");
        var enderman = EntityType.ENDERMAN.create(helper.getLevel(), EntitySpawnReason.COMMAND);
        enderman.snapTo(place);
        helper.assertFalse(EventHooks.canEntityGrief(helper.getLevel(), enderman), "endermen take nothing");
        region.setRules(null);
        save(helper, region);
        helper.assertTrue(EventHooks.canEntityGrief(helper.getLevel(), enderman), "without the rule they do");
        helper.getLevel().explode(null, place.x, place.y, place.z, 2, Level.ExplosionInteraction.TNT);
        helper.assertBlockPresent(Blocks.AIR, dirt);
        finish(helper, region);
    }

    private static boolean spawns(GameTestHelper helper, EntityType<? extends net.minecraft.world.entity.Mob> type,
                                  EntitySpawnReason how) {
        var mob = type.create(helper.getLevel(), how);
        mob.snapTo(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        EventHooks.finalizeMobSpawn(mob, helper.getLevel(),
                helper.getLevel().getCurrentDifficultyAt(mob.blockPosition()), how, null);
        boolean stays = !mob.isSpawnCancelled();
        mob.discard();
        return stays;
    }

    /** The console makes a region, changes everything about it and deletes it, without the editor. */
    @GameTest(template = TEMPLATE)
    public static void commandsDoItAll(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1)).above(60);
        String corner = at.getX() + " " + at.getY() + " " + at.getZ();
        String id = "storynpcs:command_lake";
        run(helper, "region create " + corner + " " + corner + " Command Lake");
        java.util.function.Supplier<Region> now = () -> mod.getRegistry().getRegion(NamespacedId.of(id)).orElse(null);
        helper.assertTrue(now.get() != null && now.get().getAreas().size() == 1, "made");
        run(helper, "region area " + id + " add 100 0 100 120 20 120");
        run(helper, "region area " + id + " remove 1");
        run(helper, "region set " + id + " minLevel 5");
        run(helper, "region set " + id + " subtitle Cold and deep");
        run(helper, "region rule " + id + " build deny");
        Region lake = now.get();
        helper.assertTrue(lake.getAreas().size() == 1 && lake.getAreas().get(0).contains(110, 10, 110), "areas");
        helper.assertTrue(lake.getMinLevel() == 5 && lake.getSubtitle().equals("Cold and deep"), "fields");
        helper.assertTrue(lake.decision(RegionRule.BUILD).orElse(null) == Decision.DENY, "rule");
        run(helper, "region rule " + id + " build default");
        run(helper, "region set " + id + " subtitle");
        lake = now.get();
        helper.assertTrue(lake.decision(RegionRule.BUILD).isEmpty() && !"Cold and deep".equals(lake.getSubtitle()), "taken back");
        run(helper, "region delete " + id);
        helper.assertTrue(now.get() == null, "deleted");
        helper.succeed();
    }

    private static void run(GameTestHelper helper, String command) {
        var server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withLevel(helper.getLevel()),
                "storynpcs " + command);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void aPlayerFindsTheRegionOnce(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        Region region = region(helper, "found", 1);
        region.setFoundXp(30);
        save(helper, region);
        ServerPlayer player = player(helper, "Finder");
        var inside = new DialogueCondition(DialogueCondition.Type.REGION, region.getId().toString(), "==", "");
        var found = new DialogueCondition(DialogueCondition.Type.REGION_FOUND, region.getId().toString(), "==", "");
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(player.totalExperience == 30, "experience for it, got " + player.totalExperience);
            helper.assertTrue(meets(mod, player, inside) && meets(mod, player, found), "conditions know it");
            player.snapTo(player.getX() + 100, player.getY(), player.getZ());
            player.setNoGravity(true);
            helper.assertFalse(meets(mod, player, inside), "it is not there any more");
            helper.assertTrue(meets(mod, player, found), "but was");
        });
        helper.runAfterDelay(40, () -> player.snapTo(helper.absoluteVec(new Vec3(1.5, 1, 1.5))));
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(player.totalExperience == 30, "only the first time");
            finish(helper, region, player);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void whoIsTooWeakIsSentBack(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        Region region = region(helper, "closed", 1);
        region.setEnterLevel(20);
        save(helper, region);
        ServerPlayer player = player(helper, "Weakling");
        Vec3 outside = helper.absoluteVec(new Vec3(1.5, 1, 1.5)).add(0, 40, 0);
        Vec3 inside = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.setNoGravity(true);
        player.getAbilities().flying = true;
        player.snapTo(outside);
        helper.runAfterDelay(20, () -> player.snapTo(inside));
        helper.runAfterDelay(35, () -> {
            helper.assertTrue(player.position().distanceTo(outside) < 1, "sent back, is at " + player.position());
            mod.getPlayerLevels().set(player, 20);
            player.snapTo(inside);
        });
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(player.position().distanceTo(inside) < 1, "strong enough now");
            mod.getPlayerLevels().set(player, 1);
        });
        helper.runAfterDelay(65, () -> {
            helper.assertTrue(player.position().distanceTo(inside) < 1, "whoever is inside may stay");
            finish(helper, region, player);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void npcsTakeTheLevelOfTheirRegion(GameTestHelper helper) {
        Region region = region(helper, "levels", 1);
        region.setMinLevel(11);
        save(helper, region);
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        NamespacedId id = NamespacedId.of("storynpcs:test/region_wolf");
        NpcDefinition definition = new NpcDefinition(id, "Wolf");
        definition.getStats().setMaxHealth(20);
        NpcLevel level = new NpcLevel(1, 1);
        level.setFrom(LevelSource.REGION);
        level.setRank(NpcRank.ELITE);
        definition.setLevel(level);
        mod.getApplicationService().deleteNpc(id);
        mod.getApplicationService().createNpc(definition);
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), new BlockPos(1, 1, 1));
        npc.setDefinitionId(id.toString());
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(npc.getNpcLevel() == 11, "level of the region, got " + npc.getNpcLevel());
            double expected = 20 * ServerSettings.levelGrowth().health().factor(11, NpcRank.ELITE, 1);
            helper.assertTrue(Math.abs(npc.getMaxHealth() - expected) < 0.01, "health " + npc.getMaxHealth());
            npc.discard();
            finish(helper, region);
        });
    }

    /** NPCs near the world spawn are loaded before the server has read their files. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aRestartKeepsTheLevelAndTheWounds(GameTestHelper helper) {
        var service = StoryNpcsAccess.mod(helper.getLevel()).getApplicationService();
        NamespacedId id = NamespacedId.of("storynpcs:test/restarted_wolf");
        service.deleteNpc(id);
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), new BlockPos(1, 1, 1));
        CompoundTag saved = WorkGameTests.saved(npc);
        saved.putString("StoryNpcDefinitionId", id.toString());
        saved.putInt("StoryNpcLevel", 37);
        saved.putFloat("Health", 30);
        WorkGameTests.load(npc, saved);
        helper.runAfterDelay(25, () -> {
            NpcDefinition definition = new NpcDefinition(id, "Wolf");
            definition.getStats().setMaxHealth(20);
            definition.setLevel(new NpcLevel(1, 100));
            service.createNpc(definition);
            npc.applyDefinition();
            helper.assertTrue(npc.getNpcLevel() == 37, "still level 37, got " + npc.getNpcLevel());
            helper.assertTrue(npc.getMaxHealth() > 30 && npc.getHealth() == 30, "still 30 health, got " + npc.getHealth());
            npc.discard();
            service.deleteNpc(id);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void creatorToolsBreakNoBlock(GameTestHelper helper) {
        BlockPos place = helper.absolutePos(new BlockPos(1, 1, 1));
        helper.getLevel().setBlockAndUpdate(place, Blocks.STONE.defaultBlockState());
        ServerPlayer player = player(helper, "Builder");
        player.setGameMode(GameType.CREATIVE);
        for (var item : StoryNpcsItems.ITEMS.getEntries()) {
            if (!CreatorToolItem.isCreatorTool(item.get())) continue;
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item.get()));
            player.gameMode.destroyBlock(place);
            helper.assertTrue(helper.getLevel().getBlockState(place).is(Blocks.STONE), item.getId() + " breaks a block");
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.gameMode.destroyBlock(place);
        helper.assertTrue(helper.getLevel().getBlockState(place).isAir(), "a hand still does");
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    // ---- fixtures ----

    private static Region region(GameTestHelper helper, String name, int reach) {
        BlockPos middle = helper.absolutePos(new BlockPos(1, 1, 1));
        Region region = new Region(NamespacedId.of("storynpcs:test/region_" + name), name);
        region.setDimension(NamespacedId.of(helper.getLevel().dimension().identifier().toString()));
        region.setAreas(List.of(new RegionArea(middle.getX() - reach, middle.getY() - 2, middle.getZ() - reach,
                middle.getX() + reach, middle.getY() + 4, middle.getZ() + reach)));
        return region;
    }

    private static void save(GameTestHelper helper, Region region) {
        var result = StoryNpcsAccess.mod(helper.getLevel()).getApplicationService().saveRegion(region);
        helper.assertFalse(result.hasErrors(), result.formatReport(3));
    }

    private static void finish(GameTestHelper helper, Region region, ServerPlayer... players) {
        StoryNpcsAccess.mod(helper.getLevel()).getRegistry().removeRegion(region.getId());
        for (ServerPlayer player : players) player.level().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    private static boolean meets(StoryNpcs mod, ServerPlayer player, DialogueCondition condition) {
        return mod.getApplicationService().meetsConditions(player.getUUID(), List.of(condition));
    }

    private static void use(GameTestHelper helper, ServerPlayer player, BlockPos block) {
        BlockPos place = helper.absolutePos(block);
        player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(place), Direction.UP, place, false));
    }

    private static void look(GameTestHelper helper, ServerPlayer player, BlockPos block) {
        player.snapTo(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        player.setXRot(90);
        player.setYRot(0);
    }

    /** A player with a name of their own: commands find players by it. */
    static ServerPlayer player(GameTestHelper helper, String name) {
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        var server = helper.getLevel().getServer();
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.snapTo(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        return player;
    }
}
