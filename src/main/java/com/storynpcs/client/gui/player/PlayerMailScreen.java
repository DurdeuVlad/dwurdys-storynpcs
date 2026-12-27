package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.AttemptIds;
import com.storynpcs.client.ui.PendingAck;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.ScrollRegion;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.domain.panel.PlayerPanels.MailRow;
import com.storynpcs.domain.panel.PlayerPanels.MailView;
import com.storynpcs.item.Payment;
import com.storynpcs.network.ServerboundMailActionPayload;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static com.storynpcs.client.ui.UiText.tr;

/**
 * Player-facing mailbox (issue #150, GuiMailbox parity): lists the durable
 * mailbox (newest first), reads a selected message, marks read / deletes, and
 * composes mail to another player. Every commit goes through
 * {@link ServerboundMailActionPayload} with the panel session id — the server
 * re-authorizes and refreshes the view on apply.
 *
 * <p>Refresh contract (issue #201): the view is a mutable slot — a re-issued
 * mail payload calls {@link #updateView} in place instead of replacing the
 * screen, preserving scroll and selection. Selection is keyed by row id via
 * {@link SelectableList}; serverbound actions arm a {@link PendingAck} that
 * disables the action buttons until the refresh (or a timeout) arrives.
 *
 * <p>UI-kit migration (issue #202): shared chrome, list widget, footer
 * actions, echo feedback.
 */
public class PlayerMailScreen extends UiScreen {

    private static final int LINE_H = 10;
    private static final int ECHO_MS = 3_000;

    private MailView view;
    private final UUID sessionId;
    private boolean composing = false;
    /** The letter being written; it is only cleared once the server took it. */
    private String recipient = "", subject = "", body = "";
    private UUID sending;
    private EditBox recipientBox;
    private ScrollRegion letter;
    private String shownLetter;
    private List<FormattedCharSequence> letterLines = List.of();
    private SelectableList<MailRow, String> list;
    // Owned at screen level so selection/scroll survive widget rebuilds
    // (window resize, compose ↔ list transitions).
    private final SelectionModel<String> mailSelection = new SelectionModel<>();
    private final ScrollState mailScroll = new ScrollState();
    private final PendingAck pending = new PendingAck();
    /** Stable request id per unacknowledged action — a retry replays the id (#219). */
    private final AttemptIds requestIds = new AttemptIds();
    private boolean wasPending;

    public PlayerMailScreen(MailView view, UUID sessionId) {
        super(Component.translatable("gui.storynpcs.player_mail.mailbox"));
        this.view = view;
        this.sessionId = sessionId != null ? sessionId : new UUID(0L, 0L);
    }

    /** Identity check for the refresh contract — this payload is for this session. */
    public boolean matches(UUID sessionId) {
        return Objects.equals(this.sessionId, sessionId);
    }

    /**
     * Replaces the view in place on a server-issued refresh: acknowledges any
     * pending action and pushes fresh rows into the list — the widget's
     * key-stable {@code SelectionModel} keeps the same message selected if it
     * still exists, and its scroll state re-clamps automatically.
     */
    public void updateView(MailView view, UUID requestId) {
        if (view == null) return;
        this.view = view;
        // Correlated ack (#219): only a refresh echoing the in-flight request
        // id clears pending; only the echoed attempt id is released.
        if (pending.ack(requestId)) {
            wasPending = false; // acked — tick() must not report this as expiry
        }
        requestIds.ack(requestId);
        if (sending != null && sending.equals(requestId)) {
            sending = null;
            composing = false;
            recipient = subject = body = "";
            rebuildWidgets();
        }
        if (list != null && !composing) {
            list.setRows(rows());
        }
        if (!composing) showCount();
    }

    /** An answer that is not a new view is a refusal: the letter stays open and can be corrected. */
    @Override
    public void showNotice(Component message) {
        super.showNotice(message);
        if (sending != null) {
            pending.ack();
            wasPending = false;
            showPrice();
        }
    }

    private void showCount() {
        setStatus(Component.translatable("gui.storynpcs.player_mail.count", rows().size()));
    }

    private void showPrice() {
        setStatus(view.fee() > 0
                ? Component.translatable("gui.storynpcs.player_mail.price", PriceText.of(view.feeItem(), view.fee()))
                : Component.empty());
    }

    private List<MailRow> rows() {
        return view.messages() == null ? List.of() : view.messages();
    }

    private boolean isPending() {
        return pending.pending(System.currentTimeMillis());
    }

    private void echo(String message) {
        echo(Component.literal(message), ECHO_MS);
    }

    @Override
    public void tick() {
        super.tick();
        // Pending label owns the footer status while armed; on expiry the
        // action buttons re-enable and the loss is reported — chat-only
        // server rejects never send a view payload.
        long now = System.currentTimeMillis();
        boolean nowPending = isPending();
        String pendingLabel = pending.label(now);
        if (pendingLabel != null) {
            overrideStatus(Component.literal("§e" + pendingLabel));
        }
        if (wasPending && !nowPending) {
            echo(tr("gui.storynpcs.player_mail.no_response_from_server_try_again"));
        }
        wasPending = nowPending;
        applyPendingDisabled(nowPending);
    }

    /**
     * Re-apply the pending-disabled state right after a rebuild — footer
     * buttons come back enabled by default and tick() only runs once per
     * frame, so without this a rebuild opens a ~1-tick clickable window.
     */
    @Override
    protected void postInit() {
        applyPendingDisabled(isPending());
    }

    /** Index-stable by declaration: list mode [Read, Delete, Compose, Close]
     * disables 0..1; compose mode [Send, Back] disables 0. */
    private void applyPendingDisabled(boolean nowPending) {
        int disableUpTo = composing ? 1 : 2;
        for (int i = 0; i < Math.min(disableUpTo, footerButtons().size()); i++) {
            footerButtons().get(i).active = !nowPending;
        }
    }

    @Override
    protected Component headerNote() { return PriceText.coinsIfAny(); }

    @Override
    protected void initContent() {
        int cw = contentWidth();
        if (composing) {
            list = null; // detached — updateView skips it until list mode returns
            initCompose();
            return;
        }
        showCount();
        int listH = (contentBottom() - contentTop()) * 2 / 5;
        list = new SelectableList<>(
                contentLeft(), contentTop(), cw, listH,
                UiTheme.ROW_H, MailRow::id, PlayerMailScreen::label,
                mailSelection, mailScroll);
        list.setRows(rows());
        addRenderableWidget(list);
        int letterTop = contentTop() + listH + UiTheme.PAD_M;
        letter = new ScrollRegion(contentLeft(), letterTop, cw, contentBottom() - letterTop);
        letter.setContentRenderer(this::renderLetter);
        shownLetter = null;
        addRenderableWidget(letter);
        addFooterAction(Component.translatable("gui.storynpcs.player_mail.read"),
                b -> { if (selectedRow() != null) markRead(); else echo(tr("gui.storynpcs.player_mail.select_a_message_first")); });
        addFooterAction(Component.translatable("gui.storynpcs.player_mail.delete"),
                b -> { if (selectedRow() != null) deleteSelected(); else echo(tr("gui.storynpcs.player_mail.select_a_message_first")); });
        if (view.longestLetter() > 0) {
            addFooterAction(Component.translatable("gui.storynpcs.player_mail.compose"),
                    b -> { composing = true; rebuildWidgets(); });
        }
        addFooterAction(Component.translatable("gui.storynpcs.player_mail.close"), b -> onClose());
    }

    private void initCompose() {
        int cw = contentWidth();
        int fieldW = Math.min(cw, 240);
        recipientBox = new EditBox(this.font, contentLeft(), contentTop(), fieldW, 14,
                Component.translatable("gui.storynpcs.player_mail.to"));
        recipientBox.setHint(Component.translatable("gui.storynpcs.player_mail.player_name"));
        recipientBox.setMaxLength(64);
        recipientBox.setValue(recipient);
        recipientBox.setResponder(text -> recipient = text);
        EditBox subjectBox = new EditBox(this.font, contentLeft(), contentTop() + 18, fieldW, 14,
                Component.translatable("gui.storynpcs.player_mail.subject"));
        subjectBox.setHint(Component.translatable("gui.storynpcs.player_mail.subject"));
        subjectBox.setMaxLength(128);
        subjectBox.setValue(subject);
        subjectBox.setResponder(text -> subject = text);
        int bodyTop = contentTop() + 36;
        MultiLineEditBox bodyBox = MultiLineEditBox.builder().setX(contentLeft()).setY(bodyTop)
                .setPlaceholder(Component.translatable("gui.storynpcs.player_mail.message_body"))
                .build(this.font, cw,
                        contentBottom() - bodyTop - LINE_H, // the box writes its letter count below itself
                        Component.translatable("gui.storynpcs.player_mail.message"));
        bodyBox.setCharacterLimit(view.longestLetter());
        bodyBox.setValue(body);
        bodyBox.setValueListener(text -> body = text);
        addRenderableWidget(recipientBox);
        addRenderableWidget(subjectBox);
        addRenderableWidget(bodyBox);
        showPrice();
        addFooterAction(Component.translatable("gui.storynpcs.player_mail.send"), b -> sendMail());
        addFooterAction(Component.translatable("gui.storynpcs.player_mail.back"),
                b -> { composing = false; rebuildWidgets(); });
    }

    private MailRow selectedRow() {
        return list != null ? list.selectedRow() : null;
    }

    private void markRead() {
        MailRow row = selectedRow();
        if (row == null || row.id() == null) return;
        UUID requestId = requestIds.idFor("read:" + row.id());
        pending.begin(tr("gui.storynpcs.player_mail.marking_read"), System.currentTimeMillis(), requestId);
        ClientPacketDistributor.sendToServer(new ServerboundMailActionPayload(
                sessionId, requestId, ServerboundMailActionPayload.ACTION_MARK_READ, row.id(), "", ""));
    }

    private void deleteSelected() {
        MailRow row = selectedRow();
        if (row == null || row.id() == null) return;
        UUID requestId = requestIds.idFor("delete:" + row.id());
        pending.begin(tr("gui.storynpcs.player_mail.deleting"), System.currentTimeMillis(), requestId);
        ClientPacketDistributor.sendToServer(new ServerboundMailActionPayload(
                sessionId, requestId, ServerboundMailActionPayload.ACTION_DELETE, row.id(), "", ""));
    }

    private void sendMail() {
        if (recipient.trim().isEmpty()) {
            echo(tr("gui.storynpcs.player_mail.recipient_name_is_required"));
            return;
        }
        if (view.fee() > 0 && Payment.held(this.minecraft.player, view.feeItem()) < view.fee()) {
            echo(Component.translatable("gui.storynpcs.player_mail.cannot_pay",
                    PriceText.of(view.feeItem(), view.fee())), ECHO_MS);
            return; // the letter stays as written
        }
        // The attempt key carries the content: a verbatim retry replays the
        // same id (journal dedupes), but an edited resend is a distinct
        // attempt and must not be classified as a replay of the lost one.
        UUID requestId = requestIds.idFor("send:" + recipient.trim()
                + "|" + subject + "|" + body);
        sending = requestId;
        pending.begin(tr("gui.storynpcs.player_mail.sending"), System.currentTimeMillis(), requestId);
        ClientPacketDistributor.sendToServer(new ServerboundMailActionPayload(
                sessionId, requestId, ServerboundMailActionPayload.ACTION_SEND,
                recipient.trim(), subject, body));
    }

    private static Component label(MailRow row) {
        return Component.literal((row.read() ? "§7" : "§f") + row.sender()
                + "§7: " + row.subject());
    }

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (composing) return;
        if (rows().isEmpty()) {
            renderEmpty(graphics, tr("gui.storynpcs.player_mail.your_mailbox_is_empty"));
            return;
        }
        int line = letter.getY() - UiTheme.PAD_S;
        graphics.fill(contentLeft(), line, contentRight(), line + 1, UiTheme.BORDER);
        MailRow row = selectedRow();
        if (row == null) {
            graphics.text(this.font, tr("gui.storynpcs.player_mail.select_a_message_to_read"),
                    contentLeft(), letter.getY(), UiTheme.TEXT_MUTED);
        } else if (!row.id().equals(shownLetter)) {
            shownLetter = row.id();
            letterLines = this.font.split(Component.literal(String.valueOf(row.body())),
                    contentWidth() - UiTheme.PAD_M);
            letter.setContentHeight((letterLines.size() + 1) * LINE_H + UiTheme.PAD_S);
            letter.scroll().scrollTo(0);
        }
    }

    private void renderLetter(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom) {
        MailRow row = selectedRow();
        if (row == null || !row.id().equals(shownLetter)) return;
        graphics.text(this.font, Component.translatable("gui.storynpcs.player_mail.from_subject",
                row.sender(), row.subject()), left, top, UiTheme.ACCENT);
        int y = top + LINE_H + UiTheme.PAD_S;
        for (FormattedCharSequence line : letterLines) {
            graphics.text(this.font, line, left, y, UiTheme.TEXT);
            y += LINE_H;
        }
    }
}
