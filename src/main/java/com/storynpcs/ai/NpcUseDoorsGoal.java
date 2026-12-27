package com.storynpcs.ai;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.runtime.site.SiteGuard;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import com.storynpcs.ai.pathing.StoryNpcPathNavigator;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.Set;

/**
 * Opens the doors on the NPC's way and closes them behind it, for NPCs with
 * {@code doorInteract}. Works like a villager: the door opens before the NPC
 * bumps into it, and stays open while others are still coming through. A door
 * that somebody else left open is left as it is.
 *
 * <p>Takes no goal flag, so it runs beside whatever makes the NPC walk.
 */
public class NpcUseDoorsGoal extends Goal {

    private static final double OPEN_DISTANCE = 1.75;
    /** How close others have to be to have the door held open for them. */
    private static final double HOLD_DISTANCE = 3.0;

    private final StoryNpcEntity npc;
    /** Lower halves of the doors this NPC opened and still has to close. */
    private final Set<BlockPos> toClose = new HashSet<>();

    public NpcUseDoorsGoal(StoryNpcEntity npc) {
        this.npc = npc;
    }

    @Override
    public boolean canUse() {
        return !toClose.isEmpty() || (npc.getNavigation().getPath() != null && opensDoors());
    }

    private boolean opensDoors() {
        return npc.getDefinition().map(def -> def.getAi() != null && def.getAi().isDoorInteract()).orElse(false);
    }

    @Override
    public void tick() {
        if (opensDoors()) {
            openDoorsAhead();
        }
        toClose.removeIf(this::closeUnlessNeeded);
    }

    private void openDoorsAhead() {
        Path path = npc.getNavigation().getPath();
        if (path == null || path.isDone()) {
            return;
        }
        int end = Math.min(path.getNextNodeIndex() + 1, path.getNodeCount() - 1);
        for (int i = Math.max(0, path.getNextNodeIndex() - 1); i <= end; i++) {
            BlockPos pos = path.getNodePos(i);
            BlockState state = SiteSight.blocks(npc).getBlockState(pos);
            if (DoorBlock.isWoodenDoor(state) && !state.getValue(DoorBlock.OPEN)
                    && pos.closerToCenterThan(npc.position(), OPEN_DISTANCE)
                    && StoryNpcPathNavigator.isAboutToCross(npc, pos)
                    && !NpcAuthoredBehaviorGoals.DoorBustGoal.breaks(npc, pos)) {
                setOpen(state, pos, true);
                toClose.add(pos.immutable());
            }
        }
    }

    /** @return {@code true} once this NPC has nothing more to do with the door. */
    private boolean closeUnlessNeeded(BlockPos pos) {
        if (!npc.level().isLoaded(pos)) {
            return true;
        }
        BlockState state = SiteSight.blocks(npc).getBlockState(pos);
        if (!DoorBlock.isWoodenDoor(state) || !state.getValue(DoorBlock.OPEN)) {
            return true;
        }
        AABB doorway = new AABB(pos).expandTowards(0, 1, 0);
        if (StoryNpcPathNavigator.isAboutToCross(npc, pos)
                || !npc.level().getEntitiesOfClass(LivingEntity.class, doorway,
                        EntitySelector.NO_SPECTATORS).isEmpty()
                || !npc.level().getEntitiesOfClass(StoryNpcEntity.class, doorway.inflate(HOLD_DISTANCE),
                        other -> StoryNpcPathNavigator.isAboutToCross(other, pos)).isEmpty()) {
            return false;
        }
        setOpen(state, pos, false);
        return true;
    }

    /** A door of a look opens for those who see it, any other for everybody. */
    private void setOpen(BlockState state, BlockPos pos, boolean open) {
        SiteView view = SiteSight.of(npc);
        if (view != null && view.at(pos) != null) {
            SiteGuard.open(StoryNpcsAccess.require(npc).getSites(), npc, view.around(pos), pos, state, open);
        } else {
            ((DoorBlock) state.getBlock()).setOpen(npc, npc.level(), state, pos, open);
        }
    }
}
