package com.storynpcs.client.hud;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.client.StoryNpcsKeys;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.quest.QuestTime;
import com.storynpcs.runtime.quest.QuestHudState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

import java.util.ArrayList;
import java.util.List;

/** Draws the quests in progress at the side of the screen. */
public final class QuestTrackerLayer implements IGuiOverlay {

    private static final int MAX_TEXT_WIDTH = 150;
    private static final int LINE_H = 10;
    private static final int MARGIN = 4;
    private static final int BACKGROUND = 0x70101218;
    /** With less time than this the clock turns red. */
    private static final int HURRY_SECONDS = 30;
    private static final int TITLE_COLOR = 0xFFFFD75E;

    /** @param spot what the arrow in front of the text points at, or null */
    private record Row(FormattedCharSequence text, int color, int indent, GuideSpot spot) {
        Row(FormattedCharSequence text, int color, int indent) {
            this(text, color, indent, null);
        }
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics g, float partialTick, int width0, int height0) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.options.hideGui || mc.options.renderDebug
                || !StoryNpcsClientConfig.SHOW_TRACKER.get()) {
            return;
        }
        var mod = StoryNpcsAccess.mod(mc.level);
        if (mod == null || mc.player == null || mod.getQuestHud().entries().isEmpty()
                || mod.getQuestHud().guide().suggestion() && !StoryNpcsClientConfig.SUGGEST_QUESTS.get()) {
            return;
        }
        GuideView view = GuideView.of(mc.player, partialTick);
        List<Row> rows = rows(mc.font, mod.getQuestHud(), view, mc.level.getGameTime());
        int width = 0;
        for (Row row : rows) {
            width = Math.max(width, row.indent() + mc.font.width(row.text()));
        }
        width += MARGIN * 2;
        int height = rows.size() * LINE_H + MARGIN * 2 - 2;
        float scale = StoryNpcsClientConfig.TRACKER_SCALE.get().floatValue();
        int screenW = (int) (g.guiWidth() / scale);
        int screenH = (int) (g.guiHeight() / scale);
        int x = StoryNpcsClientConfig.TRACKER_SIDE.get() == StoryNpcsClientConfig.Side.LEFT
                ? MARGIN : screenW - width - MARGIN;
        int y = Mth.clamp((int) ((screenH - height) * StoryNpcsClientConfig.TRACKER_HEIGHT.get()),
                MARGIN, Math.max(MARGIN, screenH - height - MARGIN));
        g.pose().pushPose();
        g.pose().scale(scale, scale, 1.0F);
        g.fill(x, y, x + width, y + height, BACKGROUND);
        int ty = y + MARGIN;
        for (Row row : rows) {
            int left = x + MARGIN + row.indent();
            if (row.spot() != null) view.drawArrow(g, row.spot(), left - GuideView.ARROW_SPACE, ty);
            g.drawString(mc.font, row.text(), left, ty, row.color());
            ty += LINE_H;
        }
        g.pose().popPose();
    }

    private static List<Row> rows(Font font, QuestHudState hud, GuideView view, long now) {
        List<QuestHudState.Entry> entries = hud.entries();
        List<Row> rows = new ArrayList<>();
        int limit = Math.min(entries.size(), StoryNpcsClientConfig.TRACKER_MAX_QUESTS.get());
        for (int e = 0; e < limit; e++) {
            QuestHudState.Entry entry = entries.get(e);
            for (var part : font.split(entry.title(), MAX_TEXT_WIDTH)) {
                rows.add(new Row(part, TITLE_COLOR, 0));
            }
            if (entry.endsAt() > 0) {
                int seconds = (int) Math.max(0, (entry.endsAt() - now + 19) / 20);
                rows.add(new Row(Component.translatable("quest.storynpcs.time_left", QuestTime.text(seconds))
                        .getVisualOrderText(), seconds <= HURRY_SECONDS ? UiTheme.DANGER : UiTheme.WARNING, 6));
            }
            for (int l = 0; l < entry.lines().size(); l++) {
                QuestHudState.Line line = entry.lines().get(l);
                int color = line.done() ? UiTheme.SUCCESS : UiTheme.TEXT;
                for (var part : font.split(lineText(line), MAX_TEXT_WIDTH - 6)) {
                    rows.add(new Row(part, color, 6));
                }
                GuideSpot spot = StoryNpcsClientConfig.SHOW_ARROWS.get() ? hud.guide().at(e, l).orElse(null) : null;
                if (spot != null) {
                    rows.add(new Row(view.text(spot).getVisualOrderText(), GuideView.COLOR,
                            6 + (view.hasArrow(spot) ? GuideView.ARROW_SPACE : 0),
                            view.hasArrow(spot) ? spot : null));
                }
            }
        }
        Component key = hud.guide().suggestion() ? StoryNpcsKeys.journalKey() : null;
        if (key != null) {
            rows.add(new Row(Component.translatable("quest.storynpcs.guide.journal_key", key).getVisualOrderText(),
                    UiTheme.TEXT_MUTED, 0));
        }
        return rows;
    }

    /** "Defeat Zombie 3/5"; a single step needs no counter. */
    public static Component lineText(QuestHudState.Line line) {
        return line.required() <= 1 ? line.text()
                : Component.translatable("quest.storynpcs.line", line.text(), line.current(), line.required());
    }
}
