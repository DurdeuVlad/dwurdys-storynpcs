package com.storynpcs.block;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BlockSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.runtime.block.ScriptBlocks;
import com.storynpcs.script.ScriptHook;
import com.storynpcs.script.api.ScriptContext;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A block that runs scripts and looks like another block. */
public abstract class ScriptBlockEntity<S extends BlockSettings> extends StoryBlockEntity<S> {

    private static final String DATA = "ScriptData";
    private static final String LOOK = "Look";
    private static final String CLICKABLE = "Clickable";
    private static final int NO_SIGNAL_YET = -1;

    /** What scripts save about the block. */
    private CompoundTag data = new CompoundTag();
    /** What they only keep until the block is unloaded. */
    private final Map<String, Object> memory = new HashMap<>();
    /** What a script made it look like, or on the client what it looks like; blank for what the settings say. */
    private String look = "";
    private BlockState lookState;
    private boolean started;
    private int signal = NO_SIGNAL_YET;
    /** Client side only: whether a click does anything. */
    private boolean clickable;

    protected ScriptBlockEntity(BlockKind kind, BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(kind, type, pos, state);
    }

    public CompoundTag data() { return data; }

    public Map<String, Object> memory() { return memory; }

    protected abstract List<NamespacedId> scripts();

    // ---- hooks ----

    /** Runs a hook of the block's scripts. They are limited and stopped by the script runtime itself. */
    public void dispatch(ScriptHook hook, @Nullable ServerPlayer player) {
        StoryNpcs mod = scripts().isEmpty() || isUnread() ? null : StoryNpcsAccess.mod(level);
        if (mod == null || mod.getApplicationService() == null) return;
        mod.getScriptRuntime().dispatchFor(hook, ScriptContext.of(hook.jsName(), null, null,
                player == null ? null : player.getUUID().toString(),
                player == null ? null : player.getScoreboardName(),
                level.dimension().location().toString()).atBlock(ScriptBlocks.name(worldPosition)), scripts());
    }

    @Override
    public void serverTick(ServerLevel level) {
        if (!started) {
            started = true;
            dispatch(ScriptHook.INIT, null);
        }
        dispatch(ScriptHook.TICK, null);
    }

    public int receivedPower() { return level == null ? 0 : level.getBestNeighborSignal(worldPosition); }

    /** Called when a block beside this one has changed. */
    void neighborChanged() {
        int now = receivedPower();
        if (signal == now) return;
        // After loading, the first look only finds out how it is.
        boolean known = signal != NO_SIGNAL_YET || now > 0;
        signal = now;
        if (known) dispatch(ScriptHook.REDSTONE, null);
    }

    /** Whether a click on the block does something. */
    public boolean isClickable() { return level != null && level.isClientSide ? clickable : !scripts().isEmpty(); }

    // ---- look ----

    /** What the settings say it looks like. */
    protected abstract String authoredLook();

    protected boolean canLookLike(BlockState state) { return !(state.getBlock() instanceof ScriptedBlock); }

    /** The block it looks like; a plain one when the name means nothing here. */
    public BlockState look() {
        if (lookState == null) {
            lookState = parse(look.isEmpty() ? authoredLook() : look);
            if (lookState == null) lookState = parse(authoredLook());
            if (lookState == null) lookState = fallbackLook();
        }
        return lookState;
    }

    protected abstract BlockState fallbackLook();

    @Nullable
    private BlockState parse(String name) {
        try {
            BlockState state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), name, false).blockState();
            return canLookLike(state) ? state : null;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException unknown) {
            return null;
        }
    }

    /** @return whether there is such a block */
    public boolean setLook(String name) {
        if (parse(name) == null) return false;
        if (!name.equals(look)) {
            look = name;
            lookState = null;
            changedForClients();
        }
        return true;
    }

    @Override
    protected void settingsChanged() {
        look = "";
        lookState = null;
        started = false;
        memory.clear();
    }

    // ---- saving ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!data.isEmpty()) tag.put(DATA, data.copy());
        if (!look.isEmpty()) tag.putString(LOOK, look);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        data = tag.getCompound(DATA).copy();
        look = tag.getString(LOOK);
        lookState = null;
        clickable = tag.getBoolean(CLICKABLE);
    }

    @Override
    protected void writeForClients(CompoundTag tag) {
        tag.putString(LOOK, look.isEmpty() ? authoredLook() : look);
        tag.putBoolean(CLICKABLE, !scripts().isEmpty());
    }
}
