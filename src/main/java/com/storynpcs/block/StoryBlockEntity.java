package com.storynpcs.block;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BlockSettings;
import com.storynpcs.domain.dialogue.DialogueCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * A placed block with settings. They are saved as one text, which survives the
 * move of a world to another Minecraft version. Players only get to know what
 * their game has to draw, never the conditions, names or messages.
 */
public abstract class StoryBlockEntity<S extends BlockSettings> extends BlockEntity {

    private static final String SETTINGS = "Settings";
    /** Ticks between two looks for players nearby. */
    protected static final int LOOK_PERIOD = 10;

    private final BlockKind kind;
    private S settings;
    /** Settings that this version cannot read; kept until somebody saves new ones. */
    private String unread;
    /** Client side only. */
    private BlockOutline outline;

    protected StoryBlockEntity(BlockKind kind, BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.kind = kind;
        this.settings = cast(kind.fresh());
    }

    @SuppressWarnings("unchecked")
    private S cast(BlockSettings settings) { return (S) settings; }

    public BlockKind kind() { return kind; }

    /** Not to be changed in place; see {@link #apply}. */
    public S settings() { return settings; }

    /** Puts new settings into effect. They have to be of this block's kind. */
    public void apply(BlockSettings changed) {
        settings = cast(changed);
        unread = null;
        settingsChanged();
        changedForClients();
    }

    /** Called on the server when there are new settings. */
    protected void settingsChanged() {}

    protected void changedForClients() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** What the space around the block looks like now, or null when there is nothing to show. */
    @Nullable
    protected BlockOutline makeOutline() { return null; }

    /** What the client was told about it. */
    @Nullable
    public BlockOutline outline() { return outline; }

    /** Client: the space it is drawn in, which for a border is more than the block itself. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        // One up as well, for the upper half of a door.
        var own = new net.minecraft.world.phys.AABB(worldPosition).expandTowards(0, 1, 0);
        return outline == null ? own : own.minmax(outline.box().move(worldPosition));
    }

    public void serverTick(ServerLevel level) {}

    /** True once in {@link #LOOK_PERIOD} ticks, and for different blocks in different ticks. */
    protected boolean isTimeToLook(ServerLevel level) {
        return Math.floorMod(level.getGameTime() + worldPosition.asLong() * 31, LOOK_PERIOD) == 0;
    }

    /** Whether somebody who takes part in the game stands in the space and meets the conditions. */
    protected boolean isAnybody(ServerLevel level, Predicate<ServerPlayer> isThere,
                                List<DialogueCondition> conditions) {
        for (ServerPlayer player : level.players()) {
            if (player.isAlive() && !player.isSpectator() && isThere.test(player) && meets(player, conditions)) {
                return true;
            }
        }
        return false;
    }

    public static boolean meets(ServerPlayer player, List<DialogueCondition> conditions) {
        StoryNpcs mod = StoryNpcsAccess.mod(player);
        return mod != null && mod.getApplicationService() != null
                && mod.getApplicationService().meetsConditions(player.getUUID(), conditions);
    }

    // ---- lifecycle ----

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel) {
            StoryNpcs mod = StoryNpcsAccess.mod(level);
            if (mod != null) mod.getStoryBlocks().add(this);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level instanceof ServerLevel) {
            StoryNpcs mod = StoryNpcsAccess.mod(level);
            if (mod != null) mod.getStoryBlocks().remove(this);
        }
    }

    // ---- saving ----

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString(SETTINGS, unread != null ? unread : BlockKind.write(settings));
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        outline = BlockOutline.read(tag);
        if (!tag.contains(SETTINGS)) return;
        String text = tag.getString(SETTINGS);
        try {
            settings = cast(kind.read(text));
            unread = null;
        } catch (IllegalArgumentException e) {
            settings = cast(kind.fresh());
            unread = text;
            StoryNpcs.LOGGER.warn("The settings of the {} at {} cannot be read, it does nothing until they are saved again: {}",
                    kind.path(), worldPosition.toShortString(), e.getMessage());
        }
    }

    /** Whether the block stands still because its settings could not be read. */
    public boolean isUnread() { return unread != null; }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        BlockOutline shown = makeOutline();
        if (shown != null) shown.write(tag);
        writeForClients(tag);
        return tag;
    }

    /** Adds what the client needs besides the outline; it arrives in {@link #load}. */
    protected void writeForClients(CompoundTag tag) {}

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** This version sends no data at all for a block that has nothing to show any more. */
    @Override
    public void onDataPacket(net.minecraft.network.Connection connection, ClientboundBlockEntityDataPacket packet) {
        load(packet.getTag() == null ? new CompoundTag() : packet.getTag());
    }

    /** Settings can hold commands' worth of power, so only operators may bring them along in an item. */
    @Override
    public boolean onlyOpCanSetNbt() { return true; }

    /** What the block is doing, as a text of the block editor; blank for nothing to tell. */
    public String status() { return isUnread() ? "unread" : ""; }

    /** Drives {@link #serverTick}. */
    static void tick(Level level, BlockPos pos, BlockState state, BlockEntity entity) {
        if (level instanceof ServerLevel server && entity instanceof StoryBlockEntity<?> block && !block.isUnread()) {
            block.serverTick(server);
        }
    }
}
