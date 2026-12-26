package com.storynpcs.block;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.redstone.Orientation;
import com.storynpcs.script.ScriptHook;
import com.storynpcs.service.BlockEditService;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiConsumer;

/**
 * A door that looks like any other and that only some players can open. NPCs
 * open it like every wooden door. Only the NPC wand opens its settings.
 */
public class StoryDoorBlock extends DoorBlock implements EntityBlock, GameMasterBlock {

    public StoryDoorBlock(Properties properties) { super(BlockSetType.OAK, properties.noOcclusion()); }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? new DoorBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                 BlockEntityType<T> type) {
        return level.isClientSide() ? null : StoryBlockEntity::tick;
    }

    /** Both halves are drawn by the block entity; the model of its own is empty. */
    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    private static BlockPos lower(BlockState state, BlockPos pos) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
    }

    @Nullable
    private static DoorBlockEntity door(LevelReader level, BlockState state, BlockPos pos) {
        return level.getBlockEntity(lower(state, pos)) instanceof DoorBlockEntity door ? door : null;
    }

    /** A door that belongs to a story does not fall when somebody digs away the ground. */
    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER || super.canSurvive(state, level, pos);
    }

    @Override
    protected void onExplosionHit(BlockState state, ServerLevel level, BlockPos pos, Explosion explosion,
                                  BiConsumer<ItemStack, BlockPos> drops) {
        // Wind charges open wooden doors, but not one that has its own rules.
    }

    // ---- opening ----

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        return BlockEditService.useWand(stack, level, lower(state, pos), player)
                ? InteractionResult.SUCCESS
                : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        DoorBlockEntity door = door(level, state, pos);
        if (door != null && player instanceof ServerPlayer user) {
            door.dispatch(ScriptHook.INTERACT, user);
            if (door.mayUse(user)) {
                setOpen(user, level, state, pos, !isOpen(state));
            } else {
                String message = door.settings().getMessage();
                user.sendSystemMessage(message.isEmpty() ? Component.translatable("message.storynpcs.door_locked")
                        : Component.literal(message), true);
                level.playSound(null, pos, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 0.6F, 1.0F);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void attack(BlockState state, Level level, BlockPos pos, Player player) {
        DoorBlockEntity door = door(level, state, pos);
        if (door != null && player instanceof ServerPlayer user) door.dispatch(ScriptHook.CLICKED, user);
    }

    /** Also how NPCs and scripts open it. */
    @Override
    public void setOpen(@Nullable Entity by, Level level, BlockState state, BlockPos pos, boolean open) {
        if (state.is(this) && isOpen(state) != open) move(by, level, state.setValue(OPEN, open), pos);
    }

    private void move(@Nullable Entity by, Level level, BlockState state, BlockPos pos) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
        DoorBlockEntity door = door(level, state, pos);
        if (door == null) return;
        BlockSetType type = ((DoorBlock) door.look().getBlock()).type();
        boolean open = isOpen(state);
        level.playSound(null, pos, open ? type.doorOpen() : type.doorClose(), SoundSource.BLOCKS, 1.0F,
                level.getRandom().nextFloat() * 0.1F + 0.9F);
        level.gameEvent(by, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
        door.moved(by instanceof ServerPlayer player ? player : null);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                   @Nullable Orientation orientation, boolean movedByPiston) {
        DoorBlockEntity door = level.isClientSide() || neighbor == this ? null : door(level, state, pos);
        if (door == null) return;
        door.neighborChanged();
        BlockPos lower = lower(state, pos);
        boolean signal = level.hasNeighborSignal(lower) || level.hasNeighborSignal(lower.above());
        // The hook may have moved the door just now.
        BlockState now = level.getBlockState(pos);
        if (!door.settings().isRedstone() || !now.is(this) || signal == now.getValue(POWERED)) return;
        BlockState powered = now.setValue(POWERED, signal);
        if (isOpen(now) != signal) move(null, level, powered.setValue(OPEN, signal), pos);
        else level.setBlock(pos, powered, Block.UPDATE_CLIENTS);
    }

    /** A signal only opens it once its settings say so. */
    @Nullable
    @Override
    public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        return state == null ? null : state.setValue(POWERED, false).setValue(OPEN, false);
    }
}
