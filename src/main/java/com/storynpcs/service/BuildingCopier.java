package com.storynpcs.service;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.block.CopyBlockEntity;
import com.storynpcs.domain.block.CopySettings;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicReader;
import com.storynpcs.domain.schematic.SchematicStore;
import com.storynpcs.domain.schematic.SchematicWriter;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Saves the part of the world that a copy block marks as a building for builders. */
public final class BuildingCopier {

    private BuildingCopier() {}

    /**
     * Reads the blocks now and writes the file aside, so that the server does not wait for the disk.
     *
     * @param replace whether a building of the same name may be lost
     * @param author  who is saving it
     * @param whenDone called on the server thread
     */
    static void copy(ServerLevel level, CopyBlockEntity block, boolean replace, String author, Consumer<BlockEditResult> whenDone) {
        CopySettings settings = block.settings();
        String name = settings.getName();
        if (name.isEmpty()) {
            whenDone.accept(BlockEditResult.failed("copy_no_name"));
            return;
        }
        Path file = SchematicStore.creatorDir().resolve(name + ".schem");
        boolean known = Files.exists(file) || SchematicStore.list(level.getServer()).contains(name);
        if (known && !replace && !name.equals(block.savedAs())) {
            whenDone.accept(BlockEditResult.failed(BlockEditResult.EXISTS));
            return;
        }
        long volume = (long) settings.getWidth() * settings.getHeight() * settings.getLength();
        BlockPos origin = block.origin();
        BlockPos end = origin.offset(settings.getWidth() - 1, settings.getHeight() - 1, settings.getLength() - 1);
        if (volume > Schematic.MAX_BLOCKS) {
            whenDone.accept(BlockEditResult.failed("copy_too_large"));
            return;
        }
        if (origin.getY() < level.getMinBuildHeight() || end.getY() >= level.getMaxBuildHeight()) {
            whenDone.accept(BlockEditResult.failed("copy_outside"));
            return;
        }
        if (!level.hasChunksAt(origin, end)) {
            whenDone.accept(BlockEditResult.failed("copy_not_loaded"));
            return;
        }
        Schematic schematic = read(level, name, origin, settings, block.getBlockPos());
        int dataVersion = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        var history = mod == null || mod.getApplicationService() == null ? null : mod.getApplicationService().fileHistory();
        CompletableFuture.supplyAsync(() -> {
            try {
                byte[] bytes = SchematicWriter.toBytes(schematic, dataVersion);
                SchematicReader.read(name, bytes); // a file that cannot be read back is worth nothing
                if (history == null) {
                    SchematicWriter.write(file, bytes);
                } else {
                    try (var who = history.by(author)) {
                        history.before(file);
                        SchematicWriter.write(file, bytes);
                        history.after(file, false);
                    }
                }
                return BlockEditResult.done("copied", name);
            } catch (Exception e) {
                StoryNpcs.LOGGER.error("The building {} could not be saved", name, e);
                return BlockEditResult.failed("copy_failed", String.valueOf(e.getMessage()));
            }
        }, Util.ioPool()).thenAcceptAsync(result -> {
            if (result.success()) block.setSavedAs(name);
            whenDone.accept(result);
        }, level.getServer());
    }

    /** The copy block does not become part of the building. */
    private static Schematic read(ServerLevel level, String name, BlockPos origin, CopySettings settings,
                                  BlockPos self) {
        int width = settings.getWidth();
        int height = settings.getHeight();
        int length = settings.getLength();
        int[] blocks = new int[width * height * length];
        List<String> palette = new ArrayList<>();
        Map<BlockState, Integer> indexOf = new IdentityHashMap<>();
        List<Schematic.BlockEntityRecord> contents = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int at = 0;
        for (int y = 0; y < height; y++) {
            for (int z = 0; z < length; z++) {
                for (int x = 0; x < width; x++) {
                    pos.setWithOffset(origin, x, y, z);
                    BlockState state = pos.equals(self) ? Blocks.AIR.defaultBlockState() : level.getBlockState(pos);
                    blocks[at++] = indexOf.computeIfAbsent(state, added -> {
                        palette.add(BlockStateParser.serialize(added));
                        return palette.size() - 1;
                    });
                    BlockEntity entity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
                    if (entity != null) {
                        contents.add(new Schematic.BlockEntityRecord(x, y, z,
                                String.valueOf(BlockEntityType.getKey(entity.getType())), entity.saveWithoutMetadata(level.registryAccess())));
                    }
                }
            }
        }
        return new Schematic(name, width, height, length, palette, blocks, contents, List.of());
    }
}
