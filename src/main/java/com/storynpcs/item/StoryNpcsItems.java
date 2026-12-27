package com.storynpcs.item;

import com.storynpcs.StoryNpcs;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

public final class StoryNpcsItems {

    private StoryNpcsItems() {}

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, StoryNpcs.MOD_ID);

    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, StoryNpcs.MOD_ID);

    public static final RegistryObject<NpcWandItem> NPC_WAND =
            ITEMS.register("npc_wand", () -> new NpcWandItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    public static final RegistryObject<NpcClonerItem> NPC_CLONER =
            ITEMS.register("npc_cloner", () -> new NpcClonerItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    public static final RegistryObject<NpcPathItem> NPC_PATH =
            ITEMS.register("npc_path", () -> new NpcPathItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    public static final RegistryObject<NpcMounterItem> NPC_MOUNTER =
            ITEMS.register("npc_mounter", () -> new NpcMounterItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    public static final RegistryObject<NpcDialogueWandItem> NPC_DIALOGUE_WAND =
            ITEMS.register("npc_dialogue_wand", () -> new NpcDialogueWandItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    public static final RegistryObject<NbtBookItem> NBT_BOOK =
            ITEMS.register("nbt_book", () -> new NbtBookItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    public static final RegistryObject<NpcTeleporterItem> NPC_TELEPORTER =
            ITEMS.register("npc_teleporter", () -> new NpcTeleporterItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    public static final RegistryObject<NpcRemoverItem> NPC_REMOVER =
            ITEMS.register("npc_remover", () -> new NpcRemoverItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    public static final RegistryObject<NpcSoulStoneItem> NPC_SOULSTONE =
            ITEMS.register("npc_soulstone", () -> new NpcSoulStoneItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    public static final RegistryObject<RegionWandItem> REGION_WAND =
            ITEMS.register("region_wand", () -> new RegionWandItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    public static final RegistryObject<CoinItem> COIN =
            ITEMS.register("coin", () -> new CoinItem(new Item.Properties(), false));

    public static final RegistryObject<CoinItem> COIN_POUCH =
            ITEMS.register("coin_pouch", () -> new CoinItem(new Item.Properties().stacksTo(1), true));

    public static final RegistryObject<CreativeModeTab> STORYNPCS_TAB =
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
