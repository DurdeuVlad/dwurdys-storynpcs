package com.storynpcs.lite.window;

import com.storynpcs.creator.scene.CameraPath;
import com.storynpcs.creator.scene.CameraShot;
import com.storynpcs.lite.Texts;
import com.storynpcs.network.ClientboundCutsceneLinePayload;
import com.storynpcs.network.ClientboundCutscenePayload;
import com.storynpcs.network.ClientboundDialogueOpenPayload;
import com.storynpcs.network.ClientboundFadePayload;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Color;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * One player sees a scene through its camera. Their game looks out of an item display that is only there for them
 * and flies along the path; bars and words ride on it. It believes that the player is a spectator meanwhile, which
 * takes hand, hearts and hotbar out of the picture. The server knows better, so nobody goes through a wall.
 */
final class Film {
    private static final float TICKS_PER_SECOND = 20;
    private static final int TICKS_TO_BLACK = 8;
    private static final ClientboundFadePayload BEGINNING = new ClientboundFadePayload(0, 5, 14);
    private static final ClientboundFadePayload ENDING = new ClientboundFadePayload(TICKS_TO_BLACK, 8, 14);
    /** After the camera has let go: what was black already clears up. */
    private static final ClientboundFadePayload CLEARING = new ClientboundFadePayload(0, 4, 14);
    /** How long a key is held, so that nobody skips a scene by accident. */
    private static final int TICKS_TO_SKIP = 16;
    private static final int TICKS_HINT = 100;
    /** The squares that fill up meanwhile. */
    private static final int STEPS = 8;
    /** The client flies this long from one place to the next, so that a late packet does not stop the picture. */
    private static final int GLIDE_TICKS = 2;

    private static final AttributeModifier NOBODY = new AttributeModifier(
            Identifier.fromNamespaceAndPath("storynpcs", "sees_a_scene"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    private static final Color BLACK = Color.fromARGB(0xFF000000);
    private static final Color SHADE = Color.fromARGB(0x90000000);
    private static final TextColor NAME = TextColor.color(0xFFD87F);
    /** How far before the eyes everything hangs, and half of what is seen there from top to bottom in Minecraft's normal view of 70 degrees. */
    private static final float AWAY = 0.15F;
    private static final float HALF = 0.7F * AWAY;
    /** The part of the height that each bar takes. */
    private static final float BAR = 0.11F;
    /** Bars and shades reach beyond the edge of every screen. */
    private static final float BEYOND = 12 * AWAY;
    private static final float TEXT_SIZE = 0.21F * AWAY;

    private final ServerPlayer player;
    private final ServerLevel level;
    private final ClientboundCutscenePayload scene;
    private final CameraPath path;
    private final Fades fades;
    private final Display.ItemDisplay eye;
    private final List<Pane> bars = new ArrayList<>();
    /** The text, and what is behind it. */
    private final List<Pane> words = new ArrayList<>();
    private Component shownWords = Component.empty();
    private ClientboundCutsceneLinePayload line;
    private int lineUntil;
    private int ticks;
    private int shot;
    private int held;
    private int hint;
    /** Whoever comes running and jumping into a scene does not mean to skip it. */
    private boolean isReady;
    private boolean isEnding;
    private boolean isCut;
    /** The conversation that goes on after the scene. */
    private ClientboundDialogueOpenPayload talk;

    Film(ServerPlayer player, ClientboundCutscenePayload scene, Fades fades, Film before) {
        this.player = player;
        this.level = player.level();
        this.scene = scene;
        this.path = new CameraPath(scene.shots());
        this.fades = fades;
        this.ticks = scene.passed();
        this.shot = path.shotAt(seconds());
        this.talk = before == null ? null : before.talk;
        eye = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
        glide(GLIDE_TICKS);
        if (scene.bars()) {
            float inner = HALF * (1 - 2 * BAR), middle = inner + BEYOND / 2;
            bars.add(Pane.rectangle(player, BLACK, 2 * BEYOND, BEYOND, 0, middle, AWAY));
            bars.add(Pane.rectangle(player, BLACK, 2 * BEYOND, BEYOND, 0, -middle, AWAY));
        }
        this.hint = scene.skippable() ? TICKS_HINT : 0;
        begin(before);
    }

    private double seconds() { return ticks / TICKS_PER_SECOND; }

    private void glide(int ticksLong) { ((org.bukkit.entity.Display) eye.getBukkitEntity()).setTeleportDuration(ticksLong); }

    private CameraPath.Pose pose() { return path.at(seconds(), this::eyes); }

    private CameraPath.Point eyes(String who) {
        for (int i = 0; i < scene.shots().size(); i++) {
            if (!scene.shots().get(i).lookAt().equals(who)) continue;
            Entity entity = level.getEntity(scene.targets().get(i));
            return entity == null ? null : new CameraPath.Point(entity.getX(), entity.getEyeY(), entity.getZ());
        }
        return null;
    }

    // ---- beginning and end ----

    private void begin(Film before) {
        // No window over the picture. A conversation comes back afterwards.
        if (before == null) player.closeContainer(org.bukkit.event.inventory.InventoryCloseEvent.Reason.PLUGIN);
        CameraPath.Pose at = pose();
        Vec3 place = new Vec3(at.x(), at.y(), at.z());
        List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
        packets.add(new ClientboundAddEntityPacket(eye.getId(), eye.getUUID(), at.x(), at.y(), at.z(), at.pitch(), at.yaw(),
                EntityType.ITEM_DISPLAY, 0, Vec3.ZERO, at.yaw()));
        packets.add(data());
        bars.forEach(bar -> packets.addAll(bar.appear(place)));
        packets.add(Riders.of(eye.getId(), riders()));
        packets.add(new ClientboundGameEventPacket(ClientboundGameEventPacket.CHANGE_GAME_MODE, GameType.SPECTATOR.getId()));
        packets.add(new ClientboundSetCameraPacket(eye));
        if (before != null) packets.add(before.removal());
        player.connection.send(new ClientboundBundlePacket(packets));
        showOthers(false);
        if (scene.fade()) fades.start(player, BEGINNING, eye.getId(), place, riders());
    }

    private ClientboundSetEntityDataPacket data() {
        var all = eye.getEntityData().getNonDefaultValues();
        return new ClientboundSetEntityDataPacket(eye.getId(), all == null ? List.of() : all);
    }

    private int[] riders() {
        return Stream.concat(bars.stream(), words.stream()).mapToInt(Pane::id).toArray();
    }

    private void sit() {
        player.connection.send(Riders.of(eye.getId(), IntStream.concat(IntStream.of(riders()), IntStream.of(fades.now(player))).toArray()));
    }

    private ClientboundRemoveEntitiesPacket removal() {
        return new ClientboundRemoveEntitiesPacket(IntStream.concat(IntStream.of(eye.getId()), IntStream.of(riders())).toArray());
    }

    /** Gives the player their own eyes back. */
    void end() {
        if (scene.fade()) fades.start(player, CLEARING, player.getId(), player.position());
        else fades.take(player);
        List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
        packets.add(new ClientboundSetCameraPacket(player));
        packets.add(new ClientboundGameEventPacket(ClientboundGameEventPacket.CHANGE_GAME_MODE, player.gameMode.getGameModeForPlayer().getId()));
        packets.add(new ClientboundPlayerAbilitiesPacket(player.getAbilities()));
        packets.add(removal());
        player.connection.send(new ClientboundBundlePacket(packets));
        showOthers(true);
        // Keys that were held when it began have moved the player, but only in their own game.
        if (player.isAlive() && !player.isRemoved() && player.level() == level && !player.isPassenger()) {
            player.connection.internalTeleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        }
    }

    ClientboundDialogueOpenPayload talk() { return talk; }

    void keep(ClientboundDialogueOpenPayload talk) { this.talk = talk; }

    void say(ClientboundCutsceneLinePayload said) {
        line = said;
        lineUntil = ticks + 40 + said.text().length() * 3 / 2;
    }

    // ---- while it plays ----

    /** @return false once it is over */
    boolean tick(Runnable skip) {
        if (player.level() != level || !player.isAlive()) return false;
        // Whoever was in the middle of a jump hangs in the air for the server until the end.
        player.connection.resetFlyingTicks();
        ticks++;
        if (scene.fade() && !isEnding && ticks >= scene.length() - TICKS_TO_BLACK) {
            isEnding = true;
            fades.start(player, ENDING, eye.getId(), eye.position(), riders());
        }
        if (ticks >= scene.length()) return false;
        fly();
        if (scene.skippable()) listen(skip);
        write();
        return true;
    }

    private void fly() {
        int now = path.shotAt(seconds());
        boolean cuts = now != shot && scene.shots().get(now).move() == CameraShot.Move.CUT;
        shot = now;
        if (cuts || isCut) {
            glide(cuts ? 0 : GLIDE_TICKS);
            player.connection.send(data());
        }
        isCut = cuts;
        CameraPath.Pose at = pose();
        eye.setPos(at.x(), at.y(), at.z());
        player.connection.send(new ClientboundEntityPositionSyncPacket(eye.getId(),
                new PositionMoveRotation(new Vec3(at.x(), at.y(), at.z()), Vec3.ZERO, at.yaw(), at.pitch()), false));
    }

    /** What is read above the lower bar, and over it how to skip. */
    private void write() {
        boolean isSaid = line != null && ticks < lineUntil;
        String text = isSaid ? line.text() : path.textAt(seconds());
        List<Component> lines = new ArrayList<>();
        if (hint > 0) lines.add(how());
        if (!text.isBlank()) {
            if (isSaid && !line.name().isBlank()) lines.add(Component.text(line.name(), NAME));
            lines.add(Component.text(text));
        }
        Component now = Component.join(JoinConfiguration.newlines(), lines);
        if (now.equals(shownWords)) return;
        shownWords = now;
        if (lines.isEmpty()) {
            int[] old = words.stream().mapToInt(Pane::id).toArray();
            words.clear();
            sit();
            player.connection.send(new ClientboundRemoveEntitiesPacket(old));
        } else if (words.isEmpty()) {
            float y = -HALF * (scene.bars() ? 1 - 2 * BAR : 1) + HALF * 0.06F, away = AWAY * 0.95F;
            words.add(Pane.behind(player, SHADE, TEXT_SIZE, 0, y, away));
            words.add(Pane.text(player, TEXT_SIZE, 0, y, away));
            words.forEach(pane -> pane.write(now));
            words.forEach(pane -> player.connection.send(new ClientboundBundlePacket(pane.appear(eye.position()))));
            sit();
        } else {
            words.forEach(pane -> player.connection.send(pane.write(now)));
        }
    }

    private Component how() {
        Component how = Texts.render(player, net.minecraft.network.chat.Component.translatable("hud.storynpcs.cutscene.skip",
                net.minecraft.network.chat.Component.keybind("key.jump")));
        int done = Math.min(STEPS, held * STEPS / TICKS_TO_SKIP);
        return Component.empty().color(NamedTextColor.GRAY)
                .append(held == 0 ? how : how.append(Component.text("  " + "\u25A0".repeat(done) + "\u25A1".repeat(STEPS - done))));
    }

    private void listen(Runnable skip) {
        var keys = player.getLastClientInput();
        boolean isDown = keys.jump() || keys.shift() || player.isShiftKeyDown();
        if (!isDown) isReady = true;
        held = isDown && isReady ? held + 1 : 0;
        if (held > 0) hint = TICKS_HINT;
        else if (hint > 0) hint--;
        if (held == TICKS_TO_SKIP) skip.run();
    }

    /** The bar with the ways to the other players would be the only thing left of the screen. */
    private void showOthers(boolean isShown) {
        AttributeInstance range = player.getAttribute(Attributes.WAYPOINT_RECEIVE_RANGE);
        if (range == null) return;
        if (isShown) range.removeModifier(NOBODY.id());
        else range.addOrUpdateTransientModifier(NOBODY);
    }
}
