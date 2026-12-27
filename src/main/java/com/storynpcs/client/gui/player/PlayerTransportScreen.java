package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.domain.panel.PlayerPanels.TransportRow;
import com.storynpcs.domain.panel.PlayerPanels.TransportView;
import com.storynpcs.network.ServerboundTransportSelectPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.List;
import java.util.UUID;

import static com.storynpcs.client.ui.UiText.tr;

/**
 * Player-facing transport picker (issue #150, GuiTransportSelection parity):
 * lists only destinations the server marked visible, flags unlocked ones, and
 * sends {@link ServerboundTransportSelectPayload} on activation — the server
 * re-evaluates lock state, fee, and safety before moving the player.
 *
 * <p>UI-kit migration (issue #202): {@link SelectableList} gives the row
 * highlight, wheel/keyboard nav, and scrollbar; activating an unlocked row
 * (Travel button / click-on-selected / Enter / Space) commits and closes — arrow-key
 * navigation only moves selection and can never charge the player.
 */
public class PlayerTransportScreen extends UiScreen {

    private final TransportView view;
    private final UUID sessionId;
    private final SelectionModel<String> selection = new SelectionModel<>();
    private final ScrollState scroll = new ScrollState();

    public PlayerTransportScreen(TransportView view, UUID sessionId) {
        super(Component.translatable("gui.storynpcs.player_transport.transport"));
        this.view = view;
        this.sessionId = sessionId != null ? sessionId : new UUID(0L, 0L);
    }

    private List<TransportRow> rows() {
        return view == null || view.destinations() == null ? List.of() : view.destinations();
    }

    @Override
    protected Component headerNote() { return PriceText.coinsIfAny(); }

    @Override
    protected void initContent() {
        setStatus(Component.translatableEscape("gui.storynpcs.player_transport.destination_s", rows().size()));
        SelectableList<TransportRow, String> list = new SelectableList<>(
                contentLeft(), contentTop(), contentWidth(),
                contentBottom() - contentTop(), UiTheme.ROW_H,
                TransportRow::id, PlayerTransportScreen::label, selection, scroll);
        list.setRows(rows());
        // Click selects; click-again or Enter activates (fee guard — a
        // stray arrow press must never charge the player).
        list.setOnActivate(this::commit);
        addRenderableWidget(list);
        if (!rows().isEmpty()) {
            addFooterAction(Component.translatable("gui.storynpcs.player_transport.travel"), b -> {
                TransportRow row = list.selectedRow();
                if (row == null) echo(Component.translatable("gui.storynpcs.player_transport.choose_first"), 2_000);
                else commit(row);
            });
        }
        addFooterAction(Component.translatable("gui.storynpcs.player_transport.close"), b -> onClose());
    }

    private static Component label(TransportRow row) {
        Component status = !row.unlocked() ? Component.translatable("gui.storynpcs.player_transport.locked")
                : row.fee() <= 0 ? Component.translatable("gui.storynpcs.wage.free").withStyle(ChatFormatting.GREEN)
                : PriceText.of(row.feeItem(), row.fee()).copy().withStyle(ChatFormatting.GREEN);
        return Component.literal(row.name() + " ").withStyle(row.unlocked() ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY)
                .append(Component.literal("[").withStyle(ChatFormatting.DARK_GRAY)).append(status)
                .append(Component.literal("]").withStyle(ChatFormatting.DARK_GRAY));
    }

    private void commit(TransportRow row) {
        if (row == null) return;
        if (!row.unlocked()) {
            echo(Component.translatable("gui.storynpcs.player_transport.that_destination_is_locked"), 2_000);
            return;
        }
        ClientPacketDistributor.sendToServer(new ServerboundTransportSelectPayload(
                sessionId, UUID.randomUUID(), row.id()));
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        onClose();
    }

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (rows().isEmpty()) {
            renderEmpty(graphics, tr("gui.storynpcs.player_transport.no_transport_destinations_available"));
        }
    }
}
