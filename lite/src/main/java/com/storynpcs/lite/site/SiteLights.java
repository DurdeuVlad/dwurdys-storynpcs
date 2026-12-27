package com.storynpcs.lite.site;

import com.storynpcs.lite.Paper;
import com.storynpcs.lite.entity.Viewers;
import com.storynpcs.network.ClientboundSiteLightPayload;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import it.unimi.dsi.fastutil.shorts.ShortOpenHashSet;
import it.unimi.dsi.fastutil.shorts.ShortSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LightEngine;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The light in and around the looks of places. A chunk brings the light of the world along, and the game of a
 * player takes that over later than the blocks, so a lit room of a look would be dark. When nothing more
 * arrives, those blocks that let light through in another way than the world's change to the world's and back at
 * one stroke: nobody sees that, but the game works out its light anew.
 */
public final class SiteLights {

    /** How long no chunk has come before it begins. The light of the last one is taken over by then. */
    private static final int QUIET_TICKS = 15;
    private static final int SECTIONS_IN_A_TICK = 6;

    private static final class Waiting {
        final ServerLevel level;
        final Set<SectionPos> sections = new LinkedHashSet<>();
        int begins;

        Waiting(ServerLevel level) { this.level = level; }
    }

    private static final Map<UUID, Waiting> WAITING = new HashMap<>();

    private SiteLights() {}

    public static void ask(ServerPlayer player, ClientboundSiteLightPayload box) {
        Waiting waiting = WAITING.get(player.getUUID());
        if (waiting == null || waiting.level != player.level()) WAITING.put(player.getUUID(), waiting = new Waiting(player.level()));
        SectionPos.betweenClosedStream(SectionPos.of(box.from()).x(), SectionPos.of(box.from()).y(), SectionPos.of(box.from()).z(),
                SectionPos.of(box.to()).x(), SectionPos.of(box.to()).y(), SectionPos.of(box.to()).z()).forEach(waiting.sections::add);
        waiting.begins = MinecraftServer.currentTick + QUIET_TICKS;
    }

    static void tick() {
        WAITING.entrySet().removeIf(one -> {
            ServerPlayer player = MinecraftServer.getServer().getPlayerList().getPlayer(one.getKey());
            Waiting waiting = one.getValue();
            if (player == null || player.level() != waiting.level) return true;
            if (MinecraftServer.currentTick < waiting.begins) return false;
            SiteView view = SiteSight.of(player);
            if (view == null) return true;
            int sent = 0;
            for (Iterator<SectionPos> all = waiting.sections.iterator(); all.hasNext() && sent < SECTIONS_IN_A_TICK; ) {
                if (again(player, view, all.next())) sent++;
                all.remove();
            }
            return waiting.sections.isEmpty();
        });
    }

    /** @return whether there was anything to do */
    private static boolean again(ServerPlayer player, SiteView view, SectionPos section) {
        ServerLevel level = player.level();
        if (!level.hasChunk(section.x(), section.z()) || !Paper.hasChunk(player, section.x(), section.z())) return false;
        ShortSet places = new ShortOpenHashSet();
        LevelChunkSection world = null, look = null;
        for (BlockPos pos : BlockPos.betweenClosed(section.origin(), section.origin().offset(15, 15, 15))) {
            BlockState seen = view.at(pos);
            if (seen == null || seen.hasBlockEntity()) continue;
            BlockState real = level.getBlockState(pos);
            if (!LightEngine.hasDifferentLightProperties(real, seen)) continue;
            if (look == null) {
                world = new LevelChunkSection(level.palettedContainerFactory());
                look = new LevelChunkSection(level.palettedContainerFactory());
            }
            world.setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, real, false);
            look.setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, seen, false);
            places.add(SectionPos.sectionRelativePos(pos));
        }
        if (look == null) return false;
        List<Packet<? super ClientGamePacketListener>> packets = List.of(
                new ClientboundSectionBlocksUpdatePacket(section, places, world), new ClientboundSectionBlocksUpdatePacket(section, places, look));
        Viewers.sendPast(player, packets);
        return true;
    }
}
