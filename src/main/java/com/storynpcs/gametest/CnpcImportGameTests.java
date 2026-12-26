package com.storynpcs.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.block.DoorBlockEntity;
import com.storynpcs.block.ScriptedBlock;
import com.storynpcs.block.ScriptedBlockEntity;
import com.storynpcs.block.StoryBlocks;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.migration.cnpc.CnpcItemReader;
import com.storynpcs.migration.cnpc.CnpcTranslator;
import com.storynpcs.runtime.ImportedBlocks;
import com.storynpcs.runtime.ImportedNpcs;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import com.storynpcs.domain.common.ValidationResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The part of the CustomNPCs import that needs the items of a running game. */
public final class CnpcImportGameTests {

    private static final String SWORD = "{Slot:0b,id:\"minecraft:diamond_sword\",count:1,components:{"
            + "\"minecraft:custom_name\":'\"Mill blade\"',\"minecraft:enchantments\":{levels:{\"minecraft:sharpness\":3}}}}";
    private static final String SWORD_OF_1_20_1 = "{Slot:0b,id:\"minecraft:diamond_sword\",Count:1b,tag:{"
            + "display:{Name:'{\"text\":\"Mill blade\"}'},Enchantments:[{id:\"minecraft:sharpness\",lvl:3s}]}}";

    private CnpcImportGameTests() {}

    @GameTest(template = "gametest/empty_3x3x3", batch = "cnpcimport")
    public static void importedShopSellsTheEnchantedSword(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        for (String sword : List.of(SWORD, SWORD_OF_1_20_1)) {
            String clone = "{Name:\"Smith\",Role:1,TraderSold:{NpcMiscInv:[" + sword + "]},"
                    + "TraderCurrency:{NpcMiscInv:[{Slot:0b,id:\"minecraft:emerald\",count:12}]}}";
            var result = CnpcTranslator.translate(Map.of("clones", Map.of("clones/1/Smith.json", clone)),
                    CnpcItemReader.of(registries), (family, id) -> false, Set.of());
            var smith = result.definitions().stream().filter(made -> made.family().equals("npc")).findFirst().orElseThrow();
            var npc = new YamlDefinitionLoader(new DefinitionRegistry())
                    .loadNpc(smith.yaml(), smith.name(), new ValidationResult());
            TradeListing offer = npc.getTrader().getListings().getFirst();
            helper.assertValueEqual(offer.getPriceCount(), 12, "price of the sword");
            ItemStack sold = SavedItemData.stack(registries, Items.DIAMOND_SWORD, 1, offer.getOfferItemData());
            helper.assertValueEqual(sold.getOrDefault(DataComponents.CUSTOM_NAME,
                    net.minecraft.network.chat.Component.empty()).getString(), "Mill blade", "name of the sword");
            helper.assertValueEqual(EnchantmentHelper.getItemEnchantmentLevel(
                    registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), sold),
                    3, "sharpness of the sword");
        }
        helper.succeed();
    }

    @GameTest(template = "gametest/empty_3x3x3", batch = "cnpcimport")
    public static void importedCommandsThatNoLongerWorkAreNamed(GameTestHelper helper) {
        String dialog = "{DialogTitle:\"Hi\",DialogText:\"Hi\",DialogCommand:\"%s\"}";
        // Minecraft 1.21.11 renamed the game rules, and 1.20.5 changed how a command names item data.
        var works = Map.of("/give @dp minecraft:bread 3", true, "/effect give @dp minecraft:glowing 5", true,
                "/gamerule doDaylightCycle false", false, "/give @dp minecraft:chain 1", false,
                "/give @dp minecraft:iron_axe{Damage:3} 1", false);
        works.forEach((command, understood) -> {
            var result = CnpcTranslator.translate(Map.of("dialogs", Map.of("dialogs/Town/1.json",
                            dialog.formatted(command))), CnpcItemReader.of(helper.getLevel().getServer()),
                    (family, id) -> false, Set.of());
            var made = result.definitions().getFirst();
            helper.assertTrue(made.yaml().contains(command.substring(1).replace("@dp", "%player%")),
                    "the command is copied: " + command);
            helper.assertValueEqual(made.notes().stream().noneMatch(note -> note.note().contains(command)),
                    understood, "works without a note: " + command);
        });
        helper.succeed();
    }

    @GameTest(template = "gametest/empty_3x3x3", batch = "cnpcimport")
    public static void importedItemsHaveTheirPresentNames(GameTestHelper helper) {
        var reader = CnpcItemReader.of(helper.getLevel().registryAccess());
        Map.of("{id:\"minecraft:chain\",count:70}", "minecraft:iron_chain 70",
                "{id:\"minecraft:scute\",Count:2b}", "minecraft:turtle_scute 2",
                "{id:\"minecraft:grass\",Count:1b}", "minecraft:short_grass 1").forEach((old, now) -> {
            var item = reader.read(nbt(old)).orElseThrow();
            helper.assertValueEqual(item.id() + " " + item.count(), now, "item from " + old);
            helper.assertTrue(item.known(), "known: " + now);
        });
        helper.succeed();
    }

    @GameTest(template = "gametest/empty_3x3x3", batch = "cnpcimport")
    public static void importedPriceTakesTheTokenOfADatapack(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        String token = "{id:\"minecraft:paper\",count:1,components:{\"minecraft:custom_data\":{token:500,kind:1b}}}";
        String data = CnpcItemReader.of(registries).read(nbt(token)).orElseThrow().data();
        ItemStack held = SavedItemData.readStack(registries, nbt(token)).orElseThrow();
        ItemStack other = SavedItemData.readStack(registries, nbt(token.replace("500", "501"))).orElseThrow();
        // What 1.3.0 and 1.3.1 wrote, and what a person writes by hand.
        String plain = "{\"minecraft:custom_data\":{\"token\":500,\"kind\":1}}";
        helper.assertTrue(SavedItemData.matches(registries, SavedItemData.stack(registries, Items.PAPER, 1, plain),
                Items.PAPER, data), "a token that a shop of 1.3.1 handed out");
        for (String asked : List.of(data, plain)) {
            helper.assertTrue(SavedItemData.matches(registries, held, Items.PAPER, asked), "the same token, asked as " + asked);
            helper.assertFalse(SavedItemData.matches(registries, other, Items.PAPER, asked), "another token");
            helper.assertFalse(SavedItemData.matches(registries, new ItemStack(Items.PAPER), Items.PAPER, asked), "plain paper");
        }
        helper.assertTrue(ItemStack.isSameItemSameComponents(held, SavedItemData.stack(registries, Items.PAPER, 1, data)),
                "a shop hands out the same token that the datapack made, from " + data);
        // NPC files of StoryNPCs 1.3.2 for Minecraft 1.21.1, after the world moved here.
        ItemStack named = SavedItemData.stack(registries, Items.PAPER, 1,
                "{\"minecraft:custom_name\":\"\\\"Coin\\\"\",\"minecraft:custom_data\":\"{kind:1b,token:500}\"}");
        helper.assertValueEqual(named.getHoverName().getString(), "Coin", "name of a coin from 1.21.1");
        helper.assertValueEqual(named.get(DataComponents.CUSTOM_DATA), held.get(DataComponents.CUSTOM_DATA),
                "data of a coin from 1.21.1");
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
        String here = level.dimension().identifier().toString();
        var guard = new ImportedNpcs.Waiting(old, id, post.x, post.y, post.z, 90,
                new net.minecraft.nbt.CompoundTag());
        helper.assertTrue(places.add(here, guard), "the first import");
        helper.assertFalse(places.add(here, guard), "a second import of the same NPC");
        helper.succeedWhen(() -> {
            var npcs = helper.getEntities(StoryNpcRegistry.STORY_NPC.get());
            helper.assertValueEqual(npcs.size(), 1, "NPCs at the post");
            helper.assertValueEqual(npcs.getFirst().getDefinitionId(), id.toString(), "who stands there");
            helper.assertTrue(places.knows(old), "it is remembered");
            npcs.getFirst().discard();
            mod.getRegistry().removeNpc(id);
        });
    }

    @GameTest(template = "gametest/empty_3x3x3", batch = "cnpcimport", timeoutTicks = 200)
    public static void importedBlocksTakeTheirPlacesOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        String here = level.dimension().identifier().toString();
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
            ScriptedBlockEntity block = helper.getBlockEntity(shining, ScriptedBlockEntity.class);
            helper.assertTrue(block.look().is(Blocks.OAK_PLANKS), "it looks like planks");
            helper.assertValueEqual(block.data().getDoubleOr("opened", 0.0), 3.0, "what its scripts remember");
            for (int y = 0; y < 2; y++) {
                helper.assertBlockPresent(StoryBlocks.SCRIPTED_DOOR.get(), door.above(y));
                helper.assertBlockProperty(door.above(y), DoorBlock.OPEN, true);
            }
            DoorBlockEntity opened = helper.getBlockEntity(door, DoorBlockEntity.class);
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
                CnpcItemReader.of(level.registryAccess()), (family, id) -> false, Set.of()).definitions().getFirst();
        var blade = new YamlDefinitionLoader(new DefinitionRegistry())
                .loadRecipe(made.yaml(), made.name(), new ValidationResult());
        mod.getRegistry().registerRecipe(blade);
        try {
            ItemStack iron = new ItemStack(Items.IRON_INGOT);
            ItemStack bone = new ItemStack(Items.BONE);
            var table = CraftingInput.of(1, 2, List.of(iron, bone));
            ItemStack sword = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, table, level)
                    .map(found -> found.value().assemble(table)).orElse(ItemStack.EMPTY);
            helper.assertTrue(sword.is(Items.DIAMOND_SWORD), "an iron ingot over a bone makes the sword");
            helper.assertValueEqual(sword.getHoverName().getString(), "Mill blade", "name of the crafted sword");
            var wrong = CraftingInput.of(1, 2, List.of(bone, iron));
            helper.assertTrue(level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, wrong, level).isEmpty(),
                    "upside down makes nothing");
        } finally {
            mod.getRegistry().removeRecipe(blade.getId());
        }
        helper.succeed();
    }

    private static CompoundTag nbt(String text) {
        try {
            return TagParser.parseCompoundFully(text);
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException(text, e);
        }
    }
}
