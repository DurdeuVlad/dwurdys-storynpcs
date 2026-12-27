package com.storynpcs.client.title;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.StoryNpcs;
import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.network.ClientboundTitlePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.renderstate.AvatarRenderStateModifier;
import net.neoforged.neoforge.client.renderstate.RegisterRenderStateModifiersEvent;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Draws the title of a player as a smaller line above the name over their head. */
public final class TitlePlates {

    private static final double MAX_DISTANCE_SQUARED = 64.0 * 64.0;
    /** One pixel of the name, in blocks. */
    private static final float NAME_PIXEL = 0.025F;
    private static final float SIZE = 0.75F;
    /** One line of a floating text, in blocks. */
    private static final double TEXT_HEIGHT = 0.275;

    private static final Map<UUID, Component> TITLES = new HashMap<>();

    private TitlePlates() {}

    public static void set(ClientboundTitlePayload payload) {
        if (payload.text().isEmpty()) TITLES.remove(payload.player());
        else TITLES.put(payload.player(), Component.literal(payload.text()).withColor(payload.color()));
    }

    public static void clear() { TITLES.clear(); }

    /**
     * What a player's picture carries for its title in one frame.
     *
     * @param aboveReplaced where the title stands when the game does not draw the name, or null for nowhere
     */
    private record Plate(Component title, @Nullable Vec3 aboveReplaced) {}

    private static final ContextKey<Plate> PLATE =
            new ContextKey<>(Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, "title"));

    /** Notes the title while the game looks at the player; {@code AvatarNameMixin} has it drawn. */
    public static void register(RegisterRenderStateModifiersEvent event) {
        event.registerAvatarEntityModifier(new AvatarRenderStateModifier() {
            @Override
            public <T extends Avatar & ClientAvatarEntity> void accept(T avatar, AvatarRenderState state) {
                Component title = avatar instanceof Player player ? titleOf(player, state) : null;
                if (title != null) {
                    state.setRenderData(PLATE, new Plate(title, aboveReplacedName((Player) avatar, state.partialTick)));
                }
            }
        });
    }

    /**
     * Called right after the game drew the name, with everything still in place for that.
     *
     * @param offset how many pixels the name was moved down
     */
    public static void submit(EntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                              CameraRenderState camera, int offset) {
        Plate plate = state.getRenderData(PLATE);
        if (plate == null || state.nameTagAttachment == null) return;
        submit(plate.title(), state, pose, collector, camera, state.nameTagAttachment.add(0, 0.5 - offset * NAME_PIXEL, 0));
    }

    /**
     * Called when the game did not draw the name. Server mods that write a prefix over the head hide the real name
     * and let a floating text follow the player. The title belongs above that text. A name that is hidden and not
     * replaced stays hidden, and so does the title.
     */
    public static void submitWithoutName(EntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                         CameraRenderState camera) {
        Plate plate = state.getRenderData(PLATE);
        if (plate == null || plate.aboveReplaced() == null) return;
        submit(plate.title(), state, pose, collector, camera, plate.aboveReplaced());
    }

    private static @Nullable Vec3 aboveReplacedName(Player player, float partialTick) {
        if (player == Minecraft.getInstance().getCameraEntity()) return null;
        var above = new AABB(player.position(), player.position())
                .inflate(0.6, 0, 0.6).move(0, player.getBbHeight() - 0.6, 0).expandTowards(0, 2, 0);
        Entity best = null;
        for (Entity one : player.level().getEntities(player, above, one -> isNameOf(player, one))) {
            if (best == null || one.getY() > best.getY()) best = one;
        }
        if (best == null) return null;
        double top;
        if (best instanceof Display.TextDisplay display) {
            top = TEXT_HEIGHT * writtenOn(display).lines().count();
        } else {
            var tag = best.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, 0);
            top = tag == null ? 0.5 : tag.y + 0.5;
        }
        return best.getPosition(partialTick).subtract(player.getPosition(partialTick)).add(0, top, 0);
    }

    private static @Nullable Component titleOf(Player player, AvatarRenderState state) {
        Component title = TITLES.get(player.getUUID());
        if (title == null || !StoryNpcsClientConfig.SHOW_TITLES.get()) return null;
        return state.distanceToCameraSq > MAX_DISTANCE_SQUARED ? null : title;
    }

    private static boolean isNameOf(Player player, Entity one) {
        String text = one instanceof Display.TextDisplay display ? writtenOn(display)
                : one instanceof ArmorStand && one.isInvisible() && one.isCustomNameVisible() ? one.getName().getString() : "";
        if (text.isBlank()) return false;
        if (one.getVehicle() == player || text.contains(player.getGameProfile().name())) return true;
        // A nickname: the player list then has it too.
        var connection = Minecraft.getInstance().getConnection();
        var row = connection == null ? null : connection.getPlayerInfo(player.getUUID());
        return row != null && row.getTabListDisplayName() != null && row.getTabListDisplayName().getString().contains(text);
    }

    private static String writtenOn(Display.TextDisplay display) {
        var state = display.textRenderState();
        return state == null ? "" : state.text().getString();
    }

    /** Draws the title so that it stands right above a line of text whose upper edge is at the given place. */
    private static void submit(Component title, EntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                               CameraRenderState camera, Vec3 top) {
        int lineHeight = Minecraft.getInstance().font.lineHeight;
        pose.pushPose();
        pose.translate(top.x, top.y + (lineHeight * SIZE + 2) * NAME_PIXEL, top.z);
        pose.scale(SIZE, SIZE, SIZE);
        // The game draws names half a block above the place it is given.
        collector.submitNameTag(pose, new Vec3(0, -0.5, 0), 0, title, !state.isDiscrete, state.lightCoords,
                state.distanceToCameraSq, camera);
        pose.popPose();
    }
}
