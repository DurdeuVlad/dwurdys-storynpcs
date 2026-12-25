package com.storynpcs.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.migration.cnpc.CnpcItemReader;
import com.storynpcs.migration.cnpc.CnpcTranslator;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import com.storynpcs.domain.common.ValidationResult;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

import java.util.List;
import java.util.Map;
import java.util.Set;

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

    private static CompoundTag nbt(String text) {
        try {
            return TagParser.parseCompoundFully(text);
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException(text, e);
        }
    }
}
