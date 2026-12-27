package com.storynpcs.gametest;

import com.mojang.authlib.GameProfile;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.npc.NpcAvailability;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.routine.Activity;
import com.storynpcs.domain.routine.RoutineStep;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.site.Look;
import com.storynpcs.domain.site.Site;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.site.SiteWorkshop;
import com.storynpcs.runtime.site.SeesSitesHere;
import com.storynpcs.runtime.site.Sites;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Places that look different to different players: what somebody sees is solid for them, and for nobody else. */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SiteGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final String OAK_DOOR = "minecraft:oak_door[facing=south,half=%s,hinge=left,open=false,powered=false]";
    private static final BlockPos DOOR = new BlockPos(3, 1, 5);

    private SiteGameTests() {}

    // ---- helpers ----

    private static StoryNpcs mod(GameTestHelper helper) { return StoryNpcsAccess.mod(helper.getLevel()); }

    private static Sites sites(GameTestHelper helper) { return mod(helper).getSites(); }

    private static BlockPos at(GameTestHelper helper, BlockPos pos) { return WorkGameTests.at(helper, pos); }

    private static BlockPos at(GameTestHelper helper, int x, int y, int z) { return at(helper, new BlockPos(x, y, z)); }

    /** @param blocks the block at each place of the test; null where the world shows */
    private static Schematic look(BlockPos from, BlockPos to, Function<BlockPos, String> blocks) {
        int width = to.getX() - from.getX() + 1, height = to.getY() - from.getY() + 1, length = to.getZ() - from.getZ() + 1;
        List<String> palette = new java.util.ArrayList<>(List.of("minecraft:structure_void"));
        int[] cells = new int[width * height * length];
        for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
            String block = blocks.apply(pos.immutable());
            if (block == null) continue;
            if (!palette.contains(block)) palette.add(block);
            BlockPos cell = pos.subtract(from);
            cells[cell.getX() + width * (cell.getZ() + length * cell.getY())] = palette.indexOf(block);
        }
        return new Schematic("look", width, height, length, palette, cells, List.of(), List.of());
    }

    private static Site site(GameTestHelper helper, String name, BlockPos from, BlockPos to, String... looks) {
        BlockPos low = at(helper, from), high = at(helper, to);
        Site site = new Site(NamespacedId.of("gametest:site_" + name), name,
                NamespacedId.of(helper.getLevel().dimension().location().toString()),
                new RegionArea(low.getX(), low.getY(), low.getZ(), high.getX(), high.getY(), high.getZ()));
        site.setLooks(java.util.Arrays.stream(looks).map(key -> new Look(key, "")).toList());
        site.setFade(false);
        return site;
    }

    private static void save(GameTestHelper helper, Site site) {
        var result = mod(helper).getApplicationService().saveSite(site);
        helper.assertFalse(result.hasErrors(), result.formatReport(3));
    }

    private static void write(GameTestHelper helper, Site site, String look, Schematic blocks) {
        try {
            sites(helper).files().write(site.getId(), look, blocks);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        sites(helper).reload();
    }

    private static void finish(GameTestHelper helper, Site site, ServerPlayer... players) {
        mod(helper).getRegistry().removeSite(site.getId());
        for (ServerPlayer player : players) WorkGameTests.leave(player);
    }

    private static ServerPlayer player(GameTestHelper helper, BlockPos where) {
        ServerPlayer player = MockPlayers.join(helper);
        player.moveTo(Vec3.atBottomCenterOf(at(helper, where)));
        return player;
    }

    private static boolean isSolid(net.minecraft.world.entity.LivingEntity player, BlockPos pos) {
        return player.level().getBlockCollisions(player, new AABB(pos).deflate(0.2)).iterator().hasNext();
    }

    // ---- the blocks of a look ----

    @GameTest(template = TEMPLATE, batch = "site_blocks")
    public static void blocksStayWhereTheyAreWhenTheAreaChanges(GameTestHelper helper) {
        BlockPos from = new BlockPos(2, 20, 2), to = new BlockPos(4, 21, 3);
        Site site = site(helper, "blocks", from, to, "ruins");
        save(helper, site);
        Schematic plain = look(from, to, pos -> pos.equals(from) ? "minecraft:stone" : pos.equals(from.east()) ? "minecraft:air"
                : pos.equals(to) ? "minecraft:barrel[facing=up,open=false]" : null);
        CompoundTag contents = new CompoundTag();
        contents.putString("CustomName", "\"Mill\"");
        write(helper, site, "ruins", new Schematic("ruins", plain.width(), plain.height(), plain.length(), plain.palette(), plain.blocks(),
                List.of(new Schematic.BlockEntityRecord(2, 1, 1, "minecraft:barrel", contents)), List.of()));
        var server = helper.getLevel().getServer();
        for (int round = 0; round < 2; round++) {
            var blocks = sites(helper).blocks(server, site.getId(), "ruins");
            helper.assertTrue(blocks != null, "the look is read");
            helper.assertTrue(see(blocks, at(helper, from)).is(Blocks.STONE), "a block is at its place");
            helper.assertTrue(see(blocks, at(helper, from.east())).isAir(), "air is a block too");
            helper.assertTrue(see(blocks, at(helper, from.south())) == null, "nothing at all is the world");
            helper.assertTrue(see(blocks, at(helper, to)).is(Blocks.BARREL), "the last block too");
            helper.assertTrue(blocks.contents(at(helper, to)) != null, "with what belongs to it");
            helper.assertTrue(see(blocks, at(helper, from.below(3))) == null, "outside is the world");
            BlockPos low = at(helper, from.offset(-2, -1, 0)), high = at(helper, to.offset(0, 0, 3));
            site.setArea(new RegionArea(low.getX(), low.getY(), low.getZ(), high.getX(), high.getY(), high.getZ()));
            save(helper, site); // the second round looks at the larger area
        }
        BlockPos low = at(helper, from.east());
        site.setArea(new RegionArea(low.getX(), low.getY(), low.getZ(), low.getX() + 1, low.getY(), low.getZ()));
        save(helper, site);
        var rest = sites(helper).blocks(server, site.getId(), "ruins");
        helper.assertTrue(see(rest, low).isAir() && see(rest, at(helper, from)) == null, "a smaller area cuts the rest off");
        finish(helper, site);
        helper.succeed();
    }

    private static BlockState see(com.storynpcs.runtime.site.LookBlocks blocks, BlockPos pos) { return blocks.at(pos.getX(), pos.getY(), pos.getZ()); }

    // ---- players ----

    /** A house in the look where the world has air, and air in the look where the world has a wall. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "site_players")
    public static void whatAPlayerSeesIsSolidForThem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WorkGameTests.ground(helper);
        BlockPos from = new BlockPos(1, 1, 1), to = new BlockPos(5, 4, 5), wall = new BlockPos(2, 1, 2), floor = new BlockPos(4, 3, 4);
        WorkGameTests.set(helper, wall, Blocks.STONE);
        BlockPos door = new BlockPos(2, 1, 4);
        Site site = site(helper, "players", from, to, "rebuilt");
        save(helper, site);
        write(helper, site, "rebuilt", look(from, to, pos -> pos.equals(wall) ? "minecraft:air" : pos.equals(floor) ? "minecraft:oak_planks"
                : pos.equals(door) ? OAK_DOOR.formatted("lower") : pos.equals(door.above()) ? OAK_DOOR.formatted("upper") : null));
        ServerPlayer old = player(helper, new BlockPos(7, 1, 7)), fresh = player(helper, new BlockPos(7, 1, 7));
        mod(helper).getApplicationService().giveLook(old.getUUID(), site.getId(), "rebuilt");
        helper.runAfterDelay(30, () -> {
            Checks.assertValueEqual(helper, sites(helper).lookOf(old.getUUID(), site.getId()), "rebuilt", "what the first player sees");
            Checks.assertValueEqual(helper, sites(helper).lookOf(fresh.getUUID(), site.getId()), Look.WORLD, "what the second one sees");
            helper.assertTrue(isSolid(old, at(helper, floor)) && !isSolid(fresh, at(helper, floor)), "the floor holds only the first");
            helper.assertTrue(!isSolid(old, at(helper, wall)) && isSolid(fresh, at(helper, wall)), "the wall stops only the second");

            Vec3 above = Vec3.atBottomCenterOf(at(helper, floor.above(3))), below = above.subtract(0, 6, 0);
            helper.assertTrue(level.clip(new ClipContext(above, below, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, old))
                    .getBlockPos().equals(at(helper, floor)), "the look of the first one ends at the floor");
            Arrow arrow = new Arrow(level, old);
            arrow.moveTo(above.x, above.y - 1, above.z);
            var hit = level.clip(new ClipContext(above, below, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, arrow));
            helper.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(at(helper, floor)), "their arrows too");
            Vec3 beside = Vec3.atCenterOf(at(helper, floor.west(2)));
            arrow.moveTo(beside.x, beside.y, beside.z);
            arrow.setDeltaMovement(0.9, 0, 0);
            for (int tick = 0; tick < 10; tick++) arrow.tick();
            double stuck = arrow.getY();
            for (int tick = 0; tick < 10; tick++) arrow.tick();
            helper.assertTrue(arrow.getX() > beside.x + 1 && arrow.getY() == stuck && arrow.blockPosition().getY() == at(helper, floor).getY(),
                    "an arrow stays in the wall, but it is at " + arrow.position());
            arrow.discard();

            helper.assertFalse(old.gameMode.destroyBlock(at(helper, wall)), "nobody breaks what they do not see");
            helper.assertTrue(level.getBlockState(at(helper, wall)).is(Blocks.STONE), "and the world stays as it is");

            old.moveTo(Vec3.atBottomCenterOf(at(helper, door.south(2))));
            use(old, at(helper, door));
            var blocks = sites(helper).blocks(level.getServer(), site.getId(), "rebuilt");
            helper.assertTrue(see(blocks, at(helper, door)).getValue(DoorBlock.OPEN)
                    && see(blocks, at(helper, door.above())).getValue(DoorBlock.OPEN), "a door of the look opens, both halves");
            helper.assertTrue(level.getBlockState(at(helper, door)).isAir(), "but there is none in the world");

            WorkGameTests.set(helper, wall, Blocks.AIR);
            // Two players, because each of them is looked after in another tick.
            sites(helper).tryOut(fresh, site.getId(), "rebuilt");
        });
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(isSolid(old, at(helper, floor)) && isSolid(fresh, at(helper, floor)), "now the floor holds both");
            ServerSettings.SITES_ENABLED.set(false);
        });
        helper.runAfterDelay(53, () -> {
            boolean isGone = !isSolid(old, at(helper, floor)) && !isSolid(fresh, at(helper, floor));
            ServerSettings.SITES_ENABLED.set(true);
            helper.assertTrue(isGone, "switched off, everybody is back in the world");
            finish(helper, site, old, fresh);
            helper.succeed();
        });
    }

    private static void use(ServerPlayer player, BlockPos pos) {
        player.gameMode.useItemOn(player, player.level(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "site_grows")
    public static void nobodyIsLeftInsideAWall(GameTestHelper helper) {
        WorkGameTests.ground(helper);
        BlockPos from = new BlockPos(1, 1, 1), to = new BlockPos(5, 4, 5);
        Site site = site(helper, "grows", from, to, "full");
        save(helper, site);
        write(helper, site, "full", look(from, to, pos -> pos.getY() <= 2 ? "minecraft:stone" : null));
        ServerPlayer player = player(helper, new BlockPos(3, 1, 3));
        helper.startSequence().thenIdle(25)
                .thenExecute(() -> {
                    helper.assertTrue(Math.abs(player.getY() - at(helper, from).getY()) < 0.1, "on the ground, at " + player.getY());
                    sites(helper).tryOut(player, site.getId(), "full");
                })
                .thenWaitUntil(() -> helper.assertTrue(Math.abs(player.getY() - at(helper, from).getY() - 2) < 0.1,
                        "on top of the stone, at " + player.getY()))
                .thenExecute(() -> {
                    player.setOnGround(true);
                    sites(helper).tryOut(player, site.getId(), Look.WORLD);
                })
                .thenWaitUntil(() -> helper.assertTrue(Math.abs(player.getY() - at(helper, from).getY()) < 0.1 && player.fallDistance == 0,
                        "on the ground without a fall when the stone is gone, at " + player.getY()))
                .thenExecute(() -> finish(helper, site, player))
                .thenSucceed();
    }

    /** Whoever is there already when a world gets its first site has all chunks, and nothing else would send them the look. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "site_first")
    public static void whoIsThereBeforeTheFirstSiteSeesItToo(GameTestHelper helper) {
        BlockPos from = new BlockPos(1, 1, 1), to = new BlockPos(3, 2, 3);
        // The places that other tests have built are set aside meanwhile.
        var registry = mod(helper).getRegistry();
        List<Site> others = registry.getAllSites();
        others.forEach(other -> registry.removeSite(other.getId()));
        helper.assertFalse(sites(helper).inUse(), "there is no site yet");
        ServerPlayer player = MockPlayers.join(helper, false);
        EmbeddedChannel sent = (EmbeddedChannel) player.connection.connection.channel();
        player.teleportTo(at(helper, 5, 1, 5).getX(), at(helper, 5, 1, 5).getY(), at(helper, 5, 1, 5).getZ());
        helper.getLevel().getChunkSource().move(player);
        Site site = site(helper, "first", from, to, "full");
        site.getLooks().get(0).setConditions(List.of( // everybody sees it
                new DialogueCondition(DialogueCondition.Type.PLAYER_LEVEL, "LEVEL", ">=", "0")));
        helper.startSequence().thenIdle(25)
                .thenExecute(() -> {
                    sent.outboundMessages().clear();
                    save(helper, site);
                    write(helper, site, "full", look(from, to, pos -> "minecraft:gold_block"));
                })
                .thenWaitUntil(() -> {
                    boolean told = sent.outboundMessages().stream().anyMatch(packet -> isGold(packet, at(helper, from)));
                    helper.assertTrue(told, "the blocks of the look are sent");
                })
                .thenExecute(() -> {
                    finish(helper, site, player);
                    others.forEach(registry::registerSite);
                })
                .thenSucceed();
    }

    /** On this version the game sends the chunks around a player before it says that they have joined. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "site_join")
    public static void whoJoinsBesideALookSeesItAtOnce(GameTestHelper helper) {
        BlockPos from = new BlockPos(1, 1, 1), to = new BlockPos(3, 2, 3);
        Site site = site(helper, "join", from, to, "full");
        site.getLooks().get(0).setConditions(List.of( // everybody sees it
                new DialogueCondition(DialogueCondition.Type.PLAYER_LEVEL, "LEVEL", ">=", "0")));
        save(helper, site);
        write(helper, site, "full", look(from, to, pos -> "minecraft:gold_block"));
        ServerPlayer player = MockPlayers.join(helper, false);
        EmbeddedChannel sent = (EmbeddedChannel) player.connection.connection.channel();
        player.teleportTo(at(helper, 5, 1, 5).getX(), at(helper, 5, 1, 5).getY(), at(helper, 5, 1, 5).getZ());
        helper.getLevel().getChunkSource().move(player);
        helper.startSequence().thenIdle(25)
                .thenExecute(() -> {
                    helper.assertTrue(isSolid(player, at(helper, from)), "the look is there for the player");
                    sent.outboundMessages().clear();
                    sites(helper).forget(player.getUUID());
                    ((SeesSitesHere) player).storynpcs$setSiteView(null);
                    sites(helper).onArrival(player);
                    boolean told = sent.outboundMessages().stream().anyMatch(packet -> isGold(packet, at(helper, from)));
                    finish(helper, site, player);
                    helper.assertTrue(told, "the chunks were there before, and the look follows");
                })
                .thenSucceed();
    }

    private static boolean isGold(Object packet, BlockPos where) {
        boolean[] told = {false};
        if (packet instanceof ClientboundSectionBlocksUpdatePacket blocks) {
            blocks.runUpdates((pos, state) -> told[0] |= pos.equals(where) && state.is(Blocks.GOLD_BLOCK));
        }
        return told[0];
    }

    // ---- NPCs ----

    /** Two of them share a place, each for other players: neither is pushed away by somebody whom nobody sees beside it. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "site_shared")
    public static void npcsOfDifferentLooksDoNotPushEachOther(GameTestHelper helper) {
        WorkGameTests.ground(helper);
        ServerPlayer witness = player(helper, new BlockPos(6, 1, 6));
        BlockPos from = new BlockPos(0, 1, 0), to = new BlockPos(4, 3, 4), spot = new BlockPos(2, 1, 2);
        Site site = site(helper, "shared", from, to, "ruins");
        save(helper, site);
        write(helper, site, "ruins", look(from, to, pos -> null));
        StoryNpcEntity before = WorkGameTests.npc(helper, "site_before", spot, def -> {
            NpcAvailability seen = new NpcAvailability();
            seen.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.SITE_LOOK, site.getId().toString(), "==", "ruins")));
            def.setAvailability(seen);
        });
        StoryNpcEntity after = WorkGameTests.npc(helper, "site_after", spot, def -> {});
        after.setPos(after.position().add(0.1, 0, 0)); // the game does not push what stands in the very same place
        Vec3 one = before.position(), two = after.position();
        helper.startSequence().thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(before.position().distanceTo(one) < 0.05 && after.position().distanceTo(two) < 0.05,
                            "both stand where they stood, not " + before.position().subtract(one) + " and " + after.position().subtract(two));
                    finish(helper, site, witness);
                })
                .thenSucceed();
    }

    /** The house is only in the look, and the NPC lives in that look: it goes in by the door and stands on its floor. */
    @GameTest(template = TEMPLATE, timeoutTicks = 500, batch = "site_npc")
    public static void anNpcOfALookWalksThroughItsDoors(GameTestHelper helper) {
        WorkGameTests.ground(helper);
        ServerPlayer witness = player(helper, new BlockPos(12, 1, 3)); // NPCs rest while nobody is near
        BlockPos from = new BlockPos(0, 1, 5), to = new BlockPos(6, 4, 11);
        Site site = site(helper, "npc", from, to, "rebuilt");
        save(helper, site);
        write(helper, site, "rebuilt", look(from, to, pos -> {
            if (pos.equals(DOOR)) return OAK_DOOR.formatted("lower");
            if (pos.equals(DOOR.above())) return OAK_DOOR.formatted("upper");
            boolean isWall = pos.getX() == 0 || pos.getX() == 6 || pos.getZ() == 5 || pos.getZ() == 11 || pos.getY() == 4;
            return isWall ? "minecraft:stone" : null;
        }));
        StoryNpcEntity npc = WorkGameTests.npc(helper, "site_mara", new BlockPos(3, 1, 2), def -> {
            NpcAvailability seen = new NpcAvailability();
            seen.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.SITE_LOOK, site.getId().toString(), "==", "rebuilt")));
            def.setAvailability(seen);
        });
        Vec3 goal = Vec3.atBottomCenterOf(at(helper, 3, 1, 9));
        boolean[] opened = {false};
        helper.onEachTick(() -> {
            var blocks = sites(helper).blocks(helper.getLevel().getServer(), site.getId(), "rebuilt");
            if (blocks != null && see(blocks, at(helper, DOOR)).getValue(DoorBlock.OPEN)) opened[0] = true;
            Vec3 place = npc.position().subtract(Vec3.atLowerCornerOf(at(helper, BlockPos.ZERO)));
            boolean isInWall = place.x > 0.3 && place.x < 6.7 && place.z > 5.3 && place.z < 5.7 && Math.abs(place.x - 3.5) > 0.5;
            helper.assertFalse(isInWall, "it does not walk through the wall, but is at " + place);
            if (npc.getNavigation().isDone() && npc.position().distanceTo(goal) > 1.5) npc.getNavigation().moveTo(goal.x, goal.y, goal.z, 1);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(npc.position().distanceTo(goal) < 1.6, "it is inside, but is at "
                    + npc.position().subtract(Vec3.atLowerCornerOf(at(helper, BlockPos.ZERO))) + ", path " + npc.getNavigation().getPath());
            helper.assertTrue(opened[0], "it went through the door");
            finish(helper, site, witness);
        });
    }

    // ---- the building place ----

    @GameTest(template = TEMPLATE, timeoutTicks = 1200, batch = "site_workshop")
    public static void whatIsBuiltInTheBuildingPlaceIsTheLook(GameTestHelper helper) {
        WorkGameTests.ground(helper);
        BlockPos from = new BlockPos(1, 1, 1), to = new BlockPos(5, 4, 5), pillar = new BlockPos(2, 1, 2), made = new BlockPos(3, 2, 3);
        WorkGameTests.set(helper, pillar, Blocks.GOLD_BLOCK);
        Site site = site(helper, "workshop", from, to, "rebuilt");
        save(helper, site);
        ServerPlayer author = player(helper, new BlockPos(7, 1, 7));
        author.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        Vec3 home = author.position();
        ServerLevel level = helper.getLevel();
        DungeonGameTests.addDimension(level.getServer(), SiteWorkshop.Keys.SITES);
        helper.onEachTick(() -> java.util.concurrent.locks.LockSupport.parkNanos(2_000_000)); // time to load the land
        ServerLevel place = level.getServer().getLevel(SiteWorkshop.Keys.SITES);
        helper.assertTrue(place != null, "there is a world for building");
        var workshop = sites(helper).workshop();
        helper.startSequence()
                .thenExecute(() -> helper.assertTrue(workshop.visit(author, site, "rebuilt", null).isEmpty(), "the place opens"))
                .thenWaitUntil(() -> helper.assertTrue(SiteWorkshop.isWorkshop(author.level()), "the author is there"))
                .thenExecute(() -> {
                    helper.assertTrue(workshop.buildingOf(author).filter(one -> one.look().equals("rebuilt")).isPresent(), "at this look");
                    helper.assertTrue(place.getBlockState(at(helper, pillar)).is(Blocks.GOLD_BLOCK), "it begins as the world");
                    helper.assertTrue(author.gameMode.destroyBlock(at(helper, pillar)), "blocks of the place can be changed");
                    place.setBlockAndUpdate(at(helper, made), Blocks.DIAMOND_BLOCK.defaultBlockState());
                    BlockPos scenery = at(helper, 7, 0, 7);
                    helper.assertFalse(place.getBlockState(scenery).isAir(), "with the land around it");
                    helper.assertFalse(author.gameMode.destroyBlock(scenery), "which nobody changes");
                    helper.assertTrue(workshop.save(author, false, true).isEmpty(), "it can be saved and closed");
                })
                .thenWaitUntil(() -> helper.assertTrue(sites(helper).hasBlocks(level.getServer(), site.getId(), "rebuilt"), "the look is written"))
                .thenWaitUntil(() -> helper.assertTrue(place.hasChunkAt(at(helper, made)) && place.getBlockState(at(helper, made)).isAir()
                        || !place.hasChunkAt(at(helper, made)), "the place is empty again"))
                .thenExecute(() -> {
                    var blocks = sites(helper).blocks(level.getServer(), site.getId(), "rebuilt");
                    helper.assertTrue(see(blocks, at(helper, made)).is(Blocks.DIAMOND_BLOCK), "with the new block");
                    helper.assertTrue(see(blocks, at(helper, pillar)).isAir(), "and without the broken one");
                    helper.assertTrue(see(blocks, at(helper, 4, 1, 4)) == null, "all else is left to the world");
                    helper.assertTrue(level.getBlockState(at(helper, pillar)).is(Blocks.GOLD_BLOCK), "nothing happened in the world");
                })
                .thenWaitUntil(() -> helper.assertTrue(author.level() == level && author.position().distanceTo(home) < 1,
                        "the author is back, at " + author.position()))
                .thenExecute(() -> {
                    WorkGameTests.set(helper, pillar, Blocks.AIR);
                    finish(helper, site, author);
                })
                .thenSucceed();
    }

    /** The bed is only in the look: whoever lives there sleeps in it all night, and gets out of it in the morning. */
    @GameTest(template = TEMPLATE, timeoutTicks = 700, batch = "site_bed")
    public static void anNpcOfALookSleepsInItsBed(GameTestHelper helper) {
        WorkGameTests.ground(helper);
        RoutineGameTests.clock(helper, "12:00");
        ServerPlayer witness = player(helper, new BlockPos(12, 1, 3));
        BlockPos from = new BlockPos(0, 1, 5), to = new BlockPos(6, 4, 11), head = new BlockPos(3, 1, 9);
        Site site = site(helper, "bed", from, to, "rebuilt");
        save(helper, site);
        write(helper, site, "rebuilt", look(from, to, pos -> pos.equals(head) ? "minecraft:red_bed[facing=south,occupied=false,part=head]"
                : pos.equals(head.north()) ? "minecraft:red_bed[facing=south,occupied=false,part=foot]" : null));
        RoutineStep sleep = new RoutineStep("22:00", Activity.SLEEP);
        sleep.setPlace(RoutineGameTests.place(helper, head));
        StoryNpcEntity npc = WorkGameTests.npc(helper, "site_sleeper", new BlockPos(3, 1, 2), def -> {
            NpcAvailability seen = new NpcAvailability();
            seen.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.SITE_LOOK, site.getId().toString(), "==", "rebuilt")));
            def.setAvailability(seen);
            def.setRoutine(RoutineGameTests.day(RoutineGameTests.work(), sleep));
        });
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> RoutineGameTests.clock(helper, "23:00"))
                .thenWaitUntil(() -> helper.assertTrue(npc.isSleeping(), "it lies in bed, is at " + npc.position()))
                .thenIdle(45)
                .thenExecute(() -> {
                    helper.assertTrue(npc.getSleepingPos().filter(at(helper, head)::equals).isPresent(), "and stays there");
                    RoutineGameTests.clock(helper, "08:30");
                })
                .thenWaitUntil(() -> helper.assertFalse(npc.isSleeping(), "it is up in the morning"))
                .thenExecute(() -> {
                    helper.assertTrue(isSolid(npc, at(helper, head)), "the bed is still there");
                    helper.assertFalse(npc.level().getBlockCollisions(npc, npc.getBoundingBox().deflate(0.01)).iterator().hasNext(),
                            "it stands beside the bed, not in it, at " + npc.position());
                    RoutineGameTests.clock(helper, "12:00");
                    finish(helper, site, witness);
                })
                .thenSucceed();
    }
}
