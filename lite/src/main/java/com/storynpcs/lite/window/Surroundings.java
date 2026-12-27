package com.storynpcs.lite.window;

import com.storynpcs.client.NpcMusic;
import com.storynpcs.domain.boss.BossShape;
import com.storynpcs.domain.boss.MarkGeometry;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.item.RegionWandItem;
import com.storynpcs.lite.Texts;
import com.storynpcs.network.ClientboundBossWarningPayload;
import com.storynpcs.network.ClientboundRegionNamePayload;
import com.storynpcs.network.ClientboundRegionShapesPayload.Shape;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.title.Title;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * What a player sees and hears of the place around them: where the attack of a boss will land, the
 * edges of regions, the name of a region and the music. Dust stands for what the mod paints.
 */
final class Surroundings {
    private static final int MARK_TICKS = 4;
    private static final double MARK_STEP = 0.6;
    private static final double ROCK_HEIGHT = 7;
    private static final int OUTLINE_TICKS = 10;
    private static final int OUTLINE_REACH = 24;
    private static final int WAND_COLOR = 0xFFFFFF;

    private record Point(double x, double y, double z) {}

    private record Warning(List<Point> edge, List<Point> middles, int color, ClientboundBossWarningPayload attack, long until) {}

    private static final class Seen {
        /** By boss: it has one attack at a time. */
        final Map<Integer, Warning> warnings = new HashMap<>();
        List<Shape> regions = List.of();
        final Map<NpcMusic.Slot, String> music = new EnumMap<>(NpcMusic.Slot.class);
        String playing = "";
    }

    private final Map<ServerPlayer, Seen> players = new WeakHashMap<>();

    private Seen seen(ServerPlayer player) { return players.computeIfAbsent(player, one -> new Seen()); }

    void tick(ServerPlayer player, int tick) {
        Seen seen = players.get(player);
        if (seen == null) return;
        long now = player.level().getGameTime();
        seen.warnings.values().removeIf(warning -> warning.until() <= now);
        if (tick % MARK_TICKS == 0) {
            for (Warning warning : seen.warnings.values()) {
                var dust = new DustParticleOptions(warning.color(), 1.5F);
                for (Point point : warning.edge()) show(player, dust, point);
                if (warning.attack().rock().isAir()) continue;
                var rock = new BlockParticleOption(ParticleTypes.FALLING_DUST, warning.attack().rock());
                for (Point point : warning.middles()) {
                    show(player, rock, new Point(point.x(), point.y() + ROCK_HEIGHT, point.z()));
                }
            }
        }
        if (tick % OUTLINE_TICKS == 0) outlines(player, seen);
    }

    private static void show(ServerPlayer player, ParticleOptions what, Point where) {
        player.level().sendParticles(player, what, true, true, where.x(), where.y(), where.z(), 1, 0, 0, 0, 0);
    }

    // ---- attacks of a boss ----

    void warn(ServerPlayer player, ClientboundBossWarningPayload attack) {
        if (attack.marks().isEmpty()) {
            seen(player).warnings.remove(attack.bossId());
            return;
        }
        List<Point> edge = new ArrayList<>();
        List<Point> middles = new ArrayList<>();
        for (BossShape mark : attack.marks()) {
            middles.add(onGround(player.level(), mark, 0, 0));
            for (double[] polygon : MarkGeometry.polygons(mark)) {
                for (int i = 0; i < polygon.length; i += 2) {
                    int next = (i + 2) % polygon.length;
                    double dx = polygon[next] - polygon[i];
                    double dz = polygon[next + 1] - polygon[i + 1];
                    int steps = Math.max(1, (int) Math.ceil(Math.hypot(dx, dz) / MARK_STEP));
                    for (int step = 0; step < steps; step++) {
                        edge.add(onGround(player.level(), mark, polygon[i] + dx * step / steps,
                                polygon[i + 1] + dz * step / steps));
                    }
                }
            }
        }
        seen(player).warnings.put(attack.bossId(), new Warning(edge, middles, attack.color() & 0xFFFFFF, attack,
                player.level().getGameTime() + Math.max(1, attack.ticks())));
    }

    /** On top of the ground there, so that the edge can be seen on slopes and stairs. */
    private static Point onGround(Level level, BossShape mark, double dx, double dz) {
        double x = mark.x() + dx;
        double z = mark.z() + dz;
        for (int y = (int) Math.floor(mark.y() + BossShape.UP); y >= mark.y() - BossShape.DOWN - 1; y--) {
            BlockPos pos = BlockPos.containing(x, y, z);
            var shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (!shape.isEmpty()) return new Point(x, y + shape.max(net.minecraft.core.Direction.Axis.Y) + 0.1, z);
        }
        return new Point(x, mark.y() + 0.1, z);
    }

    // ---- regions ----

    /** For authors with the region wand in hand. */
    void outline(ServerPlayer player, List<Shape> regions) { seen(player).regions = regions; }

    private static void outlines(ServerPlayer player, Seen seen) {
        var wand = RegionWandItem.held(player);
        if (wand.isEmpty()) return;
        for (Shape region : seen.regions) outline(player, region.area(), region.color());
        RegionWandItem.mark(wand)
                .filter(mark -> mark.dimension().equals(player.level().dimension().identifier().toString()))
                .ifPresent(mark -> outline(player, mark.area().orElseGet(() -> mark.to(mark.first())), WAND_COLOR));
    }

    /** The edge at the height of the player, or the nearest height that the area has. */
    private static void outline(ServerPlayer player, RegionArea area, int color) {
        var dust = new DustParticleOptions(color & 0xFFFFFF, 1.5F);
        double y = Math.clamp(player.getY() + 0.5, area.y1(), Math.max(area.y1(), area.y2() + 1.0));
        int west = (int) Math.floor(Math.max(area.x1(), player.getX() - OUTLINE_REACH));
        int east = (int) Math.ceil(Math.min(area.x2() + 1, player.getX() + OUTLINE_REACH));
        int north = (int) Math.floor(Math.max(area.z1(), player.getZ() - OUTLINE_REACH));
        int south = (int) Math.ceil(Math.min(area.z2() + 1, player.getZ() + OUTLINE_REACH));
        for (int z : new int[] {area.z1(), area.z2() + 1}) {
            if (Math.abs(z - player.getZ()) > OUTLINE_REACH) continue;
            for (int x = west; x <= east; x++) show(player, dust, new Point(x, y, z));
        }
        for (int x : new int[] {area.x1(), area.x2() + 1}) {
            if (Math.abs(x - player.getX()) > OUTLINE_REACH) continue;
            for (int z = north; z <= south; z++) show(player, dust, new Point(x, y, z));
        }
    }

    static void enter(ServerPlayer player, ClientboundRegionNamePayload region) {
        Component below = Component.text(region.subtitle());
        if (region.minLevel() > 0) {
            var levels = region.minLevel() == region.maxLevel()
                    ? net.minecraft.network.chat.Component.translatable("hud.storynpcs.region.level", region.minLevel())
                    : net.minecraft.network.chat.Component.translatable("hud.storynpcs.region.levels", region.minLevel(), region.maxLevel());
            below = (region.subtitle().isBlank() ? below : below.append(Component.text(" - ")))
                    .append(Texts.render(player, levels));
        }
        var bukkit = player.getBukkitEntity();
        bukkit.showTitle(Title.title(Component.text(region.name(), TextColor.color(region.color() & 0xFFFFFF)), below));
        if (region.found()) {
            bukkit.sendActionBar(Texts.render(player, region.foundXp() > 0
                    ? net.minecraft.network.chat.Component.translatable("hud.storynpcs.region.found_xp", region.foundXp())
                    : net.minecraft.network.chat.Component.translatable("hud.storynpcs.region.found")).color(NamedTextColor.AQUA));
        }
    }

    // ---- music ----

    /** The music of a fight goes before that of the region. A track plays once: only a client knows when it ends. */
    void music(ServerPlayer player, NpcMusic.Slot slot, String sound) {
        Seen seen = seen(player);
        seen.music.put(slot, sound == null ? "" : sound);
        String region = seen.music.getOrDefault(NpcMusic.Slot.REGION, "");
        String wanted = seen.music.getOrDefault(NpcMusic.Slot.FIGHT, "");
        if (wanted.isBlank()) wanted = region;
        if (wanted.equals(seen.playing)) return;
        Identifier before = Identifier.tryParse(seen.playing);
        if (!seen.playing.isBlank() && before != null) {
            player.connection.send(new ClientboundStopSoundPacket(before, SoundSource.RECORDS));
        }
        seen.playing = wanted;
        Identifier next = Identifier.tryParse(wanted);
        if (wanted.isBlank() || next == null) return;
        player.connection.send(new ClientboundStopSoundPacket(null, SoundSource.MUSIC));
        player.connection.send(new ClientboundSoundEntityPacket(Holder.direct(SoundEvent.createVariableRangeEvent(next)),
                SoundSource.RECORDS, player, 1, 1, player.getRandom().nextLong()));
    }
}
