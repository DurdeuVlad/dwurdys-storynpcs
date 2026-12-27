package com.storynpcs.client.gui;

import com.storynpcs.client.gui.player.PriceText;
import com.storynpcs.client.ui.AttemptIds;
import com.storynpcs.client.ui.PendingAck;
import com.storynpcs.client.ui.RowKeys;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.domain.role.trader.TraderRole;
import com.storynpcs.domain.role.trader.TradeSummaries;
import com.storynpcs.item.Coins;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.network.ServerboundTradeExecutePayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static com.storynpcs.client.ui.UiText.tr;

/**
 * Player-facing trade screen for a trader-role NPC. Opened server-side via
 * {@link com.storynpcs.network.ClientboundTradeOpenPayload}; Buy sends
 * {@link ServerboundTradeExecutePayload} and the server replies with a fresh
 * open packet (or a failure message), which refreshes this screen in place.
 *
 * <p>UI-kit migration (issue #204): shared {@link UiScreen} chrome, the
 * buy-left / sell-right two-column listing from #197 retained with item
 * icons, row selection with hover highlight, and a footer Buy action with a
 * {@link PendingAck} pending state — armed on send, cleared when the
 * refreshed payload arrives (or the timeout reports the loss).
 */
public class NpcTradeScreen extends UiScreen {

    /** Row height fits a 16px item icon with a pixel of margin either side. */
    private static final int ROW_H = 18;
    private static final int ARROW_W = 20;
    private static final int ECHO_MS = 3_000;

    private final String npcId;
    private final String npcName;
    private TraderRole trader;
    private Map<String, Integer> factionScores;
    private final UUID sessionId;
    /** One request id per unacknowledged attempt — cleared on ack (#204 review). */
    private final AttemptIds requestIds = new AttemptIds();
    private final PendingAck pending = new PendingAck();
    private boolean wasPending;
    private int scrollOffset = 0;
    private int selected = -1;
    /** Stable listing identity so a refresh/reorder can't retarget the selection. */
    private String selectedKey;

    public NpcTradeScreen(String npcId, String npcName, TraderRole trader, Map<String, Integer> factionScores,
                          UUID sessionId) {
        super(Component.literal(titleOf(trader, npcName)));
        this.npcId = npcId != null ? npcId : "";
        this.npcName = npcName != null ? npcName : "";
        this.trader = trader;
        this.factionScores = factionScores != null ? factionScores : Map.of();
        this.sessionId = sessionId != null ? sessionId : new UUID(0L, 0L);
    }

    private static String titleOf(TraderRole trader, String npcName) {
        return TradeSummaries.title(trader == null ? tr("gui.storynpcs.npc_trade.trade") : trader.getMarketName(),
                npcName);
    }

    /** Identity check for the refresh contract — this payload is for this session. */
    public boolean matches(UUID sessionId) {
        return Objects.equals(this.sessionId, sessionId);
    }

    /**
     * In-place refresh: new listings + scores without losing scroll or
     * selection. {@code requestId} is the server's echo of the request this
     * refresh answers (issue #219): pending is acked only on a match — a stale
     * refresh for an earlier, timed-out attempt must not ack the current one —
     * and only the echoed attempt id is cleared, so an in-flight retry keeps
     * its journal-classifiable id.
     */
    public void updateView(TraderRole trader, Map<String, Integer> scores, UUID requestId) {
        if (trader == null) return;
        this.trader = trader;
        this.factionScores = scores != null ? scores : Map.of();
        if (pending.ack(requestId)) {
            wasPending = false;
        }
        requestIds.ack(requestId);
        int maxScroll = Math.max(0, listings().size() - maxVisibleRows());
        scrollOffset = Math.min(scrollOffset, maxScroll);
        selected = selectedKey == null ? -1
                : RowKeys.indexOf(listings(), NpcTradeScreen::listingKey, selectedKey);
        applyPendingDisabled(isPending());
        setStatus(Component.translatableEscape("gui.storynpcs.npc_trade.listing_s", listings().size()));
    }

    private List<TradeListing> listings() {
        var l = trader == null ? null : trader.getListings();
        return l == null ? List.of() : l;
    }

    /** Stable per-listing key: authored id, else the full contract composite. */
    private static String listingKey(TradeListing l) {
        String id = l.getListingId();
        if (id != null && !id.isBlank()) return id;
        String faction = l.getRequiredFaction() == null ? "" : l.getRequiredFaction().toString();
        return l.getOfferItemId() + "x" + l.getOfferCount() + "<-"
                + l.getPriceItemId() + "x" + l.getPriceCount()
                + "+" + l.getSecondaryPriceItemId() + "x" + l.getSecondaryPriceCount()
                + "|u" + l.getMaxUses() + "|f" + faction + ":" + l.getRequiredFactionPoints();
    }

    @Override
    protected Component headerNote() {
        return listings().stream().anyMatch(NpcTradeScreen::usesCoins) ? PriceText.coins() : PriceText.coinsIfAny();
    }

    private static boolean usesCoins(TradeListing listing) {
        return ItemKind.isCoins(listing.getOfferItemId()) || ItemKind.isCoins(listing.getPriceItemId())
                || ItemKind.isCoins(listing.getSecondaryPriceItemId());
    }

    // ---- geometry (content band) ----

    private int rowsTop() { return contentTop() + 12; }
    private int maxVisibleRows() { return Math.max(1, (contentBottom() - rowsTop()) / ROW_H); }
    private int buyColW() { return (contentWidth() - ARROW_W) / 2; }
    private int sellColX() { return contentLeft() + buyColW() + ARROW_W; }
    private int sellColW() { return contentRight() - sellColX(); }

    private boolean isPending() {
        return pending.pending(System.currentTimeMillis());
    }

    private void echo(String message) {
        echo(Component.literal(message), ECHO_MS);
    }

    @Override
    protected void initContent() {
        int maxScroll = Math.max(0, listings().size() - maxVisibleRows());
        scrollOffset = Math.min(scrollOffset, maxScroll);
        setStatus(Component.translatableEscape("gui.storynpcs.npc_trade.listing_s", listings().size()));
        addFooterAction(Component.translatable("gui.storynpcs.npc_trade.buy"), b -> buySelected());
        addFooterAction(Component.translatable("gui.storynpcs.npc_trade.close"), b -> onClose());
    }

    @Override
    protected void postInit() {
        applyPendingDisabled(isPending());
    }

    private void applyPendingDisabled(boolean nowPending) {
        // Footer order: [mutation actions…], Close last — never disable Close.
        int actionCount = Math.max(0, footerButtons().size() - 1);
        for (int i = 0; i < actionCount; i++) {
            footerButtons().get(i).active = !nowPending;
        }
    }

    private void buySelected() {
        if (isPending()) return;
        if (selected < 0 || selected >= listings().size()) {
            echo(tr("gui.storynpcs.npc_trade.select_a_listing_first"));
            return;
        }
        TradeListing listing = listings().get(selected);
        int score = listing.getRequiredFaction() != null
                ? factionScores.getOrDefault(listing.getRequiredFaction().toString(), 0)
                : 0;
        if (!listing.isAvailable(score)) {
            echo("§c" + String.valueOf(TradeSummaries.unavailableReason(listing, score)));
            return;
        }
        UUID requestId = requestIds.idFor(String.valueOf(selected));
        pending.begin(tr("gui.storynpcs.npc_trade.buying"), System.currentTimeMillis(), requestId);
        ClientPacketDistributor.sendToServer(new ServerboundTradeExecutePayload(npcId, selected, sessionId,
                requestId));
        applyPendingDisabled(true);
    }

    @Override
    public void tick() {
        super.tick();
        long now = System.currentTimeMillis();
        boolean nowPending = isPending();
        String label = pending.label(now);
        if (label != null) {
            overrideStatus(Component.literal("§e" + label));
        }
        if (wasPending && !nowPending) {
            echo(tr("gui.storynpcs.npc_trade.no_response_from_server_try_again"));
        }
        wasPending = nowPending;
        applyPendingDisabled(nowPending);
    }

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        List<TradeListing> listings = listings();
        int left = contentLeft();
        int buyColW = buyColW();
        int sellColX = sellColX();
        int sellColW = sellColW();

        graphics.text(this.font, tr("gui.storynpcs.npc_trade.trader_buys"), left, contentTop() + 2, UiTheme.TEXT_MUTED);
        graphics.text(this.font, tr("gui.storynpcs.npc_trade.trader_sells"), sellColX, contentTop() + 2, UiTheme.TEXT_MUTED);

        ItemStack hoveredOffer = null;
        int visible = Math.min(listings.size() - scrollOffset, maxVisibleRows());
        int bandBottom = rowsTop() + visible * ROW_H;
        graphics.enableScissor(contentLeft(), rowsTop(), contentRight(), bandBottom);
        for (int i = 0; i < visible; i++) {
            int index = scrollOffset + i;
            TradeListing listing = listings.get(index);
            int y = rowsTop() + i * ROW_H;

            boolean isSel = index == selected;
            boolean hover = mouseX >= contentLeft() && mouseX < contentRight()
                    && mouseY >= y && mouseY < y + ROW_H;
            if (isSel) {
                graphics.fill(contentLeft(), y, contentRight(), y + ROW_H, UiTheme.ROW_SELECTED);
            } else if (hover) {
                graphics.fill(contentLeft(), y, contentRight(), y + ROW_H, UiTheme.ROW_HOVER);
            }

            // Left column — the price: what the trader buys from the player.
            int px = left;
            px += itemLabel(graphics, px, y, buyColW,
                    listing.getPriceItemId(), listing.getPriceItemData(), Math.max(1, listing.getPriceCount()));
            String secondaryId = listing.getSecondaryPriceItemId();
            if (secondaryId != null && !secondaryId.isBlank()
                    && listing.getSecondaryPriceCount() > 0 && px + 12 < left + buyColW) {
                graphics.text(this.font, "+", px + 2, y + 5, UiTheme.TEXT_MUTED);
                px += 10;
                itemLabel(graphics, px, y, left + buyColW - px,
                        secondaryId, listing.getSecondaryPriceItemData(),
                        Math.max(1, listing.getSecondaryPriceCount()));
            }
            graphics.text(this.font, "->", left + buyColW + 6, y + 5, UiTheme.TEXT_MUTED);

            // Right column — the offer: what the trader sells to the player.
            int score = listing.getRequiredFaction() != null
                    ? factionScores.getOrDefault(listing.getRequiredFaction().toString(), 0)
                    : 0;
            String reason = TradeSummaries.unavailableReason(listing, score);
            int reasonW = reason != null ? this.font.width(reason) + 8 : 0;

            int sx = sellColX;
            ItemStack offerStack = itemStack(listing.getOfferItemId(), listing.getOfferItemData());
            if (offerStack != null && sellColW - reasonW >= 18) {
                graphics.item(offerStack, sx, y + 1);
                sx += 18;
            }
            String offerLabel = amountOf(listing.getOfferItemId(), listing.getOfferItemData(), Math.max(1, listing.getOfferCount()));
            if (listing.getMaxUses() > 0) {
                int usesLeft = Math.max(0, listing.getMaxUses() - listing.getUses());
                // getUses() counts purchases made; show what is still for sale.
                offerLabel += " §7(" + usesLeft + "/" + listing.getMaxUses() + " left)";
            }
            if (offerStack != null && hover && mouseX >= sellColX && mouseX < sellColX + sellColW) {
                hoveredOffer = offerStack;
            }
            offerLabel = this.font.plainSubstrByWidth(offerLabel,
                    Math.max(0, sellColX + sellColW - reasonW - sx));
            graphics.text(this.font, offerLabel, sx, y + 5,
                    isSel ? UiTheme.ACCENT : UiTheme.TEXT);

            if (reason != null) {
                graphics.text(this.font, reason,
                        contentRight() - this.font.width(reason), y + 5, UiTheme.DANGER);
            }
        }
        graphics.disableScissor();
        if (hoveredOffer != null) {
            graphics.setTooltipForNextFrame(this.font, hoveredOffer, mouseX, mouseY);
        }

        if (listings.isEmpty()) {
            renderEmpty(graphics, tr("gui.storynpcs.npc_trade.no_stock_an_admin_can_add"));
        } else if (listings.size() > maxVisibleRows()) {
            graphics.text(this.font, tr("gui.storynpcs.npc_trade.scroll_for_more", (scrollOffset + 1), Math.min(listings.size(), scrollOffset + maxVisibleRows()), listings.size()),
                    contentLeft(), contentBottom() - 9, UiTheme.TEXT_MUTED);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        int bandBottom = Math.min(rowsTop() + maxVisibleRows() * ROW_H, contentBottom());
        if (button == 0
                && mouseX >= contentLeft() && mouseX < contentRight()
                && mouseY >= rowsTop() && mouseY < bandBottom) {
            int index = scrollOffset + (int) ((mouseY - rowsTop()) / ROW_H);
            if (index >= 0 && index < listings().size()) {
                if (index == selected) {
                    buySelected(); // click-again activates
                } else {
                    selected = index;
                    selectedKey = listingKey(listings().get(index));
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
                || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER
                || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE) {
            if (getFocused() == null && selected >= 0) {
                buySelected();
                return true;
            }
            return super.keyPressed(event);
        }
        int max = listings().size() - 1;
        int delta = switch (keyCode) {
            case org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN -> 1;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_UP -> -1;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN -> maxVisibleRows();
            case org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP -> -maxVisibleRows();
            default -> 0;
        };
        if (delta != 0 && max >= 0) {
            selected = selected < 0
                    ? (delta > 0 ? 0 : max)
                    : Math.max(0, Math.min(max, selected + delta));
            if (selected >= 0) {
                selectedKey = listingKey(listings().get(selected));
            }
            ensureSelectedVisible();
            return true;
        }
        return super.keyPressed(event);
    }

    private void ensureSelectedVisible() {
        if (selected < 0) return;
        if (selected < scrollOffset) {
            scrollOffset = selected;
        } else if (selected >= scrollOffset + maxVisibleRows()) {
            scrollOffset = selected - maxVisibleRows() + 1;
        }
    }

    /**
     * Renders an item icon + "Nx name" clipped to {@code maxW}; returns the
     * width consumed so a second price item can follow on the same row.
     */
    private int itemLabel(GuiGraphicsExtractor graphics, int x, int y, int maxW, String itemId, String data, int count) {
        if (maxW <= 0 || itemId == null || itemId.isBlank()) {
            return 0;
        }
        int used = 0;
        ItemStack stack = itemStack(itemId, data);
        if (stack != null && maxW >= 18) {
            graphics.item(stack, x, y + 1);
            used += 18;
        }
        String label = this.font.plainSubstrByWidth(amountOf(itemId, data, count),
                Math.max(0, maxW - used));
        graphics.text(this.font, label, x + used, y + 5, UiTheme.TEXT);
        return used + this.font.width(label);
    }

    private static String amountOf(String itemId, String data, int count) {
        return ItemKind.isCoins(itemId) ? Coins.amount(count).getString() : count + "x " + itemName(itemId, data);
    }

    private static String itemName(String itemId, String data) {
        ItemStack stack = itemStack(itemId, data);
        return stack != null ? stack.getHoverName().getString() : itemId;
    }

    private static ItemStack itemStack(String itemId, String data) {
        if (itemId == null || itemId.isBlank()) {
            return null;
        }
        Identifier rl = Identifier.tryParse(itemId);
        if (rl == null) return null;
        return SavedItemData.item(rl)
                .map(item -> {
                    try {
                        return SavedItemData.stack(net.minecraft.client.Minecraft.getInstance().level.registryAccess(),
                                item, 1, data);
                    } catch (RuntimeException unreadable) {
                        return new ItemStack(item);
                    }
                })
                .orElse(null);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int maxScroll = Math.max(0, listings().size() - maxVisibleRows());
        int next = scrollOffset + (scrollY < 0 ? 1 : -1);
        if (next >= 0 && next <= maxScroll) {
            scrollOffset = next;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
