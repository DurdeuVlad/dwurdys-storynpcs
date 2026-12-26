package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.domain.panel.PlayerPanels.PartyRow;
import com.storynpcs.domain.panel.PlayerPanels.PartyRowKind;
import com.storynpcs.domain.panel.PlayerPanels.PartyView;
import com.storynpcs.network.ServerboundPanelActionPayload;
import com.storynpcs.runtime.party.PartyHudState.Member;
import com.storynpcs.service.PlayerPanelViews;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import com.storynpcs.compat.net.PacketDistributor;

import java.util.List;
import java.util.UUID;

/**
 * The party: who is in it, who can be invited, and who invites you. The buttons are the ones
 * that fit the selected player. The server checks every action and sends the fresh list back.
 */
public class PlayerPartyScreen extends UiScreen {

    private static final int ROW_H = 24;
    private static final String KEY = "gui.storynpcs.party.";

    private final PartyView view;
    private final UUID sessionId;
    private final SelectionModel<String> selection = new SelectionModel<>();
    private final ScrollState scroll = new ScrollState();
    private SelectableList<PartyRow, String> list;
    /** The action that was pressed once and asks for a second click. */
    private String armed;

    public PlayerPartyScreen(PartyView view, UUID sessionId) {
        super(Component.translatable(KEY + "title"));
        this.view = view;
        this.sessionId = sessionId;
    }

    /** Somebody joined or left while the window is open. */
    public void onPartyChanged(List<Member> before, List<Member> now) {
        if (!before.stream().map(Member::id).toList().equals(now.stream().map(Member::id).toList())
                || !before.stream().map(Member::leader).toList().equals(now.stream().map(Member::leader).toList())) {
            minecraft.player.connection.sendCommand("storynpcs panel party");
        }
    }

    @Override
    protected void initContent() {
        setStatus(view.external() ? Component.translatable(KEY + "external") : inParty()
                ? Component.translatable(KEY + "shares", view.range()) : Component.empty());
        list = new SelectableList<>(contentLeft(), contentTop(), contentWidth(),
                contentBottom() - contentTop(), ROW_H, PartyRow::uuid, this::label, selection, scroll);
        list.setDetailRenderer(this::detail);
        list.setOnSelect(row -> {
            armed = null;
            rebuildWidgets();
        });
        list.setRows(view.rows());
        if (selection.selected() == null && !view.rows().isEmpty() && !selection.select(view.focusUuid())) {
            selection.select(view.rows().get(0).uuid());
        }
        addRenderableWidget(list);
        PartyRow row = list.selectedRow();
        if (row != null) {
            switch (row.kind()) {
                case INVITES_YOU -> {
                    action("accept", ServerboundPanelActionPayload.ACTION_ACCEPT, row);
                    action("decline", ServerboundPanelActionPayload.ACTION_DECLINE, row);
                }
                case NEARBY, INVITED -> {
                    if (view.leads() && !view.external()) {
                        action("invite", ServerboundPanelActionPayload.ACTION_INVITE, row);
                    }
                }
                case MEMBER -> {
                    if (view.leads()) {
                        action("make_leader", ServerboundPanelActionPayload.ACTION_MAKE_LEADER, row);
                        action("remove", ServerboundPanelActionPayload.ACTION_REMOVE, row);
                    }
                }
                case SELF -> {
                    if (!view.external()) action("leave", ServerboundPanelActionPayload.ACTION_LEAVE, row);
                }
            }
        }
        addFooterAction(Component.translatable("gui.storynpcs.close"), b -> onClose());
    }

    private boolean inParty() {
        return view.rows().stream().anyMatch(row -> row.kind() == PartyRowKind.SELF);
    }

    /** Leaving and removing take a second click. */
    private void action(String label, String action, PartyRow row) {
        boolean asks = action.equals(ServerboundPanelActionPayload.ACTION_LEAVE)
                || action.equals(ServerboundPanelActionPayload.ACTION_REMOVE);
        addFooterAction(Component.translatable(KEY + label), b -> {
            if (asks && !action.equals(armed)) {
                armed = action;
                echo(Component.translatable(KEY + "again", Component.translatable(KEY + label)), 4000);
                return;
            }
            armed = null;
            PacketDistributor.sendToServer(new ServerboundPanelActionPayload(
                    sessionId, PlayerPanelViews.PANEL_PARTY, action, row.uuid()));
        });
    }

    @Override
    protected void onStatusExpired() {
        armed = null;
    }

    private Component label(PartyRow row) {
        return row.leader() ? Component.translatable(KEY + "leader", row.name()).withStyle(UiCompat.color(UiTheme.WARNING))
                : row.online() ? Component.literal(row.name())
                : Component.literal(row.name()).withStyle(UiCompat.color(UiTheme.TEXT_MUTED));
    }

    private Component detail(PartyRow row) {
        return Component.translatable(KEY + "row." + (row.kind() == PartyRowKind.MEMBER && !row.online()
                ? "offline" : row.kind().name().toLowerCase(java.util.Locale.ROOT)));
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (view.rows().isEmpty()) renderEmpty(graphics, Component.translatable(KEY + "empty", view.range()));
    }
}
