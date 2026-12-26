package com.storynpcs.runtime.job;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.job.JobInstance;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicStore;
import com.storynpcs.entity.EntityDataRevision;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Up to 1.4 the buildings that came with the mod looked different under the
 * same names. A builder from that time that went on with the new one would tear
 * up the house it built, or finish half a house as another. So it leaves what
 * stands alone, and begins with the new building once the place is clear.
 */
public final class OldBuilding {

    private static final String KEY = "StoryNpcsOldBuilding";
    /** Saved before {@link EntityDataRevision#OWN_BUILDINGS}, and nobody has looked at the job yet. */
    private static final String NOT_LOOKED_AT = "?";
    /** Fewer blocks than this are no building. */
    private static final int A_FEW_BLOCKS = 12;

    /** Name of the building, or empty if there is none to spare. */
    private String name = "";
    private boolean told;

    public void load(CompoundTag tag, int revision) {
        name = revision < EntityDataRevision.OWN_BUILDINGS ? NOT_LOOKED_AT : tag.getStringOr(KEY, "");
    }

    public void save(CompoundTag tag) {
        if (!name.isEmpty()) {
            tag.putString(KEY, name);
        }
    }

    /** Only the job that the NPC had when it was loaded counts, not one that it gets later. */
    public void recognize(@Nullable JobInstance job) {
        if (!name.equals(NOT_LOOKED_AT)) {
            return;
        }
        var id = job == null || job.getConfig().getType() != JobType.BUILDER ? null
                : job.getConfig().getBuildSchematicId();
        name = id == null ? "" : id.getPath();
    }

    /** Whether the NPC has to keep its hands off, because its old building still stands at the site. */
    public boolean stands(StoryNpcEntity npc, ServerLevel level, String building, Schematic schematic,
                          BlockPos origin) {
        if (name.isEmpty()) {
            return false;
        }
        if (name.equals(NOT_LOOKED_AT)) {
            name = building;
        }
        if (!name.equals(building)) {
            name = ""; // the owner chose something else
            return false;
        }
        if (!SchematicStore.isBundled(level.getServer(), building)) {
            return false; // the owner's own file, which did not change
        }
        BlockPos end = origin.offset(schematic.width() - 1, schematic.height() - 1, schematic.length() - 1);
        if (!level.hasChunksAt(origin, end)) {
            return true;
        }
        int found = 0;
        for (BlockPos pos : BlockPos.betweenClosed(origin, end)) {
            if (isBuilt(level.getBlockState(pos)) && ++found >= A_FEW_BLOCKS) {
                if (!told) {
                    told = true;
                    StoryNpcs.LOGGER.info("Builder {} at {} leaves its '{}' as it is: the building with this name "
                            + "looks different since 1.5.0. Clear the place and it builds the new one.",
                            npc.getDisplayName().getString(), origin.toShortString(), building);
                }
                return true;
            }
        }
        name = "";
        return false;
    }

    /** Whether somebody put that block there; hills, trees and grass do not count. */
    private static boolean isBuilt(BlockState state) {
        return !state.isAir() && !state.canBeReplaced() && state.getFluidState().isEmpty()
                && !state.is(BlockTags.SUBSTRATE_OVERWORLD) && !state.is(BlockTags.SAND) && !state.is(Blocks.GRAVEL)
                && !state.is(BlockTags.BASE_STONE_OVERWORLD) && !state.is(BlockTags.BASE_STONE_NETHER)
                && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.FLOWERS)
                && !state.is(BlockTags.SNOW) && !state.is(BlockTags.ICE);
    }
}
