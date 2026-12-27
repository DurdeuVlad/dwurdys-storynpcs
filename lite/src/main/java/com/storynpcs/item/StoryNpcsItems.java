package com.storynpcs.item;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.lite.Money;
import com.storynpcs.lite.Tool;
import com.storynpcs.lite.board.BoardItem;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;

/** Replaces the mod's class of this name: its tools are vanilla items with a mark, see {@link Tool} and {@link Money}. */
public final class StoryNpcsItems {
    private StoryNpcsItems() {}

    public static final Tool NPC_WAND = new Tool("npc_wand", NpcWandItem::new);
    public static final Tool NPC_CLONER = new Tool("npc_cloner", NpcClonerItem::new);
    public static final Tool NPC_PATH = new Tool("npc_path", NpcPathItem::new);
    public static final Tool NPC_MOUNTER = new Tool("npc_mounter", NpcMounterItem::new);
    public static final Tool NPC_DIALOGUE_WAND = new Tool("npc_dialogue_wand", NpcDialogueWandItem::new);
    public static final Tool NBT_BOOK = new Tool("nbt_book", NbtBookItem::new);
    public static final Tool NPC_TELEPORTER = new Tool("npc_teleporter", NpcTeleporterItem::new);
    public static final Tool NPC_REMOVER = new Tool("npc_remover", NpcRemoverItem::new);
    public static final Tool NPC_SOULSTONE = new Tool("npc_soulstone", NpcSoulStoneItem::new);
    public static final Tool REGION_WAND = new Tool("region_wand", RegionWandItem::new);

    /** Blocks in the mod. */
    public static final Tool QUEST_BOARD = new Tool("quest_board", BoardItem.of(BlockKind.QUEST_BOARD));
    public static final Tool RANKING_BOARD = new Tool("ranking_board", BoardItem.of(BlockKind.RANKING_BOARD));

    public static final Money COIN = new Money("coin", Items.GOLD_NUGGET, 64, properties -> new CoinItem(properties, false));
    public static final Money COIN_POUCH = new Money("coin_pouch", Items.BUNDLE, 1, properties -> new CoinItem(properties, true));

    public static void register(IEventBus modEventBus) {}
}
