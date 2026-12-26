package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.domain.role.trader.TraderRole;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.integration.Integration;
import com.storynpcs.integration.Kitchen;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * NPCs who cook, with a stand-in for Farmer's Delight whose pots are cauldrons. The real pots are in
 * {@link FarmersDelightGameTests}.
 */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CookGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final BlockPos POT = new BlockPos(7, 1, 7);
    private static final BlockPos BARREL = new BlockPos(7, 1, 2);
    private static final ResourceLocation SOUP = ResourceLocation.parse("test:soup");

    private CookGameTests() {}

    /** Soup of a carrot and a potato, in a bowl. */
    private static final class StandIn implements Integration, Kitchen {
        private record Cooking(List<ItemStack> ingredients, long since) {}

        /** The real mod, if it is there. */
        private Integration before;
        private final Map<BlockPos, Cooking> pots = new HashMap<>();
        private final Map<BlockPos, ItemStack> meals = new HashMap<>();

        @Override
        public int measure(ServerPlayer player, OutsideKind kind, String target) { return 0; }

        @Override
        public List<EditorCatalog.Entry> choices(OutsideKind kind) { return List.of(); }

        @Override
        public Component name(OutsideKind kind, String target) { return Component.literal(target); }

        @Override
        public Optional<Kitchen> kitchen() { return Optional.of(this); }

        @Override
        public List<Dish> dishes(ServerLevel level) {
            return List.of(new Dish(SOUP, new ItemStack(Items.BEETROOT_SOUP),
                    List.of(Ingredient.of(Items.CARROT, Items.POTATO), Ingredient.of(Items.CARROT)),
                    new ItemStack(Items.BOWL), 60));
        }

        @Override
        public boolean isPot(BlockState state) { return state.is(Blocks.CAULDRON); }

        @Override
        public Pot look(ServerLevel level, BlockPos pos) {
            Cooking cooking = pots.get(pos);
            if (cooking != null && level.getGameTime() - cooking.since() >= 60) {
                pots.remove(pos);
                meals.put(pos, new ItemStack(Items.BEETROOT_SOUP));
            }
            ItemStack meal = meals.getOrDefault(pos, ItemStack.EMPTY);
            return new Pot(true, pots.containsKey(pos), meal.copy(), !pots.containsKey(pos) && meal.isEmpty());
        }

        @Override
        public boolean fill(ServerLevel level, BlockPos pos, List<ItemStack> ingredients) {
            if (!look(level, pos).empty()) return false;
            pots.put(pos.immutable(), new Cooking(ingredients, level.getGameTime()));
            return true;
        }

        @Override
        public ItemStack serve(ServerLevel level, BlockPos pos, int portions) {
            return portions < 1 || !meals.containsKey(pos) ? ItemStack.EMPTY : meals.remove(pos);
        }

        @Override
        public ItemStack leftover(ItemStack ingredient) { return ItemStack.EMPTY; }
    }

    private static void kitchen(GameTestHelper helper) {
        StandIn standIn = new StandIn();
        standIn.before = StoryNpcsAccess.mod(helper.getLevel()).getIntegrations().replace(OutsideMod.FARMERS_DELIGHT, standIn);
        WorkGameTests.ground(helper);
        WorkGameTests.set(helper, POT, Blocks.CAULDRON);
        WorkGameTests.set(helper, BARREL, Blocks.BARREL);
    }

    private static void close(ServerLevel level) {
        var mods = StoryNpcsAccess.mod(level).getIntegrations();
        if (mods.replace(OutsideMod.FARMERS_DELIGHT, null) instanceof StandIn standIn && standIn.before != null) {
            mods.replace(OutsideMod.FARMERS_DELIGHT, standIn.before);
        }
        ServerSettings.FARMERS_DELIGHT_ENABLED.set(true);
    }

    @AfterBatch(batch = "cook_show") public static void afterShow(ServerLevel level) { close(level); }
    @AfterBatch(batch = "cook_chest") public static void afterChest(ServerLevel level) { close(level); }
    @AfterBatch(batch = "cook_shop") public static void afterShop(ServerLevel level) { close(level); }
    @AfterBatch(batch = "cook_restart") public static void afterRestart(ServerLevel level) { close(level); }

    @GameTest(template = TEMPLATE, timeoutTicks = 700, batch = "cook_show")
    public static void aCookWithItsOwnIngredientsCooksForShow(GameTestHelper helper) {
        kitchen(helper);
        ServerPlayer player = WorkGameTests.onlooker(helper);
        supplies(helper, 5, 5, 5);
        StoryNpcEntity npc = WorkGameTests.npc(helper, "cook_show", new BlockPos(2, 1, 3), def -> {
            def.getInventory().equip(NpcInventory.ItemSlot.RIGHT_HAND,
                    NpcItemStack.single(NamespacedId.of("minecraft", "iron_shovel")));
            def.setJob(job(job -> job.setCookPauseTicks(150)));
        });
        Set<Item> shown = new HashSet<>();
        helper.onEachTick(() -> {
            if (npc.swinging && distance(helper, npc, POT) < 2.2) shown.add(npc.getMainHandItem().getItem());
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(shown.containsAll(Set.of(Items.CARROT, Items.IRON_SHOVEL,
                        Items.BEETROOT_SOUP)), "it adds, stirs and serves at the pot, seen " + shown))
                .thenWaitUntil(() -> {
                    helper.assertTrue(npc.getMainHandItem().is(Items.IRON_SHOVEL), "it has its own tool again");
                    helper.assertFalse(npc.getPersistentData().contains("storynpcs:work_post"), "it is back");
                })
                .thenExecute(() -> {
                    helper.assertTrue(count(helper, Items.CARROT) == 5 && count(helper, Items.BOWL) == 5
                            && count(helper, Items.BEETROOT_SOUP) == 0, "the barrel is not touched");
                    nothingLiesAround(helper);
                    ServerSettings.FARMERS_DELIGHT_ENABLED.set(false);
                    shown.clear();
                })
                .thenIdle(260)
                .thenExecute(() -> {
                    helper.assertTrue(shown.isEmpty(), "switched off, it rests, but " + shown);
                    WorkGameTests.leave(player);
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1400, batch = "cook_chest")
    public static void aCookTakesFromTheBarrelAndBringsTheMealsBack(GameTestHelper helper) {
        kitchen(helper);
        ServerPlayer player = WorkGameTests.onlooker(helper);
        supplies(helper, 3, 1, 3); // one potato: the second soup is of two carrots
        StoryNpcEntity npc = WorkGameTests.npc(helper, "cook_chest", new BlockPos(2, 1, 3), def ->
                def.setJob(job(job -> job.setCookSupplies(JobConfig.CookSupplies.CHEST))));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(count(helper, Items.BEETROOT_SOUP) == 2,
                        "two soups, now " + inBarrel(helper)))
                .thenIdle(200)
                .thenExecute(() -> {
                    int left = count(helper, Items.CARROT) + count(helper, Items.POTATO);
                    helper.assertTrue(left == 0 && count(helper, Items.BOWL) == 1 && count(helper, Items.BEETROOT_SOUP) == 2,
                            "four ingredients and two bowls are used, now " + inBarrel(helper));
                    nothingLiesAround(helper);
                    helper.assertTrue(npc.getMainHandItem().isEmpty(), "its hands are free again");
                    helper.assertFalse(npc.getPersistentData().contains("storynpcs:cooking"), "no meal is waiting");
                    WorkGameTests.leave(player);
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1400, batch = "cook_shop")
    public static void aMealFillsUpTheShopFirst(GameTestHelper helper) {
        kitchen(helper);
        supplies(helper, 4, 0, 4);
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        TradeListing soup = new TradeListing("minecraft:beetroot_soup", 1, "minecraft:emerald", 1);
        soup.setListingId("soup");
        soup.setMaxUses(4);
        // It stands beside the pot and never walks, which works without anybody near.
        StoryNpcEntity npc = WorkGameTests.npc(helper, "cook_shop", POT.offset(-1, 0, 0), def -> {
            TraderRole shop = new TraderRole();
            shop.addListing(soup);
            def.setTrader(shop);
            def.setJob(job(job -> {
                job.setCookSupplies(JobConfig.CookSupplies.CHEST);
                job.setCookForShop(true);
                job.setWalkToWork(false);
            }));
        });
        Vec3 start = npc.position();
        String id = npc.getDefinitionId();
        var stock = mod.getTradeStateRepository();
        try {
            stock.giveBack(id, "soup", 100); // the test world is kept between runs
            helper.assertTrue(stock.reserveUse(id, "soup", 0, 4), "one soup is sold");
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        helper.succeedWhen(() -> {
            helper.assertTrue(npc.position().distanceTo(start) < 0.5, "it stays where it is");
            helper.assertTrue(count(helper, Items.CARROT) == 0 && count(helper, Items.BEETROOT_SOUP) == 1,
                    "the second soup goes to the barrel, now " + inBarrel(helper));
            try {
                helper.assertTrue(stock.getUses(id, "soup") == 0, "the first is for sale again");
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            npc.discard();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1000, batch = "cook_restart")
    public static void aCookComesBackToItsPotAfterARestart(GameTestHelper helper) {
        kitchen(helper);
        ServerPlayer player = WorkGameTests.onlooker(helper);
        supplies(helper, 2, 0, 0);
        var barrel = barrel(helper);
        barrel.setItem(5, new ItemStack(Items.BOWL));
        StoryNpcEntity npc = WorkGameTests.npc(helper, "cook_restart", new BlockPos(2, 1, 3), def ->
                def.setJob(job(job -> job.setCookSupplies(JobConfig.CookSupplies.CHEST))));
        StoryNpcEntity[] again = new StoryNpcEntity[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(npc.getPersistentData().contains("storynpcs:cooking"), "it cooks"))
                .thenExecute(() -> {
                    CompoundTag saved = npc.saveWithoutId(new CompoundTag());
                    npc.discard();
                    barrel.setItem(5, ItemStack.EMPTY); // somebody takes the bowl
                    again[0] = StoryNpcRegistry.STORY_NPC.get().create(helper.getLevel());
                    again[0].load(saved);
                    helper.getLevel().addFreshEntity(again[0]);
                })
                .thenIdle(200)
                .thenExecute(() -> {
                    helper.assertTrue(count(helper, Items.BEETROOT_SOUP) == 0, "without a bowl the soup waits in the pot");
                    barrel.setItem(5, new ItemStack(Items.BOWL));
                })
                .thenWaitUntil(() -> helper.assertTrue(count(helper, Items.BEETROOT_SOUP) == 1
                        && count(helper, Items.BOWL) == 0, "the soup is served, now " + inBarrel(helper)))
                .thenExecute(() -> {
                    again[0].discard();
                    WorkGameTests.leave(player);
                })
                .thenSucceed();
    }

    private static JobConfig job(Consumer<JobConfig> setup) {
        JobConfig job = new JobConfig(JobType.COOK);
        job.setTickPeriod(10);
        job.setCookPauseTicks(20);
        setup.accept(job);
        return job;
    }

    private static double distance(GameTestHelper helper, StoryNpcEntity npc, BlockPos pos) {
        Vec3 middle = Vec3.atBottomCenterOf(WorkGameTests.at(helper, pos));
        return Math.hypot(npc.getX() - middle.x, npc.getZ() - middle.z);
    }

    private static BarrelBlockEntity barrel(GameTestHelper helper) {
        return (BarrelBlockEntity) helper.getLevel().getBlockEntity(WorkGameTests.at(helper, BARREL));
    }

    private static void supplies(GameTestHelper helper, int carrots, int potatoes, int bowls) {
        BarrelBlockEntity barrel = barrel(helper);
        barrel.clearContent();
        barrel.setItem(0, new ItemStack(Items.CARROT, carrots));
        barrel.setItem(1, new ItemStack(Items.POTATO, potatoes));
        barrel.setItem(2, new ItemStack(Items.BOWL, bowls));
    }

    private static int count(GameTestHelper helper, Item item) { return barrel(helper).countItem(item); }

    private static String inBarrel(GameTestHelper helper) {
        BarrelBlockEntity barrel = barrel(helper);
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < barrel.getContainerSize(); i++) {
            if (!barrel.getItem(i).isEmpty()) all.append(barrel.getItem(i)).append(' ');
        }
        return all.toString();
    }

    private static void nothingLiesAround(GameTestHelper helper) {
        var items = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(WorkGameTests.at(helper, POT)).inflate(8));
        helper.assertTrue(items.isEmpty(), "nothing lies around: " + items);
    }
}
