package com.storynpcs.lite.window;

import net.kyori.adventure.text.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Color;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * Something that hangs right in front of the eyes of one player: a black bar, a line of text, or a black that covers
 * everything. Minecraft lets a server draw nothing on the screen itself, but a text display that turns to whoever
 * looks at it, closer to the eyes than any block can come, looks the same.
 */
final class Pane {
    /** Where a text display with one space, one large, has its corners. */
    private static final float SPACE_WIDTH = 0.125F;
    private static final float SPACE_LEFT = -0.4F * SPACE_WIDTH;
    private static final float LINE_HEIGHT = 0.25F;
    private static final int LINE_WIDTH = 340;
    private static final Color CLEAR = Color.fromARGB(0);
    private static final float FARTHER = 1.02F;
    /** Fainter than what the game still draws, but not so faint that it takes it for a mistake and draws all of it. */
    private static final byte UNSEEN = 12;

    private final Display.TextDisplay display;
    private final TextDisplay side;

    private Pane(ServerPlayer player, float away) {
        display = new Display.TextDisplay(EntityType.TEXT_DISPLAY, player.level());
        side = (TextDisplay) display.getBukkitEntity();
        side.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
        side.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
        side.setLineWidth(LINE_WIDTH);
        side.setViewRange(1000);
        place(1, 1, 0, 0, away);
    }

    /** A rectangle of one color. Its middle is so far from the middle of the view, where it is {@code away}. */
    static Pane rectangle(ServerPlayer player, Color color, float width, float height, float x, float y, float away) {
        Pane pane = new Pane(player, away);
        pane.side.text(Component.text(" "));
        pane.side.setBackgroundColor(color);
        float wide = width / SPACE_WIDTH, high = height / LINE_HEIGHT;
        pane.place(wide, high, x - wide * (SPACE_LEFT + SPACE_WIDTH / 2), y - height / 2, away);
        return pane;
    }

    /** @param y where the lowest line ends */
    static Pane text(ServerPlayer player, float size, float x, float y, float away) {
        Pane pane = new Pane(player, away);
        pane.side.setBackgroundColor(CLEAR);
        pane.place(size, size, x, y, away);
        return pane;
    }

    /**
     * What is behind such a text, a little farther away: letters this small flicker on a ground of their own. It has
     * the same text, which nobody sees, so it is always as large.
     */
    static Pane behind(ServerPlayer player, Color color, float size, float x, float y, float away) {
        Pane pane = text(player, size * FARTHER, x * FARTHER, y * FARTHER, away * FARTHER);
        pane.side.setBackgroundColor(color);
        pane.side.setTextOpacity(UNSEEN);
        return pane;
    }

    ClientboundSetEntityDataPacket write(Component text) {
        side.text(text);
        return new ClientboundSetEntityDataPacket(id(), all());
    }

    private void place(float wide, float high, float x, float y, float away) {
        side.setTransformation(new Transformation(new Vector3f(x, y, -away), new Quaternionf(),
                new Vector3f(wide, high, 1), new Quaternionf()));
    }

    int id() { return display.getId(); }

    List<Packet<? super ClientGamePacketListener>> appear(Vec3 at) {
        return List.of(new ClientboundAddEntityPacket(id(), display.getUUID(), at.x, at.y, at.z, 0, 0, EntityType.TEXT_DISPLAY, 0, Vec3.ZERO, 0),
                new ClientboundSetEntityDataPacket(id(), all()));
    }

    private List<SynchedEntityData.DataValue<?>> all() { return display.getEntityData().getNonDefaultValues(); }

    /** Goes over to another color within so many ticks. */
    ClientboundSetEntityDataPacket turn(Color color, int ticks) {
        side.setBackgroundColor(color);
        side.setInterpolationDelay(0);
        side.setInterpolationDuration(ticks);
        return new ClientboundSetEntityDataPacket(id(), all());
    }
}
