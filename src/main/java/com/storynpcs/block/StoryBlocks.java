package com.storynpcs.block;

import com.storynpcs.StoryNpcs;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.GameMasterBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/** Every block of the mod, with its item and its block entity. */
public final class StoryBlocks {

    private StoryBlocks() {}

    private static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(Registries.BLOCK, StoryNpcs.MOD_ID);
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, StoryNpcs.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, StoryNpcs.MOD_ID);
    /** In the order of the creative tab. */
    private static final List<DeferredHolder<Item, ? extends Item>> ALL_ITEMS = new ArrayList<>();

    public static final DeferredHolder<Block, MailboxBlock> MAILBOX =
            forEveryone("mailbox", () -> new MailboxBlock(wood()));
    public static final DeferredHolder<Block, CarpentryBenchBlock> CARPENTRY_BENCH =
            forEveryone("carpentry_bench", () -> new CarpentryBenchBlock(wood()));
    public static final DeferredHolder<Block, PlayerSignalBlock> REDSTONE_BLOCK =
            forAuthors("redstone_block", () -> new PlayerSignalBlock(author()));
    public static final DeferredHolder<Block, BorderBlock> BORDER =
            forAuthors("border", () -> new BorderBlock(author()));
    public static final DeferredHolder<Block, HiddenBlock> QUEST_LOCATION =
            forAuthors("quest_location", () -> new HiddenBlock(author(), LocationBlockEntity::new));
    public static final DeferredHolder<Block, AuthorBlock> COPY_BLOCK =
            forAuthors("copy_block", () -> new AuthorBlock(author(), CopyBlockEntity::new));
    public static final DeferredHolder<Block, BuilderBlock> BUILDER_BLOCK =
            forAuthors("builder_block", () -> new BuilderBlock(author()));

    public static final DeferredHolder<Block, ScriptedBlock> SCRIPTED_BLOCK =
            forAuthors("scripted_block", () -> new ScriptedBlock(author()));
    public static final DeferredHolder<Block, StoryDoorBlock> SCRIPTED_DOOR =
            withItem("scripted_door", () -> new StoryDoorBlock(author()), AuthorDoorItem::new);
    public static final DeferredHolder<Block, RankingBoardBlock> RANKING_BOARD =
            forAuthors("ranking_board", () -> new RankingBoardBlock(author().sound(SoundType.WOOD).noOcclusion()));

    public static final DeferredHolder<Block, QuestBoardBlock> QUEST_BOARD =
            forAuthors("quest_board", () -> new QuestBoardBlock(author().sound(SoundType.WOOD).noOcclusion()));

    /** Without an item: only a ranking board places it. */
    public static final DeferredHolder<Block, BoardPartBlock> BOARD_PART =
            BLOCKS.register("board_part", () -> new BoardPartBlock(author().sound(SoundType.WOOD).noOcclusion()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BenchBlockEntity>> BENCH_ENTITY =
            entity("carpentry_bench", BenchBlockEntity::new, CARPENTRY_BENCH);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RedstoneBlockEntity>> REDSTONE_ENTITY =
            entity("redstone_block", RedstoneBlockEntity::new, REDSTONE_BLOCK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BorderBlockEntity>> BORDER_ENTITY =
            entity("border", BorderBlockEntity::new, BORDER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LocationBlockEntity>> LOCATION_ENTITY =
            entity("quest_location", LocationBlockEntity::new, QUEST_LOCATION);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CopyBlockEntity>> COPY_ENTITY =
            entity("copy_block", CopyBlockEntity::new, COPY_BLOCK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BuilderBlockEntity>> BUILDER_ENTITY =
            entity("builder_block", BuilderBlockEntity::new, BUILDER_BLOCK);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ScriptedBlockEntity>> SCRIPTED_ENTITY =
            entity("scripted_block", ScriptedBlockEntity::new, SCRIPTED_BLOCK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DoorBlockEntity>> DOOR_ENTITY =
            entity("scripted_door", DoorBlockEntity::new, SCRIPTED_DOOR);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RankingBoardEntity>> RANKING_ENTITY =
            entity("ranking_board", RankingBoardEntity::new, RANKING_BOARD);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<QuestBoardEntity>> QUEST_BOARD_ENTITY =
            entity("quest_board", QuestBoardEntity::new, QUEST_BOARD);

    /** Needs two free blocks, and an operator like the other blocks for authors. */
    private static final class AuthorDoorItem extends DoubleHighBlockItem {

        AuthorDoorItem(Block block, Item.Properties properties) { super(block, properties); }

        @Nullable
        @Override
        protected BlockState getPlacementState(BlockPlaceContext context) {
            Player player = context.getPlayer();
            return player != null && !player.canUseGameMasterBlocks() ? null : super.getPlacementState(context);
        }
    }

    private static BlockBehaviour.Properties wood() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).instrument(NoteBlockInstrument.BASS)
                .strength(2.5F).sound(SoundType.WOOD).ignitedByLava();
    }

    /** Like a command block: nothing in the game breaks or moves it. */
    private static BlockBehaviour.Properties author() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN)
                .strength(-1.0F, 3_600_000.0F).noLootTable().pushReaction(PushReaction.BLOCK);
    }

    private static <B extends Block> DeferredHolder<Block, B> forEveryone(String name, Supplier<B> block) {
        return withItem(name, block, BlockItem::new);
    }

    private static <B extends Block> DeferredHolder<Block, B> forAuthors(String name, Supplier<B> block) {
        return withItem(name, block, GameMasterBlockItem::new);
    }

    private static <B extends Block> DeferredHolder<Block, B> withItem(
            String name, Supplier<B> block, BiFunction<Block, Item.Properties, Item> item) {
        DeferredHolder<Block, B> holder = BLOCKS.register(name, block);
        ALL_ITEMS.add(ITEMS.register(name, () -> item.apply(holder.get(), new Item.Properties())));
        return holder;
    }

    private static <E extends StoryBlockEntity<?>> DeferredHolder<BlockEntityType<?>, BlockEntityType<E>> entity(
            String name, BlockEntityType.BlockEntitySupplier<E> create, Supplier<? extends Block> block) {
        return ENTITIES.register(name, () -> BlockEntityType.Builder.of(create, block.get()).build(null));
    }

    public static List<Item> items() { return ALL_ITEMS.stream().<Item>map(DeferredHolder::get).toList(); }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        ENTITIES.register(modEventBus);
        BenchMenu.MENUS.register(modEventBus);
    }
}
