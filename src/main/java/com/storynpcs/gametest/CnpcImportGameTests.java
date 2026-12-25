package com.storynpcs.gametest;

import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.migration.cnpc.CnpcItemReader;
import com.storynpcs.migration.cnpc.CnpcTranslator;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import com.storynpcs.domain.common.ValidationResult;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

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
}
