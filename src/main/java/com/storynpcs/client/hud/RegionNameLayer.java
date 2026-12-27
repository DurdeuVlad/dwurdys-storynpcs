package com.storynpcs.client.hud;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.domain.level.LevelGap;
import com.storynpcs.network.ClientboundRegionNamePayload;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

import java.util.concurrent.atomic.AtomicReference;

/** The name of a region, for a few seconds after the player came into it. */
public final class RegionNameLayer implements IGuiOverlay {

    private record Shown(ClientboundRegionNamePayload region, long since) {}

    private static final AtomicReference<Shown> SHOWN = new AtomicReference<>();

    private static final int FADE_IN = 400;
    private static final int STAY = 3200;
    private static final int FADE_OUT = 800;
    private static final float NAME_SCALE = 2.0F;
    private static final int SUBTITLE_COLOR = 0xE8E8E8;
    private static final int FOUND_COLOR = 0x7FE0FF;
    /** Below the bars of bosses. */
    private static final int LEAST_TOP = 48;
    /** The font draws anything fainter as if it were solid. */
    private static final int LEAST_ALPHA = 8;

    public static void show(ClientboundRegionNamePayload payload) {
        SHOWN.set(new Shown(payload, Util.getMillis()));
    }

    public static void clear() { SHOWN.set(null); }

    @Override
    public void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Shown shown = SHOWN.get();
        Minecraft mc = Minecraft.getInstance();
        if (shown == null || mc.level == null || mc.options.hideGui
                || !StoryNpcsClientConfig.SHOW_REGION_NAMES.get()) return;
        long age = Util.getMillis() - shown.since();
        if (age > FADE_IN + STAY + FADE_OUT) {
            SHOWN.compareAndSet(shown, null);
            return;
        }
        float seen = Math.min(Math.min(1, age / (float) FADE_IN), (FADE_IN + STAY + FADE_OUT - age) / (float) FADE_OUT);
        int alpha = Mth.clamp((int) (255 * seen), 0, 255);
        if (alpha < LEAST_ALPHA) return;

        var region = shown.region();
        Font font = mc.font;
        int middle = g.guiWidth() / 2;
        int y = Math.max(LEAST_TOP, g.guiHeight() / 6);
        float scale = Math.min(NAME_SCALE, (g.guiWidth() - 20F) / Math.max(1, font.width(region.name())));
        g.pose().pushPose();
        g.pose().translate(middle, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawCenteredString(font, region.name(), 0, 0, alpha << 24 | region.color());
        g.pose().popPose();
        y += Math.round(font.lineHeight * scale) + 2;
        if (!region.subtitle().isBlank()) y = line(g, font, Component.literal(region.subtitle()), middle, y, SUBTITLE_COLOR, alpha);
        if (region.minLevel() > 0) {
            Component levels = region.minLevel() == region.maxLevel()
                    ? Component.translatable("hud.storynpcs.region.level", region.minLevel())
                    : Component.translatable("hud.storynpcs.region.levels", region.minLevel(), region.maxLevel());
            y = line(g, font, levels, middle, y, levelColor(mc, region), alpha);
        }
        if (region.found()) {
            line(g, font, region.foundXp() > 0 ? Component.translatable("hud.storynpcs.region.found_xp", region.foundXp())
                    : Component.translatable("hud.storynpcs.region.found"), middle, y, FOUND_COLOR, alpha);
        }
    }

    /** By the nearest level of the region: inside its range it is even. */
    private static int levelColor(Minecraft mc, ClientboundRegionNamePayload region) {
        var mod = StoryNpcsAccess.mod(mc.level);
        int own = mod == null ? 0 : mod.getLevelHud().level();
        if (own == 0) return SUBTITLE_COLOR;
        return LevelGap.of(Mth.clamp(own, region.minLevel(), region.maxLevel()), own).color();
    }

    private static int line(GuiGraphics g, Font font, Component text, int middle, int y, int color, int alpha) {
        g.drawCenteredString(font, text, middle, y, alpha << 24 | color);
        return y + font.lineHeight + 2;
    }
}
