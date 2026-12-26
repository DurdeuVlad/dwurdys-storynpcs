package com.storynpcs.lite.window;

import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.lite.Texts;
import com.storynpcs.lite.entity.Viewers;
import com.storynpcs.network.ClientboundNpcSpeechPayload;
import com.storynpcs.runtime.quest.QuestHudState;
import io.netty.buffer.Unpooled;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Color;
import org.bukkit.entity.TextDisplay;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Speech bubbles and quest marks above NPCs. Each player sees their own, so they are text displays
 * that exist only on the client, riding on the NPC to stay with it.
 */
final class Overheads {
    private static final int LOOK_EVERY_TICKS = 5;
    private static final int WRAP_WIDTH = 150;
    private static final Color PAPER = Color.fromARGB(0xF0F7F3E8);
    private static final TextColor INK = TextColor.color(0x2A231A);
    private static final float ABOVE_NAME = 0.75F;
    private static final float TITLE_HEIGHT = 0.28F;
    private static final float MARK_SIZE = 2.5F;

    private record Bubble(String text, long until) {}

    /** What stands over one NPC for one player; {@code bubble} is false for a mark. */
    private record Sign(String text, int color, boolean bubble, float height) {}

    private record Shown(int id, Sign sign, long body) {}

    private static final class Seen {
        QuestHudState.Marks marks = QuestHudState.Marks.NONE;
        final Map<Integer, Bubble> bubbles = new HashMap<>();
        final Map<Integer, Shown> signs = new HashMap<>();
    }

    private final Map<ServerPlayer, Seen> players = new WeakHashMap<>();

    private Seen seen(ServerPlayer player) { return players.computeIfAbsent(player, p -> new Seen()); }

    void marks(ServerPlayer player, QuestHudState.Marks marks) { seen(player).marks = marks; }

    void say(ServerPlayer player, ClientboundNpcSpeechPayload line) {
        seen(player).bubbles.put(line.entityId(), new Bubble(line.text(), player.level().getGameTime() + line.ticks()));
    }

    /** After a death or in another world the client has forgotten every entity. */
    void forget(ServerPlayer player) { seen(player).signs.clear(); }

    /** Brings what a player sees up to date. */
    void tick(ServerPlayer player, int tick) {
        if ((tick + player.getId()) % LOOK_EVERY_TICKS != 0) return;
        Seen seen = seen(player);
        Map<Integer, StoryNpcEntity> near = new HashMap<>();
        for (StoryNpcEntity npc : Viewers.near(player)) near.put(npc.getId(), npc);

        for (Iterator<Map.Entry<Integer, Shown>> all = seen.signs.entrySet().iterator(); all.hasNext(); ) {
            var old = all.next();
            StoryNpcEntity npc = near.get(old.getKey());
            if (npc == null || Viewers.body(npc) != old.getValue().body()
                    || !old.getValue().sign().equals(sign(npc, seen, player))) {
                player.connection.send(new ClientboundRemoveEntitiesPacket(old.getValue().id()));
                all.remove();
            }
        }
        for (StoryNpcEntity npc : near.values()) {
            Sign sign = seen.signs.containsKey(npc.getId()) ? null : sign(npc, seen, player);
            if (sign != null) seen.signs.put(npc.getId(), new Shown(put(player, npc, sign), sign, Viewers.body(npc)));
        }
        long now = player.level().getGameTime();
        seen.bubbles.values().removeIf(bubble -> bubble.until() <= now);
    }

    private static Sign sign(StoryNpcEntity npc, Seen seen, ServerPlayer player) {
        NpcDefinition definition = npc.getDefinition().orElse(null);
        if (definition == null) return null;
        String title = definition.getDisplay().getTitle();
        float height = ABOVE_NAME + (title == null || title.isBlank() ? 0 : TITLE_HEIGHT);
        Bubble bubble = seen.bubbles.get(npc.getId());
        if (bubble != null && bubble.until() > player.level().getGameTime()) return new Sign(bubble.text(), 0, true, height);
        if (seen.marks.turnIns().contains(definition.getId().toString())) {
            return new Sign("?", NamedTextColor.YELLOW.value(), false, height);
        }
        return definition.getEffectiveMarks().stream()
                .filter(mark -> mark.isAvailable() && !mark.displayGlyph().isEmpty())
                .filter(mark -> mark.getQuest() == null || !seen.marks.closedQuests().contains(mark.getQuest().toString()))
                .findFirst().map(mark -> new Sign(mark.displayGlyph(), mark.getColor() & 0xFFFFFF, false, height)).orElse(null);
    }

    /** @return the number under which the client knows the sign */
    private static int put(ServerPlayer player, StoryNpcEntity npc, Sign sign) {
        Display.TextDisplay display = new Display.TextDisplay(EntityType.TEXT_DISPLAY, npc.level());
        var side = (TextDisplay) display.getBukkitEntity();
        var text = net.kyori.adventure.text.Component.text(sign.text());
        side.text(sign.bubble() ? text.color(INK)
                : text.color(TextColor.color(sign.color())).decorate(TextDecoration.BOLD));
        side.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
        side.setLineWidth(WRAP_WIDTH);
        side.setBackgroundColor(sign.bubble() ? PAPER : Color.fromARGB(0));
        side.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
        float size = sign.bubble() ? 0.8F : MARK_SIZE;
        side.setTransformation(new org.bukkit.util.Transformation(new Vector3f(0, sign.height(), 0),
                new Quaternionf(), new Vector3f(size), new Quaternionf()));

        int id = display.getId();
        player.connection.send(new ClientboundAddEntityPacket(id, display.getUUID(), npc.getX(),
                npc.getY() + npc.getBbHeight(), npc.getZ(), 0, 0, EntityType.TEXT_DISPLAY, 0, Vec3.ZERO, 0));
        player.connection.send(new ClientboundSetEntityDataPacket(id, display.getEntityData().getNonDefaultValues()));
        var riders = new FriendlyByteBuf(Unpooled.buffer());
        riders.writeVarInt(npc.getId());
        int[] real = npc.getPassengers().stream().mapToInt(net.minecraft.world.entity.Entity::getId).toArray();
        int[] all = java.util.Arrays.copyOf(real, real.length + 1);
        all[real.length] = id;
        riders.writeVarIntArray(all);
        player.connection.send(ClientboundSetPassengersPacket.STREAM_CODEC.decode(riders));
        return id;
    }
}
