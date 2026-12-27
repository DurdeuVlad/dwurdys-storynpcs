package com.storynpcs.runtime.site;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.network.ClientboundSiteLightPayload;
import it.unimi.dsi.fastutil.shorts.ShortOpenHashSet;
import it.unimi.dsi.fastutil.shorts.ShortSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.world.level.storage.TagValueInput;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Tells the game of a player what they see. It only ever gets the blocks of the game itself, as if they had
 * been changed one by one, so that every mod that draws the world shows them like all others.
 */
public final class SitePackets {

    /** As far as light reaches. */
    private static final int LIGHT = 15;

    private SitePackets() {}

    /** Past {@link #seenBy}, which would hold back what the look has written on its signs. */
    private static void send(ServerPlayer player, Packet<?> packet) {
        player.connection.getConnection().send(packet);
    }

    // ---- when the view changes, or a chunk arrives ----

    /** Everything that is not the same before and after. */
    static void change(ServerPlayer player, @Nullable SiteView before, @Nullable SiteView after) {
        Set<RegionArea> areas = new LinkedHashSet<>();
        if (before != null) before.looks().stream().filter(look -> after == null || !after.looks().contains(look)).forEach(look -> areas.add(look.area()));
        if (after != null) after.looks().stream().filter(look -> before == null || !before.looks().contains(look)).forEach(look -> areas.add(look.area()));
        for (RegionArea area : areas) {
            for (int x = area.x1() >> 4; x <= area.x2() >> 4; x++) {
                for (int z = area.z1() >> 4; z <= area.z2() >> 4; z++) {
                    if (player.getChunkTrackingView().contains(x, z)) sections(player, area, x, z, before, after);
                }
            }
        }
    }

    /** After the game sent a chunk as it is in the world. */
    static void chunk(ServerPlayer player, SiteView view, ChunkPos chunk) {
        for (LookBlocks look : view.looks()) {
            if (look.area().touchesChunk(chunk.x(), chunk.z())) sections(player, look.area(), chunk.x(), chunk.z(), null, view);
            light(player, look.area(), chunk);
        }
    }

    /** Also for a chunk beside a look: its light comes from the world, and the torches of the look shine into it. */
    private static void light(ServerPlayer player, RegionArea area, ChunkPos chunk) {
        int x1 = Math.max(area.x1(), chunk.getMinBlockX() - LIGHT), x2 = Math.min(area.x2(), chunk.getMaxBlockX() + LIGHT);
        int z1 = Math.max(area.z1(), chunk.getMinBlockZ() - LIGHT), z2 = Math.min(area.z2(), chunk.getMaxBlockZ() + LIGHT);
        if (x1 > x2 || z1 > z2) return;
        ClientboundSiteLightPayload again = new ClientboundSiteLightPayload(new BlockPos(x1, area.y1(), z1), new BlockPos(x2, area.y2(), z2));
        if (player.connection.hasChannel(again)) PacketDistributor.sendToPlayer(player, again);
    }

    private static void sections(ServerPlayer player, RegionArea area, int chunkX, int chunkZ, @Nullable SiteView before, @Nullable SiteView after) {
        ServerLevel level = player.level();
        if (!level.hasChunk(chunkX, chunkZ)) return;
        int fromX = Math.max(area.x1(), chunkX << 4), toX = Math.min(area.x2(), (chunkX << 4) + 15);
        int fromZ = Math.max(area.z1(), chunkZ << 4), toZ = Math.min(area.z2(), (chunkZ << 4) + 15);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int sectionY = area.y1() >> 4; sectionY <= area.y2() >> 4; sectionY++) {
            int fromY = Math.max(area.y1(), sectionY << 4), toY = Math.min(area.y2(), (sectionY << 4) + 15);
            ShortSet changed = new ShortOpenHashSet();
            List<BlockPos> written = new ArrayList<>();
            LevelChunkSection seen = null;
            for (int y = fromY; y <= toY; y++) {
                for (int z = fromZ; z <= toZ; z++) {
                    for (int x = fromX; x <= toX; x++) {
                        BlockState was = before == null ? null : before.at(x, y, z), is = after == null ? null : after.at(x, y, z);
                        if (was == null && is == null) continue;
                        pos.set(x, y, z);
                        BlockState shown = is == null ? level.getBlockState(pos) : is;
                        if (seen == null) seen = new LevelChunkSection(level.palettedContainerFactory());
                        seen.setBlockState(x & 15, y & 15, z & 15, shown, false);
                        changed.add(SectionPos.sectionRelativePos(pos));
                        if (shown.hasBlockEntity()) written.add(pos.immutable());
                    }
                }
            }
            if (changed.isEmpty()) continue;
            send(player, new ClientboundSectionBlocksUpdatePacket(SectionPos.of(chunkX, sectionY, chunkZ), changed, seen));
            for (BlockPos one : written) written(player, after, one);
        }
    }

    /** What is on a sign, a banner or a head at a place. */
    private static void written(ServerPlayer player, @Nullable SiteView view, BlockPos pos) {
        ServerLevel level = player.level();
        BlockState state = view == null ? null : view.at(pos);
        BlockEntity entity;
        if (state == null) {
            entity = level.getBlockEntity(pos);
        } else {
            CompoundTag data = view.around(pos) == null ? null : view.around(pos).contents(pos);
            if (data == null || !(state.getBlock() instanceof EntityBlock block)) return;
            entity = block.newBlockEntity(pos, state);
            if (entity == null) return;
            try {
                entity.setLevel(level);
                entity.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data));
            } catch (RuntimeException e) {
                StoryNpcs.LOGGER.warn("What the {} of a look at {} holds cannot be read: {}", state.getBlock(), pos.toShortString(), e.toString());
                return;
            }
        }
        // The same few things that the game tells about it: never what is in a chest.
        Packet<?> packet = entity == null ? null : entity.getUpdatePacket();
        if (packet != null) send(player, packet);
    }

    static void block(ServerPlayer player, BlockPos pos, BlockState state) { send(player, new ClientboundBlockUpdatePacket(pos, state)); }

    // ---- what the game sends by itself ----

    /**
     * A packet of the game as it is right for what a player sees.
     *
     * @return null for one that is about a block which the player does not see
     */
    public static @Nullable Packet<?> seenBy(SiteView view, Packet<?> packet) {
        return switch (packet) {
            case ClientboundBlockUpdatePacket update -> {
                BlockState seen = view.at(update.getPos());
                yield seen == null || seen == update.getBlockState() ? packet : new ClientboundBlockUpdatePacket(update.getPos(), seen);
            }
            case ClientboundBlockEntityDataPacket data -> view.at(data.getPos()) == null ? packet : null;
            case ClientboundBlockEventPacket event -> view.at(event.getPos()) == null ? packet : null;
            case ClientboundBlockDestructionPacket cracks -> view.at(cracks.getPos()) == null ? packet : null;
            default -> packet;
        };
    }

    /** Many blocks of the world changed at once: puts back those which the player sees otherwise. */
    public static void after(ServerPlayer player, SiteView view, ClientboundSectionBlocksUpdatePacket packet) {
        List<BlockPos> wrong = new ArrayList<>();
        packet.runUpdates((pos, state) -> {
            BlockState seen = view.at(pos);
            if (seen != null && seen != state) wrong.add(pos.immutable());
        });
        for (BlockPos pos : wrong) block(player, pos, view.at(pos));
    }
}
