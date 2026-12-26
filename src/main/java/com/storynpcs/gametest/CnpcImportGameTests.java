package com.storynpcs.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.block.DoorBlockEntity;
import com.storynpcs.block.ScriptedBlock;
import com.storynpcs.block.ScriptedBlockEntity;
import com.storynpcs.block.StoryBlocks;
import com.storynpcs.compat.ItemData;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.migration.cnpc.CnpcItemReader;
import com.storynpcs.migration.cnpc.CnpcTranslator;
import com.storynpcs.runtime.ImportedBlocks;
import com.storynpcs.runtime.ImportedNpcs;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import com.storynpcs.domain.common.ValidationResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The part of the CustomNPCs import that needs the items of a running game. */
@GameTestHolder("storynpcs")
@PrefixGameTestTemplate(false)
public final class CnpcImportGameTests {

    private static final String SWORD = "{Slot:0b,id:\"minecraft:diamond_sword\",count:1,components:{"
            + "\"minecraft:custom_name\":'\"Mill blade\"',\"minecraft:enchantments\":{levels:{\"minecraft:sharpness\":3}}}}";
    private static final String SWORD_OF_1_20_1 = "{Slot:0b,id:\"minecraft:diamond_sword\",Count:1b,tag:{"
            + "display:{Name:'{\"text\":\"Mill blade\"}'},Enchantments:[{id:\"minecraft:sharpness\",lvl:3s}]}}";

    private CnpcImportGameTests() {}

    @GameTest(template = "gametest/empty_3x3x3", batch = "cnpcimport")
    public static void importedShopSellsTheEnchantedSword(GameTestHelper helper) {
        for (String sword : List.of(SWORD, SWORD_OF_1_20_1)) {
            String clone = "{Name:\"Smith\",Role:1,TraderSold:{NpcMiscInv:[" + sword + "]},"
                    + "TraderCurrency:{NpcMiscInv:[{Slot:0b,id:\"minecraft:emerald\",count:12},"
                    + "{Slot:18b,id:\"minecraft:iron_sword\",count:1}]}}";
            var result = CnpcTranslator.translate(Map.of("clones", Map.of("clones/1/Smith.json", clone)),
                    CnpcItemReader.ofServer(helper.getLevel().getServer()), (family, id) -> false, Set.of());
            var smith = result.definitions().stream().filter(made -> made.family().equals("npc")).findFirst().orElseThrow();
            var npc = new YamlDefinitionLoader(new DefinitionRegistry())
                    .loadNpc(smith.yaml(), smith.name(), new ValidationResult());
            TradeListing offer = npc.getTrader().getListings().get(0);
            helper.assertTrue(offer.getPriceCount() == 12, "price of the sword");
            ItemStack used = new ItemStack(Items.IRON_SWORD);
            used.setDamageValue(5);
            helper.assertTrue(ItemData.matches(used, Items.IRON_SWORD, offer.getSecondaryPriceItemData()),
                    "a plain sword as the price accepts a used one, wanted " + offer.getSecondaryPriceItemData());
            ItemStack sold = ItemData.stack(Items.DIAMOND_SWORD, 1, offer.getOfferItemData());
            helper.assertTrue(sold.getHoverName().getString().equals("Mill blade"), "name of the sword: " + sold.getTag());
            helper.assertTrue(EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SHARPNESS, sold) == 3,
                    "sharpness of the sword: " + sold.getTag());
            helper.assertTrue(ItemData.matches(sold, Items.DIAMOND_SWORD, offer.getOfferItemData())
                    && !ItemData.matches(new ItemStack(Items.DIAMOND_SWORD), Items.DIAMOND_SWORD, offer.getOfferItemData()),
                    "only the enchanted sword counts as the enchanted sword");
        }
        helper.succeed();
    }

    @GameTest(template = "gametest/empty_3x3x3", batch = "cnpcimport")
    public static void importedPriceTakesTheTokenOfADatapack(GameTestHelper helper) {
        ItemStack held = ItemData.read(nbt("{id:\"minecraft:paper\",Count:1b,tag:{token:500,kind:1b}}"));
        // The same token in files of CustomNPCs for 1.20.1 and for 1.21.1.
        for (String file : List.of("{id:\"minecraft:paper\",Count:1b,tag:{token:500,kind:1b}}",
                "{id:\"minecraft:paper\",count:1,components:{\"minecraft:custom_data\":{token:500,kind:1b}}}")) {
            String data = CnpcItemReader.ofServer(helper.getLevel().getServer()).read(nbt(file)).orElseThrow().data();
            helper.assertTrue(ItemData.matches(held, Items.PAPER, data), "the same token, asked as " + data);
            helper.assertFalse(ItemData.matches(ItemData.read(nbt(
                    "{id:\"minecraft:paper\",Count:1b,tag:{token:501,kind:1b}}")), Items.PAPER, data), "another token");
            helper.assertFalse(ItemData.matches(new ItemStack(Items.PAPER), Items.PAPER, data), "plain paper");
        }
        helper.succeed();
    }

    @GameTest(template = "gametest/empty_3x3x3", batch = "cnpcimport", timeoutTicks = 200)
    public static void importedNpcTakesItsPlaceOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        var mod = StoryNpcsAccess.mod(level);
        NamespacedId id = NamespacedId.of("gametest:standing_guard");
        mod.getRegistry().registerNpc(new NpcDefinition(id, "Standing guard"));
        var post = helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5));
        UUID old = UUID.randomUUID();
        ImportedNpcs places = ImportedNpcs.of(level.getServer());
        String here = level.dimension().location().toString();
        var guard = new ImportedNpcs.Waiting(old, id, post.x, post.y, post.z, 90,
                new net.minecraft.nbt.CompoundTag());
        helper.assertTrue(places.add(here, guard), "the first import");
        helper.assertFalse(places.add(here, guard), "a second import of the same NPC");
        helper.succeedWhen(() -> {
            var npcs = level.getEntitiesOfClass(StoryNpcEntity.class, new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(5));
            Checks.assertValueEqual(helper, npcs.size(), 1, "NPCs at the post");
            Checks.assertValueEqual(helper, npcs.get(0).getDefinitionId(), id.toString(), "who stands there");
            helper.assertTrue(places.knows(old), "it is remembered");
            npcs.get(0).discard();
            mod.getRegistry().removeNpc(id);
        });
    }

    @GameTest(template = "gametest/empty_3x3x3", batch = "cnpcimport", timeoutTicks = 200)
    public static void importedBlocksTakeTheirPlacesOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        String here = level.dimension().location().toString();
        ImportedBlocks places = ImportedBlocks.of(level.getServer());
        BlockPos shining = new BlockPos(0, 1, 0);
        BlockPos door = new BlockPos(1, 1, 1);
        BlockPos taken = new BlockPos(2, 1, 2);
        CompoundTag memory = new CompoundTag();
        memory.putDouble("opened", 3);
        helper.setBlock(taken, Blocks.GOLD_BLOCK);
        var blocks = List.of(
                new ImportedBlocks.Waiting(helper.absolutePos(shining), "storynpcs:scripted_block",
                        "{\"look\":\"minecraft:oak_planks\",\"light\":7,\"solid\":false}", memory),
                new ImportedBlocks.Waiting(helper.absolutePos(door),
                        "storynpcs:scripted_door[half=lower,facing=west,hinge=right,open=true]",
                        "{\"look\":\"minecraft:spruce_door\"}", new CompoundTag()),
                new ImportedBlocks.Waiting(helper.absolutePos(taken), "storynpcs:mailbox[facing=east]", "",
                        new CompoundTag()));
        for (var block : blocks) {
            helper.assertTrue(places.add(here, block), "the first import of " + block.block());
            helper.assertFalse(places.add(here, block), "a second import of " + block.block());
        }
        helper.succeedWhen(() -> {
            helper.assertBlockPresent(StoryBlocks.SCRIPTED_BLOCK.get(), shining);
            helper.assertBlockProperty(shining, ScriptedBlock.LIGHT, 7);
            helper.assertBlockProperty(shining, ScriptedBlock.SOLID, false);
            var block = (ScriptedBlockEntity) helper.getBlockEntity(shining);
            helper.assertTrue(block.look().is(Blocks.OAK_PLANKS), "it looks like planks");
            Checks.assertValueEqual(helper, block.data().getDouble("opened"), 3.0, "what its scripts remember");
            for (int y = 0; y < 2; y++) {
                helper.assertBlockPresent(StoryBlocks.SCRIPTED_DOOR.get(), door.above(y));
                helper.assertBlockProperty(door.above(y), DoorBlock.OPEN, true);
            }
            var opened = (DoorBlockEntity) helper.getBlockEntity(door);
            helper.assertTrue(opened.look().is(Blocks.SPRUCE_DOOR), "the look of the door");
            helper.assertBlockPresent(Blocks.GOLD_BLOCK, taken);
        });
    }

    @GameTest(template = "gametest/empty_3x3x3", batch = "cnpcimport")
    public static void importedRecipeWorksOnTheCraftingTable(GameTestHelper helper) {
        var level = helper.getLevel();
        var mod = StoryNpcsAccess.mod(level);
        String recipe = "{Data:[{Name:\"Forged blade\",Width:3,Height:3,Global:1b,Item:" + SWORD_OF_1_20_1.replace("Slot:0b,", "")
                + ",Materials:[{Slot:0b},{Slot:1b,id:\"minecraft:iron_ingot\",Count:1b},{Slot:2b},{Slot:3b},"
                + "{Slot:4b,id:\"minecraft:bone\",Count:1b}]}]}";
        var made = CnpcTranslator.translate(Map.of("recipes", Map.of("recipes.dat", recipe)),
                CnpcItemReader.ofServer(level.getServer()), (family, id) -> false, Set.of()).definitions().get(0);
        var blade = new YamlDefinitionLoader(new DefinitionRegistry())
                .loadRecipe(made.yaml(), made.name(), new ValidationResult());
        mod.getRegistry().registerRecipe(blade);
        try {
            ItemStack iron = new ItemStack(Items.IRON_INGOT);
            ItemStack bone = new ItemStack(Items.BONE);
            var table = column(iron, bone);
            ItemStack sword = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, table, level)
                    .map(found -> found.assemble(table, level.registryAccess())).orElse(ItemStack.EMPTY);
            helper.assertTrue(sword.is(Items.DIAMOND_SWORD), "an iron ingot over a bone makes the sword");
            Checks.assertValueEqual(helper, sword.getHoverName().getString(), "Mill blade", "name of the crafted sword");
            var wrong = column(bone, iron);
            helper.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, wrong, level).isEmpty(),
                    "upside down makes nothing");
        } finally {
            mod.getRegistry().removeRecipe(blade.getId());
        }
        helper.succeed();
    }

    private static CompoundTag nbt(String text) {
        try {
            return TagParser.parseTag(text);
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    /** A crafting table with one item over another. */
    private static CraftingContainer column(ItemStack top, ItemStack bottom) {
        var menu = new AbstractContainerMenu(null, -1) {
            @Override
            public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

            @Override
            public boolean stillValid(Player player) { return true; }
        };
        var grid = new TransientCraftingContainer(menu, 3, 3);
        grid.setItem(1, top);
        grid.setItem(4, bottom);
        return grid;
    }
}
