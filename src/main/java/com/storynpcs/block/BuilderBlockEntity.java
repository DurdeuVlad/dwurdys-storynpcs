package com.storynpcs.block;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BuilderSettings;
import com.storynpcs.domain.schematic.BuildPlan;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicStore;
import com.storynpcs.runtime.job.NpcWorker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Locale;

/** A place where a building goes up, by itself or by the hands of NPCs. */
public class BuilderBlockEntity extends StoryBlockEntity<BuilderSettings> {

    /** How far the building is. */
    public enum State { WAITING, BUILDING, DONE }

    /** What keeps a building from going up, for the author. */
    public enum Problem { NONE, NO_BUILDING, NOT_FOUND, NO_ROOM, NOT_LOADED, BUSY, TURNED_OFF }

    private static final String STATE = "State";
    private static final String SIZE = "Size";
    private static final String POWERED = "Powered";
    /** Ticks until the next try when the building could not be started yet. */
    private static final int RETRY_PERIOD = 20;

    private State state = State.WAITING;
    private Problem problem = Problem.NONE;
    /** Of the turned building; empty as long as it is not known. */
    private int[] size = {};
    private boolean powered;
    /** Whether the building was handed to {@link com.storynpcs.service.SchematicBuildService} since the world started. */
    private boolean handedOver;
    /** The building while it waits for its place to be free or loaded. */
    private Schematic loaded;

    public BuilderBlockEntity(BlockPos pos, BlockState blockState) {
        super(BlockKind.BUILDER_BLOCK, StoryBlocks.BUILDER_ENTITY.get(), pos, blockState);
    }

    public State state() { return state; }

    public Problem problem() { return problem; }

    @Override
    public String status() {
        if (isUnread()) return super.status();
        if (problem != Problem.NONE) return "problem." + problem.name().toLowerCase(Locale.ROOT);
        return "builder." + (wantsBuilders() ? "for_npcs" : state.name().toLowerCase(Locale.ROOT));
    }

    /** The corner with the lowest coordinates, also when the building is turned. */
    public BlockPos origin() {
        return worldPosition.offset(settings().getOffsetX(), settings().getOffsetY(), settings().getOffsetZ());
    }

    /** Puts the building up, again if it stood already. */
    public void start() {
        if (!(level instanceof ServerLevel server) || state == State.BUILDING) return;
        if (settings().getBuilding() == null) {
            problem = Problem.NO_BUILDING;
            return;
        }
        handedOver = false;
        setState(State.BUILDING);
        build(server);
    }

    /** Waits for the next start; what stands already stays. */
    public void reset() { setState(State.WAITING); }

    /** Called by an NPC that found nothing left to do. */
    public void finish() { setState(State.DONE); }

    private void setState(State changed) {
        state = changed;
        problem = Problem.NONE;
        setChanged();
    }

    /** Whether NPCs with the builder job are wanted here. */
    public boolean wantsBuilders() {
        return state == State.BUILDING && !isRemoved() && !isUnread() && problem == Problem.NONE
                && size.length == 3 && !buildsItself();
    }

    /** Also when the building is too large for hands. */
    private boolean buildsItself() {
        return settings().getBuilder() == BuilderSettings.Builder.BLOCK
                || size.length == 3 && (long) size[0] * size[1] * size[2] > NpcWorker.MAX_VOLUME;
    }

    @Override
    public void serverTick(ServerLevel level) {
        if (state == State.BUILDING) {
            if (Math.floorMod(level.getGameTime() + worldPosition.asLong(), RETRY_PERIOD) == 0) build(level);
        } else if (state == State.WAITING && settings().getStart() == BuilderSettings.Start.PLAYER_NEAR
                && isTimeToLook(level)) {
            double range = settings().getRange() + 0.5;
            if (isAnybody(level, player -> player.position().distanceToSqr(worldPosition.getX() + 0.5,
                    worldPosition.getY(), worldPosition.getZ() + 0.5) <= range * range, settings().getConditions())) {
                start();
            }
        }
    }

    /** Called when the redstone signal at the block may have changed. */
    void signal(boolean on) {
        if (on == powered) return;
        powered = on;
        setChanged();
        if (on && settings().getStart() == BuilderSettings.Start.REDSTONE) start();
    }

    private String tag() { return "block:" + level.dimension().location() + ":" + worldPosition.asLong(); }

    private void build(ServerLevel level) {
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        if (mod == null) return;
        var builds = mod.getSchematicBuildService();
        if (handedOver) {
            if (!builds.hasActiveBuild(tag())) setState(State.DONE);
            return;
        }
        if (size.length != 3 || (buildsItself() && loaded == null)) loaded = measure(level);
        if (size.length != 3 || (buildsItself() && loaded == null)) return;
        BlockPos origin = origin();
        if (origin.getY() < level.getMinBuildHeight() || origin.getY() + size[1] > level.getMaxBuildHeight()) {
            problem = Problem.NO_ROOM;
        } else if (!ServerSettings.BUILD_ENABLED.get()) {
            problem = Problem.TURNED_OFF;
        } else if (!buildsItself()) {
            problem = Problem.NONE; // NPCs come and get it
            loaded = null;
        } else if (!level.hasChunksAt(origin, origin.offset(size[0] - 1, size[1] - 1, size[2] - 1))) {
            problem = Problem.NOT_LOADED;
        } else if (builds.startBuild(level, loaded, origin, settings().getTurns(), tag()).isPresent()) {
            problem = Problem.BUSY;
        } else {
            problem = Problem.NONE;
            handedOver = true;
            loaded = null;
        }
    }

    /** Looks the building up, and its size with it. */
    private Schematic measure(ServerLevel level) {
        Schematic schematic = SchematicStore.load(level.getServer(), settings().getBuilding().getPath())
                .schematic().orElse(null);
        if (schematic == null) {
            problem = Problem.NOT_FOUND;
            return null;
        }
        int[] measured = {BuildPlan.rotatedWidth(schematic, settings().getTurns()), schematic.height(),
                BuildPlan.rotatedLength(schematic, settings().getTurns())};
        if (!java.util.Arrays.equals(size, measured)) {
            size = measured;
            changedForClients();
        }
        return schematic;
    }

    @Override
    protected void settingsChanged() {
        size = new int[0];
        loaded = null;
        problem = Problem.NONE;
        if (state == State.BUILDING && !handedOver) state = State.WAITING;
        if (level instanceof ServerLevel server && settings().getBuilding() != null) measure(server);
    }

    @Override
    protected BlockOutline makeOutline() {
        return size.length != 3 ? null : BlockOutline.box(settings().getOffsetX(), settings().getOffsetY(),
                settings().getOffsetZ(), size[0], size[1], size[2]);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString(STATE, state.name().toLowerCase(Locale.ROOT));
        tag.putIntArray(SIZE, size);
        tag.putBoolean(POWERED, powered);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        state = switch (tag.getString(STATE)) {
            case "building" -> State.BUILDING;
            case "done" -> State.DONE;
            default -> State.WAITING;
        };
        size = tag.getIntArray(SIZE);
        powered = tag.getBoolean(POWERED);
    }
}
