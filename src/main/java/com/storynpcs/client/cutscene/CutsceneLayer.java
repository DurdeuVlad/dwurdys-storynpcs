package com.storynpcs.client.cutscene;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.neoforge.client.gui.GuiLayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/** Black bars, what is said, and how to skip. */
public final class CutsceneLayer implements GuiLayer {

    private static final int BLACK = 0xFF000000;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int NAME_COLOR = 0xFFFFD87F;
    private static final int HINT_COLOR = 0xFFB0B0B0;
    /** Behind texts that stand on the picture itself. */
    private static final int SHADE = 0x90000000;
    /** The part of the height that each bar takes. */
    private static final float BAR = 0.11F;
    private static final int MAX_WIDTH = 340;
    private static final int GAP = 4;

    @Override
    public void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        CutsceneView view = CutsceneView.playing();
        if (view == null) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int width = g.guiWidth(), height = g.guiHeight();
        int bar = view.hasBars() ? Math.round(height * BAR) : 0;
        if (bar > 0) {
            g.fill(0, 0, width, bar, BLACK);
            g.fill(0, height - bar, width, height, BLACK);
        }
        texts(g, font, view, width, height - bar - GAP);
        if (view.showsHint()) hint(g, mc, view, width, height, Math.max(bar, font.lineHeight + 2 * GAP));
    }

    /** Above the lower bar, however many lines there are. */
    private static void texts(GuiGraphicsExtractor g, Font font, CutsceneView view, int width, int bottom) {
        if (view.text().isBlank()) return;
        List<FormattedCharSequence> lines = font.split(Component.literal(view.text()), Math.min(MAX_WIDTH, width - 4 * GAP));
        boolean isSaid = !view.speaker().isBlank();
        int rows = lines.size() + (isSaid ? 1 : 0);
        int widest = Math.max(isSaid ? font.width(view.speaker()) : 0, lines.stream().mapToInt(font::width).max().orElse(0));
        int y = bottom - rows * (font.lineHeight + 1) - GAP;
        g.fill((width - widest) / 2 - GAP, y - GAP, (width + widest) / 2 + GAP, bottom - GAP / 2, SHADE);
        if (isSaid) {
            g.centeredText(font, view.speaker(), width / 2, y, NAME_COLOR);
            y += font.lineHeight + 1;
        }
        for (FormattedCharSequence line : lines) {
            g.centeredText(font, line, width / 2, y, WHITE);
            y += font.lineHeight + 1;
        }
    }

    private static void hint(GuiGraphicsExtractor g, Minecraft mc, CutsceneView view, int width, int height, int bar) {
        Component text = Component.translatable("hud.storynpcs.cutscene.skip", CutsceneView.skipKey(mc).getDisplayName());
        int x = width - mc.font.width(text) - 2 * GAP, y = height - (bar + mc.font.lineHeight) / 2;
        g.text(mc.font, text, x, y, HINT_COLOR);
        int done = Math.round(mc.font.width(text) * view.skipped());
        if (done > 0) g.fill(x, y + mc.font.lineHeight + 1, x + done, y + mc.font.lineHeight + 2, WHITE);
    }
}
