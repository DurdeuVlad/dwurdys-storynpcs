package com.storynpcs.client.title;

import com.mojang.blaze3d.vertex.PoseStack;
import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.network.ClientboundTitlePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Draws the title of a player as a smaller line above the name over their head. */
public final class TitlePlates {

    private static final double MAX_DISTANCE_SQUARED = 64.0 * 64.0;
    /** One pixel of the name, in blocks. */
    private static final float NAME_PIXEL = 0.025F;
    private static final float SIZE = 0.75F;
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
        Component title = TITLES.get(player.getUUID());
        if (title == null || !StoryNpcsClientConfig.SHOW_TITLES.get()) return;
        Minecraft game = Minecraft.getInstance();
        var dispatcher = game.getEntityRenderDispatcher();
        if (dispatcher.distanceToSqr(player) > MAX_DISTANCE_SQUARED) return;
        var head = player.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, player.getViewYRot(partialTick));
        if (head == null) return;

        Font font = game.font;
        float scale = NAME_PIXEL * SIZE;
        boolean open = !player.isDiscrete();
        int shade = (int) (game.options.getBackgroundOpacity(0.25F) * 255.0F) << 24;
        float x = -font.width(title) / 2.0F;
        pose.pushPose();
        pose.translate(head.x, head.y + 0.5 + (font.lineHeight * SIZE + 2) * NAME_PIXEL, head.z);
        pose.mulPose(dispatcher.cameraOrientation());
        pose.scale(scale, -scale, scale);
        var place = pose.last().pose();
        font.drawInBatch(title.getString(), x, 0, FAINT | title.getStyle().getColor().getValue(), false, place, buffer,
                open ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL, shade, light);
        if (open) font.drawInBatch(title, x, 0, -1, false, place, buffer, Font.DisplayMode.NORMAL, 0, light);
        pose.popPose();
    }
}
