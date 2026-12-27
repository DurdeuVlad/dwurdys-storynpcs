package com.storynpcs.client.hud;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.runtime.party.PartyHudState.Member;
import com.storynpcs.runtime.party.PartyHudState.Reach;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

import java.util.List;

/** One small frame per party member: face, name, health, and how far they are with the shared quest. */
public final class PartyLayer implements IGuiOverlay {

    private static final int MARGIN = 4;
    private static final int WIDTH = 116;
    private static final int FACE = 16;
    private static final int FRAME_H = FACE + 6;
    private static final int STEP_H = 9;
    private static final int GAP = 2;
    private static final int BACKGROUND = 0x70101218;
    private static final int BAR_EMPTY = 0xFF33262A;
    private static final int BAR = 0xFFD64545;
    private static final int LEADER_COLOR = 0xFFFFD75E;
    /** Drawn over the face of a member who is dead or too far away to share anything. */
    private static final int FADED = 0xA0101218;
    private static final int STEP_COLOR = 0xFFC8CCD4;
    private static final int MAX_FRAMES = 8;

    @Override
    public void render(ForgeGui gui, GuiGraphics g, float partialTick, int width0, int height0) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.options.hideGui || mc.options.renderDebug
                || !StoryNpcsClientConfig.SHOW_PARTY.get()) {
            return;
        }
        var mod = StoryNpcsAccess.mod(mc.level);
        if (mod == null || mod.getPartyHud().members().isEmpty()) return;
        List<Member> members = mod.getPartyHud().members();
        if (members.size() > MAX_FRAMES) members = members.subList(0, MAX_FRAMES);
        int height = -GAP;
        for (Member member : members) height += height(member) + GAP;
        float scale = StoryNpcsClientConfig.PARTY_SCALE.get().floatValue();
        int screenW = (int) (g.guiWidth() / scale);
        int screenH = (int) (g.guiHeight() / scale);
        int x = StoryNpcsClientConfig.PARTY_SIDE.get() == StoryNpcsClientConfig.Side.LEFT
                ? MARGIN : screenW - WIDTH - MARGIN;
        int y = Mth.clamp((int) ((screenH - height) * StoryNpcsClientConfig.PARTY_HEIGHT.get()),
                MARGIN, Math.max(MARGIN, screenH - height - MARGIN));
        g.pose().pushPose();
        g.pose().scale(scale, scale, 1.0F);
        for (Member member : members) {
            frame(g, mc, member, x, y);
            y += height(member) + GAP;
        }
        g.pose().popPose();
    }

    private static int height(Member member) {
        return FRAME_H + (member.step().isPresent() ? STEP_H : 0);
    }

    private static void frame(GuiGraphics g, Minecraft mc, Member member, int x, int y) {
        Font font = mc.font;
        boolean away = member.reach() != Reach.NEAR;
        g.fill(x, y, x + WIDTH, y + height(member), BACKGROUND);
        var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(member.id());
        PlayerFaceRenderer.draw(g, info != null ? info.getSkinLocation() : DefaultPlayerSkin.getDefaultSkin(member.id()), x + 3, y + 3, FACE);
        if (away) g.fill(x + 3, y + 3, x + 3 + FACE, y + 3 + FACE, FADED);

        int left = x + FACE + 7;
        int right = x + WIDTH - 4;
        Component state = switch (member.reach()) {
            case NEAR -> Component.literal(String.valueOf(member.health()));
            case FAR -> Component.translatable("hud.storynpcs.party.far");
            case DEAD -> Component.translatable("hud.storynpcs.party.dead");
        };
        int stateW = font.width(state);
        g.drawString(font, state, right - stateW, y + 3, away ? UiTheme.TEXT_MUTED : UiTheme.TEXT);
        g.drawString(font, clip(font, member.level() > 0 ? member.level() + " " + member.name() : member.name(), right - stateW - 4 - left), left, y + 3,
                away ? UiTheme.TEXT_MUTED : member.leader() ? LEADER_COLOR : UiTheme.TEXT);
        int bar = y + 14;
        int filled = Math.round((right - left) * Mth.clamp((float) member.health() / Math.max(1, member.maxHealth()), 0, 1));
        g.fill(left, bar, right, bar + 4, BAR_EMPTY);
        g.fill(left, bar, left + filled, bar + 4, away ? UiTheme.TEXT_DISABLED : BAR);
        member.step().ifPresent(step -> {
            String count = step.required() <= 1 ? "" : " " + step.current() + "/" + step.required();
            int countW = font.width(count);
            String text = clip(font, step.text().getString(), WIDTH - 7 - countW);
            g.drawString(font, text + count, x + 3, y + FRAME_H - 1, STEP_COLOR);
        });
    }

    private static String clip(Font font, String text, int width) {
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
    }
}
