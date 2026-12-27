package com.storynpcs.client.title;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.network.ClientboundTitlePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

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
    /** Like the name when something is in the way, or when the player sneaks. */
    private static final int FAINT = 0x20000000;

    private static final Map<UUID, Component> TITLES = new HashMap<>();

    private TitlePlates() {}

    public static void set(ClientboundTitlePayload payload) {
        if (payload.text().isEmpty()) TITLES.remove(payload.player());
        else TITLES.put(payload.player(), Component.literal(payload.text()).withColor(payload.color()));
    }

    public static void clear() { TITLES.clear(); }

    /** Called right after the game drew the name, with everything still in place for that. */
    public static void draw(Player player, PoseStack pose, MultiBufferSource buffer, int light, float partialTick) {
        Component title = titleOf(player);
        if (title == null) return;
        var head = player.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, player.getViewYRot(partialTick));
        if (head != null) draw(title, player, pose, buffer, light, head.add(0, 0.5, 0));
    }

    /**
     * Called when the game did not draw the name. Server mods that write a prefix over the head hide the real name
     * and let a floating text follow the player. The title belongs above that text. A name that is hidden and not
     * replaced stays hidden, and so does the title.
     */
    public static void drawAboveReplacedName(Player player, PoseStack pose, MultiBufferSource buffer, int light,
                                             float partialTick) {
        if (player == Minecraft.getInstance().getCameraEntity()) return;
        Component title = titleOf(player);
        if (title == null) return;
        var above = new AABB(player.position(), player.position())
                .inflate(0.6, 0, 0.6).move(0, player.getBbHeight() - 0.6, 0).expandTowards(0, 2, 0);
        Entity best = null;
        for (Entity one : player.level().getEntities(player, above, one -> isNameOf(player, one))) {
            if (best == null || one.getY() > best.getY()) best = one;
        }
        if (best == null) return;
        double top;
        if (best instanceof Display.TextDisplay display) {
            top = TEXT_HEIGHT * writtenOn(display).lines().count();
        } else {
            var tag = best.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, 0);
            top = tag == null ? 0.5 : tag.y + 0.5;
        }
        var place = best.getPosition(partialTick).subtract(player.getPosition(partialTick)).add(0, top, 0);
        draw(title, player, pose, buffer, light, place);
    }

    private static Component titleOf(Player player) {
        Component title = TITLES.get(player.getUUID());
        if (title == null || !StoryNpcsClientConfig.SHOW_TITLES.get()) return null;
        return Minecraft.getInstance().getEntityRenderDispatcher().distanceToSqr(player) > MAX_DISTANCE_SQUARED ? null : title;
    }

    private static boolean isNameOf(Player player, Entity one) {
        String text = one instanceof Display.TextDisplay display ? writtenOn(display)
                : one instanceof ArmorStand && one.isInvisible() && one.isCustomNameVisible() ? one.getName().getString() : "";
        if (text.isBlank()) return false;
        if (one.getVehicle() == player || text.contains(player.getGameProfile().getName())) return true;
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
    private static void draw(Component title, Player player, PoseStack pose, MultiBufferSource buffer, int light, Vec3 top) {
        Minecraft game = Minecraft.getInstance();
        Font font = game.font;
        float scale = NAME_PIXEL * SIZE;
        boolean open = !player.isDiscrete();
        int shade = (int) (game.options.getBackgroundOpacity(0.25F) * 255.0F) << 24;
        float x = -font.width(title) / 2.0F;
        pose.pushPose();
        pose.translate(top.x, top.y + (font.lineHeight * SIZE + 2) * NAME_PIXEL, top.z);
        pose.mulPose(game.getEntityRenderDispatcher().cameraOrientation());
        pose.scale(scale, -scale, scale);
        var place = pose.last().pose();
        font.drawInBatch(title.getString(), x, 0, FAINT | title.getStyle().getColor().getValue(), false, place, buffer,
                open ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL, shade, light);
        if (open) font.drawInBatch(title, x, 0, -1, false, place, buffer, Font.DisplayMode.NORMAL, 0, light);
        pose.popPose();
    }
}
