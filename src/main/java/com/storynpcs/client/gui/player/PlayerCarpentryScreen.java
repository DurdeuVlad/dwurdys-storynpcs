package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.domain.panel.PlayerPanels.CarpentryRow;
import com.storynpcs.domain.panel.PlayerPanels.CarpentryView;
import com.storynpcs.network.ServerboundPanelActionPayload;
import com.storynpcs.service.PlayerPanelViews;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.List;
import java.util.UUID;

import static com.storynpcs.client.ui.UiText.tr;

/**
 * Carpentry bench (issue #150, GuiNpcCarpentryBench parity): authored recipes
 * with a Craft commit for the selected row. The server re-verifies the recipe
 * and consumes the player's live inventory — this screen never predicts
 * success.
 *
 * <p>Migrated to the shared UI kit (issue #202): per-row Craft buttons
 * become select-row → footer-commit.
 */
public class PlayerCarpentryScreen extends UiScreen {

    private static final int ROW_H = 22;

    private final CarpentryView view;
    private final UUID sessionId;
    private SelectableList<CarpentryRow, String> list;
    private final SelectionModel<String> selection = new SelectionModel<>();
    private final ScrollState scroll = new ScrollState();

    public PlayerCarpentryScreen(CarpentryView view, UUID sessionId) {
        super(Component.translatable("gui.storynpcs.player_carpentry.carpentry_bench"));
        this.view = view;
        this.sessionId = sessionId != null ? sessionId : new UUID(0L, 0L);
    }

    private List<CarpentryRow> rows() {
        return view.recipes() == null ? List.of() : view.recipes();
    }

    @Override
    protected void initContent() {
        setStatus(Component.translatableEscape("gui.storynpcs.player_carpentry.recipes", rows().size()));
        list = new SelectableList<>(
                contentLeft(), contentTop(), contentWidth(),
                contentBottom() - contentTop(), ROW_H,
                CarpentryRow::id,
                r -> Component.literal("§f" + (r.name() == null || r.name().isBlank() ? r.outputItemId() : r.name()) + " x" + r.outputCount()
                        + (r.shapeless() ? " §8(shapeless)" : "")),
                selection, scroll);
        list.setDetailRenderer(r -> r.ingredientSummary() == null || r.ingredientSummary().isEmpty()
                ? null
                : Component.literal(String.join(", ", r.ingredientSummary())));
        list.setRows(rows());
        addRenderableWidget(list);
        addFooterAction(Component.translatable("gui.storynpcs.player_carpentry.craft"), b -> craft());
        addFooterAction(Component.translatable("gui.storynpcs.player_carpentry.close"), b -> onClose());
    }

    private void craft() {
        CarpentryRow row = list != null ? list.selectedRow() : null;
        if (row == null) {
            echo(Component.translatable("gui.storynpcs.player_carpentry.select_a_recipe_first"), 3000);
            return;
        }
        ClientPacketDistributor.sendToServer(new ServerboundPanelActionPayload(
                sessionId, PlayerPanelViews.PANEL_CARPENTRY,
                ServerboundPanelActionPayload.ACTION_CRAFT, row.id()));
    }

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (rows().isEmpty()) {
            renderEmpty(graphics, tr("gui.storynpcs.player_carpentry.no_carpentry_recipes_authored"));
        }
    }
}
