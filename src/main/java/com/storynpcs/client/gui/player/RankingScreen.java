package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.domain.ranking.RankingSheet;
import com.storynpcs.network.ClientboundRankingPayload;
import com.storynpcs.runtime.ranking.RankingText;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Everybody with a place in a ranking, and what the reader is behind the next one. */
public class RankingScreen extends UiScreen {

    private static final String KEY = "gui.storynpcs.ranking.";

    private final ClientboundRankingPayload ranking;
    private final SelectionModel<String> selection = new SelectionModel<>();
    private final ScrollState scroll = new ScrollState();

    public RankingScreen(ClientboundRankingPayload ranking) {
        super(title(ranking));
        this.ranking = ranking;
    }

    private static Component title(ClientboundRankingPayload ranking) {
        MutableComponent title = RankingText.title(ranking.title(), ranking.sheet().by(), ranking.sheet().target());
        MutableComponent period = RankingText.period(ranking.sheet().period());
        return period == null ? title : title.append(" · ").append(period);
    }

    private Component own() {
        if (ranking.ownPlace() == 0) return Component.translatable(KEY + "no_place");
        if (ranking.ahead().isBlank()) {
            return Component.translatable(KEY + "first", ranking.ownValue());
        }
        return Component.translatable(KEY + "own", ranking.ownPlace(), ranking.ownValue(), ranking.missing(),
                ranking.ahead());
    }

    @Override
    protected void initContent() {
        int top = contentTop() + UiTheme.ROW_H + UiTheme.PAD_S;
        SelectableList<RankingSheet.Line, String> list = new SelectableList<>(contentLeft(), top, contentWidth(),
                contentBottom() - top, UiTheme.ROW_H, RankingSheet.Line::name, RankingScreen::label, selection, scroll);
        list.setValueRenderer(line -> Component.literal(line.value()));
        list.setRows(ranking.sheet().lines());
        if (minecraft.player != null) selection.select(minecraft.player.getScoreboardName());
        addRenderableWidget(list);
        if (ranking.all() > ranking.sheet().lines().size()) {
            setStatus(Component.translatable(KEY + "more", ranking.sheet().lines().size(), ranking.all()));
        }
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.close"), b -> onClose());
    }

    private static Component label(RankingSheet.Line line) {
        return Component.literal(line.place() + ". " + line.name()).withStyle(UiCompat.color(RankingText.color(line.place())));
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.drawString(font, own(), contentLeft() + UiTheme.PAD_S, contentTop() + 2, UiTheme.TEXT);
        if (ranking.sheet().lines().isEmpty()) renderEmpty(graphics, RankingText.instead(ranking.sheet().state()).getString());
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
