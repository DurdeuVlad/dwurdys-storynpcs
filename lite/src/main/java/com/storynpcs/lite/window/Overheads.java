package com.storynpcs.lite.window;

import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.lite.Texts;
import com.storynpcs.lite.entity.Viewers;
import com.storynpcs.network.ClientboundNpcSpeechPayload;
import com.storynpcs.runtime.quest.QuestHudState;
import io.papermc.paper.adventure.PaperAdventure;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;
import org.bukkit.Color;
import org.bukkit.craftbukkit.scoreboard.CraftScoreboard;
import org.bukkit.entity.TextDisplay;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.stream.IntStream;

/**
 * Speech bubbles and quest marks above NPCs, and titles above players. Each player sees their own, so they are text displays
 * that exist only on the client, riding on whom they belong to. A client does not draw the name of somebody who is ridden, so
 * the name plate rides along.
 */
final class Overheads {
    private static final int LOOK_EVERY_TICKS = 5;
    private static final int WRAP_WIDTH = 150;
    private static final Color PAPER = Color.fromARGB(0xF0F7F3E8);
    /** What is behind a name in Minecraft itself. */
    private static final Color PLATE = Color.fromARGB(0x40000000);
    private static final TextColor INK = TextColor.color(0x2A231A);
    private static final float ABOVE_NAME = 0.75F;
    private static final float NAME_HEIGHT = 0.25F;
    private static final float LINE_HEIGHT = 0.25F;
    private static final float MARK_SIZE = 2.5F;
    private static final float BUBBLE_SIZE = 0.8F;
    /** From this near on a client shows the score below a name. */
    private static final double SCORE_IN_SIGHT = 10;

    private record Bubble(String text, long until) {}

    /** What stands over somebody for one player. */
    private record Sign(Component text, Color behind, float size, float height) {
        static Sign bubble(String text, float height) {
            return new Sign(Component.text(text, INK), PAPER, BUBBLE_SIZE, height);
        }

        static Sign mark(String glyph, int color, float height) {
            return new Sign(Component.text(glyph, TextColor.color(color), TextDecoration.BOLD), Color.fromARGB(0), MARK_SIZE, height);
        }

        static Sign plate(List<Component> lines) {
            return new Sign(Component.join(JoinConfiguration.newlines(), lines), PLATE, 1, NAME_HEIGHT);
        }
    }

    private record Title(String text, int color) {}

    private record Shown(int[] ids, List<Sign> signs, long body) {}

    private static final class Seen {
        QuestHudState.Marks marks = QuestHudState.Marks.NONE;
        final Map<Integer, Bubble> bubbles = new HashMap<>();
        final Map<Integer, Shown> signs = new HashMap<>();
        final Seats seats = new Seats();
        /** The titles of other players, and those that the client shows, by player. */
        final Map<UUID, Title> titles = new HashMap<>();
        final Map<UUID, Shown> titleSigns = new HashMap<>();
    }

    private final Map<ServerPlayer, Seen> players = new WeakHashMap<>();

    private Seen seen(ServerPlayer player) { return players.computeIfAbsent(player, p -> new Seen()); }

    void marks(ServerPlayer player, QuestHudState.Marks marks) { seen(player).marks = marks; }

    void say(ServerPlayer player, ClientboundNpcSpeechPayload line) {
        seen(player).bubbles.put(line.entityId(), new Bubble(line.text(), player.level().getGameTime() + line.ticks()));
    }

    /** @param text what the other player wears, blank for nothing */
    void title(ServerPlayer player, UUID other, String text, int color) {
        if (text.isBlank()) seen(player).titles.remove(other);
        else seen(player).titles.put(other, new Title(text, color));
    }

    /** What rode on somebody would stay in the air where the client lost them. */
    void lostSight(ServerPlayer player, UUID other) {
        Seen seen = seen(player);
        seen.titles.remove(other);
        Shown shown = seen.titleSigns.remove(other);
        if (shown != null) take(player, shown);
    }

    private static void take(ServerPlayer player, Shown shown) {
        player.connection.send(new ClientboundRemoveEntitiesPacket(shown.ids()));
    }

    /** After a death or in another world the client has forgotten every entity. */
    void forget(ServerPlayer player) {
        seen(player).signs.clear();
        seen(player).titleSigns.clear();
        seen(player).seats.clear();
    }

    /** Brings what a player sees up to date. */
    void tick(ServerPlayer player, int tick) {
        if ((tick + player.getId()) % LOOK_EVERY_TICKS != 0) return;
        Seen seen = seen(player);
        Map<Integer, StoryNpcEntity> near = new HashMap<>();
        for (StoryNpcEntity npc : Viewers.near(player)) near.put(npc.getId(), npc);
        seen.seats.tick(player, near);

        for (Iterator<Map.Entry<Integer, Shown>> all = seen.signs.entrySet().iterator(); all.hasNext(); ) {
            var old = all.next();
            StoryNpcEntity npc = near.get(old.getKey());
            if (npc == null || Viewers.body(npc) != old.getValue().body()
                    || !old.getValue().signs().equals(signs(npc, seen, player))) {
                take(player, old.getValue());
                all.remove();
            }
        }
        for (StoryNpcEntity npc : near.values()) {
            List<Sign> signs = seen.signs.containsKey(npc.getId()) ? List.of() : signs(npc, seen, player);
            if (!signs.isEmpty()) seen.signs.put(npc.getId(), new Shown(put(player, npc, signs), signs, Viewers.body(npc)));
        }
        long now = player.level().getGameTime();
        seen.bubbles.values().removeIf(bubble -> bubble.until() <= now);
        titles(player, seen);
    }

    private static void titles(ServerPlayer player, Seen seen) {
        seen.titleSigns.entrySet().removeIf(old -> {
            ServerPlayer other = wearer(player, old.getKey());
            Title title = seen.titles.get(old.getKey());
            if (other != null && title != null && other.getId() == old.getValue().body()
                    && old.getValue().signs().equals(signs(player, other, title))) return false;
            take(player, old.getValue());
            return true;
        });
        seen.titles.forEach((id, title) -> {
            ServerPlayer other = seen.titleSigns.containsKey(id) ? null : wearer(player, id);
            if (other == null) return;
            List<Sign> signs = signs(player, other, title);
            seen.titleSigns.put(id, new Shown(put(player, other, signs), signs, other.getId()));
        });
    }

    /** The title above the name, and below it the score that the server shows there. */
    private static List<Sign> signs(ServerPlayer player, ServerPlayer other, Title title) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.text(title.text(), TextColor.color(title.color())));
        lines.add(PaperAdventure.asAdventure(PlayerTeam.formatNameForTeam(other.getTeam(), other.getName())));
        Scoreboard scores = ((CraftScoreboard) player.getBukkitEntity().getScoreboard()).getHandle();
        Objective below = scores.getDisplayObjective(DisplaySlot.BELOW_NAME);
        if (below != null && player.distanceToSqr(other) < SCORE_IN_SIGHT * SCORE_IN_SIGHT) {
            var score = ReadOnlyScoreInfo.safeFormatValue(scores.getPlayerScoreInfo(other, below),
                    below.numberFormatOrDefault(StyledFormat.NO_STYLE));
            lines.add(PaperAdventure.asAdventure(score.append(CommonComponents.SPACE).append(below.getDisplayName())));
        }
        return List.of(Sign.plate(lines));
    }

    /** The other player, unless their name is hidden too: a title must not give away who hides. */
    private static ServerPlayer wearer(ServerPlayer player, UUID id) {
        ServerPlayer other = player.level().getServer().getPlayerList().getPlayer(id);
        if (other == null || other.level() != player.level() || other.isInvisible() || other.isShiftKeyDown() || other.isSpectator()
                || !Viewers.sees(player, other)) return null;
        Team team = other.getTeam();
        boolean isShown = team == null || switch (team.getNameTagVisibility()) {
            case ALWAYS -> true;
            case NEVER -> false;
            case HIDE_FOR_OTHER_TEAMS -> team.isAlliedTo(player.getTeam());
            case HIDE_FOR_OWN_TEAM -> !team.isAlliedTo(player.getTeam());
        };
        return isShown ? other : null;
    }

    /** Nothing where the client's own name plate is enough. */
    private static List<Sign> signs(StoryNpcEntity npc, Seen seen, ServerPlayer player) {
        List<Component> plate = Viewers.plate(npc).stream().map(PaperAdventure::asAdventure).toList();
        Sign sign = sign(npc, seen, player, ABOVE_NAME + Math.max(0, plate.size() - 1) * LINE_HEIGHT);
        if (sign == null) return List.of();
        return plate.isEmpty() ? List.of(sign) : List.of(Sign.plate(plate), sign);
    }

    private static Sign sign(StoryNpcEntity npc, Seen seen, ServerPlayer player, float height) {
        NpcDefinition definition = npc.getDefinition().orElse(null);
        if (definition == null) return null;
        Bubble bubble = seen.bubbles.get(npc.getId());
        if (bubble != null && bubble.until() > player.level().getGameTime()) return Sign.bubble(bubble.text(), height);
        if (seen.marks.turnIns().contains(definition.getId().toString())) {
            return Sign.mark("?", NamedTextColor.YELLOW.value(), height);
        }
        return definition.getEffectiveMarks().stream()
                .filter(mark -> mark.isAvailable() && !mark.displayGlyph().isEmpty())
                .filter(mark -> mark.getQuest() == null || !seen.marks.closedQuests().contains(mark.getQuest().toString()))
                .findFirst().map(mark -> Sign.mark(mark.displayGlyph(), mark.getColor() & 0xFFFFFF, height)).orElse(null);
    }

    /** @return the numbers under which the client knows the signs */
    private static int[] put(ServerPlayer player, LivingEntity on, List<Sign> signs) {
        int[] ids = signs.stream().mapToInt(sign -> put(player, on, sign)).toArray();
        int[] riders = IntStream.concat(on.getPassengers().stream().mapToInt(Entity::getId), Arrays.stream(ids)).toArray();
        player.connection.send(Riders.of(on.getId(), riders));
        return ids;
    }

    private static int put(ServerPlayer player, LivingEntity on, Sign sign) {
        Display.TextDisplay display = new Display.TextDisplay(EntityType.TEXT_DISPLAY, on.level());
        var side = (TextDisplay) display.getBukkitEntity();
        side.text(sign.text());
        side.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
        side.setLineWidth(sign.behind() == PLATE ? Integer.MAX_VALUE : WRAP_WIDTH);
        side.setBackgroundColor(sign.behind());
        side.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
        side.setTransformation(new org.bukkit.util.Transformation(new Vector3f(0, sign.height(), 0),
                new Quaternionf(), new Vector3f(sign.size()), new Quaternionf()));

        int id = display.getId();
        player.connection.send(new ClientboundAddEntityPacket(id, display.getUUID(), on.getX(),
                on.getY() + on.getBbHeight(), on.getZ(), 0, 0, EntityType.TEXT_DISPLAY, 0, Vec3.ZERO, 0));
        player.connection.send(new ClientboundSetEntityDataPacket(id, display.getEntityData().getNonDefaultValues()));
        return id;
    }
}
