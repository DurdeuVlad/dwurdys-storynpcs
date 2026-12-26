package com.storynpcs.block;

import com.storynpcs.script.ScriptHook;
import com.storynpcs.service.BlockEditService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** Looks like any block and does what scripts say. Only the NPC wand opens its settings, since a click is a hook. */
public class ScriptedBlock extends AuthorBlock {

    public static final IntegerProperty LIGHT = BlockStateProperties.LEVEL;
    public static final IntegerProperty POWER = BlockStateProperties.POWER;
    public static final BooleanProperty SOLID = BooleanProperty.create("solid");
    /** Ticks between two touches of the same player. */
    private static final int TOUCH_PERIOD = 10;

    public ScriptedBlock(Properties properties) {
        super(properties.noOcclusion().dynamicShape().lightLevel(state -> state.getValue(LIGHT)),
                ScriptedBlockEntity::new);
        registerDefaultState(stateDefinition.any().setValue(LIGHT, 0).setValue(POWER, 0).setValue(SOLID, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIGHT, POWER, SOLID);
    }

    /** Brings the settings of an item with data into the world, such as one from the pick block key. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
                            ItemStack stack) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ScriptedBlockEntity block
                && !block.isUnread()) {
            block.apply(block.settings());
        }
    }

    /** Drawn by its block entity. */
    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.ENTITYBLOCK_ANIMATED; }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = level.getBlockEntity(pos) instanceof ScriptedBlockEntity block
                ? block.look().getShape(level, pos, context) : Shapes.block();
        // Whatever it looks like, an author has to be able to click it.
        return shape.isEmpty() ? Shapes.block() : shape;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                           CollisionContext context) {
        if (!state.getValue(SOLID)) return Shapes.empty();
        return level.getBlockEntity(pos) instanceof ScriptedBlockEntity block
                ? block.look().getCollisionShape(level, pos, context) : Shapes.block();
    }

    @Override
    public boolean isSignalSource(BlockState state) { return true; }

    @Override
    public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return state.getValue(POWER);
    }

    // ---- hooks ----

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (BlockEditService.useWand(player.getItemInHand(hand), level, pos, player)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof ScriptedBlockEntity block) || !block.isClickable()) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer user) block.dispatch(ScriptHook.INTERACT, user);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (player instanceof ServerPlayer user && level.getBlockEntity(pos) instanceof ScriptedBlockEntity block) {
            block.dispatch(ScriptHook.CLICKED, user);
        }
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) { touch(level, pos, entity); }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        touch(level, pos, entity);
    }

    private static void touch(Level level, BlockPos pos, Entity entity) {
        if (entity instanceof ServerPlayer player && !player.isSpectator() && player.tickCount % TOUCH_PERIOD == 0
                && level.getBlockEntity(pos) instanceof ScriptedBlockEntity block) {
            block.dispatch(ScriptHook.TOUCH, player);
        }
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos neighborPos,
                                   boolean movedByPiston) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ScriptedBlockEntity block) {
            block.neighborChanged();
        }
    }
}
