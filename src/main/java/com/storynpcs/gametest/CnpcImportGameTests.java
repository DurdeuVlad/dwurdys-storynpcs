package com.storynpcs.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.compat.ItemData;
import com.storynpcs.migration.cnpc.CnpcItemReader;
import com.storynpcs.migration.cnpc.CnpcTranslator;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import com.storynpcs.domain.common.ValidationResult;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;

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
                    CnpcItemReader.ofServer(), (family, id) -> false, Set.of());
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
            String data = CnpcItemReader.ofServer().read(nbt(file)).orElseThrow().data();
            helper.assertTrue(ItemData.matches(held, Items.PAPER, data), "the same token, asked as " + data);
            helper.assertFalse(ItemData.matches(ItemData.read(nbt(
                    "{id:\"minecraft:paper\",Count:1b,tag:{token:501,kind:1b}}")), Items.PAPER, data), "another token");
            helper.assertFalse(ItemData.matches(new ItemStack(Items.PAPER), Items.PAPER, data), "plain paper");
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
}
