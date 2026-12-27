package com.storynpcs.item;

import com.storynpcs.StoryNpcs;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class StoryNpcsItems {

    private StoryNpcsItems() {}

    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(StoryNpcs.MOD_ID);

    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, StoryNpcs.MOD_ID);

    public static final DeferredItem<NpcWandItem> NPC_WAND =
            ITEMS.registerItem("npc_wand", NpcWandItem::new, properties -> properties.stacksTo(1).rarity(Rarity.EPIC));

    public static final DeferredItem<NpcClonerItem> NPC_CLONER =
            ITEMS.registerItem("npc_cloner", NpcClonerItem::new, properties -> properties.stacksTo(1).rarity(Rarity.RARE));

    public static final DeferredItem<NpcPathItem> NPC_PATH =
            ITEMS.registerItem("npc_path", NpcPathItem::new, properties -> properties.stacksTo(1).rarity(Rarity.UNCOMMON));

    public static final DeferredItem<NpcMounterItem> NPC_MOUNTER =
            ITEMS.registerItem("npc_mounter", NpcMounterItem::new, properties -> properties.stacksTo(1).rarity(Rarity.UNCOMMON));

    public static final DeferredItem<NpcDialogueWandItem> NPC_DIALOGUE_WAND =
            ITEMS.registerItem("npc_dialogue_wand", NpcDialogueWandItem::new, properties -> properties.stacksTo(1).rarity(Rarity.RARE));

    public static final DeferredItem<NbtBookItem> NBT_BOOK =
            ITEMS.registerItem("nbt_book", NbtBookItem::new, properties -> properties.stacksTo(1).rarity(Rarity.RARE));

    public static final DeferredItem<NpcTeleporterItem> NPC_TELEPORTER =
            ITEMS.registerItem("npc_teleporter", NpcTeleporterItem::new, properties -> properties.stacksTo(1).rarity(Rarity.UNCOMMON));

    public static final DeferredItem<NpcRemoverItem> NPC_REMOVER =
            ITEMS.registerItem("npc_remover", NpcRemoverItem::new, properties -> properties.stacksTo(1).rarity(Rarity.UNCOMMON));

    public static final DeferredItem<NpcSoulStoneItem> NPC_SOULSTONE =
            ITEMS.registerItem("npc_soulstone", NpcSoulStoneItem::new, properties -> properties.stacksTo(1).rarity(Rarity.UNCOMMON));

    public static final DeferredItem<RegionWandItem> REGION_WAND =
            ITEMS.registerItem("region_wand", RegionWandItem::new, properties -> properties.stacksTo(1).rarity(Rarity.UNCOMMON));

    public static final DeferredItem<CoinItem> COIN =
            ITEMS.registerItem("coin", properties -> new CoinItem(properties, false));

    public static final DeferredItem<CoinItem> COIN_POUCH =
            ITEMS.registerItem("coin_pouch", properties -> new CoinItem(properties, true), properties -> properties.stacksTo(1));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> STORYNPCS_TAB =
            CREATIVE_MODE_TABS.register("storynpcs_tab", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.storynpcs"))
                    .icon(() -> new ItemStack(NPC_WAND.get()))
                    .displayItems((params, output) -> {
                        output.accept(NPC_WAND.get());
                        output.accept(NPC_CLONER.get());
                        output.accept(NPC_PATH.get());
                        output.accept(NPC_MOUNTER.get());
                        output.accept(NPC_DIALOGUE_WAND.get());
                        output.accept(NBT_BOOK.get());
                        output.accept(NPC_TELEPORTER.get());
                        output.accept(NPC_REMOVER.get());
                        output.accept(NPC_SOULSTONE.get());
                        output.accept(REGION_WAND.get());
                        output.accept(COIN.get());
                        output.accept(Coins.pouch(100));
                        com.storynpcs.block.StoryBlocks.items().forEach(output::accept);
                    })
                    .build());

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);
    }
}
