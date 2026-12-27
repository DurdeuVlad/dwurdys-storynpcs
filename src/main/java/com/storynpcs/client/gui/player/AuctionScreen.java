package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.domain.auction.AuctionListing;
import com.storynpcs.domain.auction.AuctionListing.State;
import com.storynpcs.item.Payment;
import com.storynpcs.network.ServerboundAuctionPayload;
import com.storynpcs.network.ServerboundAuctionPayload.Action;
import com.storynpcs.runtime.auction.AuctionGoods;
import com.storynpcs.runtime.auction.AuctionView.Entry;
import com.storynpcs.runtime.auction.AuctionView.Rules;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;

/** An auctioneer: what other players sell, a page to sell something, and what the player has on sale or can collect. */
public class AuctionScreen extends UiScreen {

    private static final String KEY = "gui.storynpcs.auction.";
    private static final int ROW = 22;
    private static final int LINE = 10;
    private static final int SLOT = 18;
    private static final int COLUMNS = 9;
    private static final int SORT_W = 96;
    private static final int LABEL_W = 76;
    private static final int[] HOURS = {1, 3, 6, 12, 24, 48, 72, 120, 168, 336, 720};
    private static final int SOON = 3_600;

    private enum Page { BUY, SELL, MINE }

    private enum Sort {
        NEWEST, CHEAPEST, CHEAPEST_EACH, ENDS_SOON, NAME;

        String key() { return KEY + "sort." + name().toLowerCase(Locale.ROOT); }
    }

    private final Rules rules;
    /** As the server sent them: what came last is the newest. */
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    private final Map<UUID, Long> until = new HashMap<>();
    /** What the search looks through: everything that the tooltip says, such as the enchantment of a book. */
    private final Map<UUID, String> words = new HashMap<>();
    private final Map<Page, ScrollState> scrolls = new EnumMap<>(Page.class);
    private final Map<Page, UUID> selected = new EnumMap<>(Page.class);

    private Page page;
    private String search = "";
    private Sort sort = Sort.NEWEST;
    private List<Entry> rows = List.of();
    private boolean isBuyArmed;
    private boolean replaced;
    private final Map<Page, FlatButton> tabs = new EnumMap<>(Page.class);

    // what the player is about to sell
    private int slot = -1;
    private ItemStack offered = ItemStack.EMPTY;
    private String count = "";
    private String price = "";
    /** What the price was written for: the next stack of the same keeps it, anything else starts without a price. */
    private ItemStack priced = ItemStack.EMPTY;
    private int hours;
    private EditBox countBox;
    private EditBox priceBox;

    public AuctionScreen(Rules rules, List<Entry> first) {
        super(Component.literal(rules.name()));
        this.rules = rules;
        this.hours = rules.hours();
        for (Page one : Page.values()) scrolls.put(one, new ScrollState());
        first.forEach(this::put);
        page = rules.enabled() ? Page.BUY : Page.MINE;
    }

    private void put(Entry entry) {
        entries.put(entry.id(), entry);
        until.put(entry.id(), System.currentTimeMillis() + entry.secondsLeft() * 1000L);
    }

    public void update(List<Entry> changed, List<UUID> gone) {
        for (Entry entry : changed) {
            if (entry.own() && entry.state() == State.OPEN && !entries.containsKey(entry.id())) choose(-1);
            put(entry);
        }
        for (UUID id : gone) {
            entries.remove(id);
            until.remove(id);
            words.remove(id);
            if (id.equals(selected.get(Page.BUY))) isBuyArmed = false;
        }
        refresh();
    }

    /** The server opens the same window anew, so that closing this one does not close it. */
    public void isReplaced() { replaced = true; }

    @Override
    public void removed() {
        super.removed();
        if (!replaced) send(Action.CLOSE, null);
    }

    private static void send(Action action, UUID id) {
        ClientPacketDistributor.sendToServer(ServerboundAuctionPayload.of(action, id));
    }

    @Override
    protected Component headerNote() {
        return rules.priceItem().isCoins() ? PriceText.coins() : Component.translatable("gui.storynpcs.coins.you_have",
                PriceText.of(rules.priceItem(), Payment.held(minecraft.player, rules.priceItem())));
    }

    // ---- places ----

    private int bodyTop() { return contentTop() + UiTheme.BUTTON_H + UiTheme.PAD_S; }

    private int listTop() { return bodyTop() + (page == Page.BUY ? UiTheme.BUTTON_H + UiTheme.PAD_S : 0); }

    private int rowsShown() { return Math.max(1, (contentBottom() - listTop()) / ROW); }

    private int formX() { return contentLeft() + COLUMNS * SLOT + UiTheme.PAD_M; }

    private int gridBottom() { return bodyTop() + 4 * SLOT + UiTheme.PAD_S; }

    // ---- widgets ----

    @Override
    protected void initContent() {
        List<Page> pages = rules.enabled() ? List.of(Page.values()) : List.of(Page.MINE);
        int width = (contentWidth() - UiTheme.PAD_S * (pages.size() - 1)) / pages.size();
        tabs.clear();
        for (int i = 0; i < pages.size(); i++) {
            Page one = pages.get(i);
            FlatButton tab = FlatButton.of(Component.empty(), contentLeft() + i * (width + UiTheme.PAD_S), contentTop(), width,
                    () -> turnTo(one)).chosen(one == page);
            tabs.put(one, tab);
            addRenderableWidget(tab);
        }
        if (page == Page.BUY) searchRow();
        if (page == Page.SELL) sellForm();
        else scrolls.get(page).setViewportSize(rowsShown());
        switch (page) {
            case BUY -> addFooterAction(Component.translatable(KEY + "buy"), b -> buy());
            case SELL -> addFooterAction(Component.translatable(KEY + "sell"), b -> sell());
            case MINE -> {
                addFooterAction(Component.translatable(KEY + "collect_all"), b -> send(Action.COLLECT_ALL, null));
                addFooterAction(Component.translatable(KEY + "take_back"), b -> takeSelected());
            }
        }
        addFooterAction(Component.translatable("gui.storynpcs.close"), b -> onClose());
    }

    @Override
    protected void postInit() { refresh(); }

    private void turnTo(Page to) {
        page = to;
        isBuyArmed = false;
        hideNotice();
        rebuildWidgets();
    }

    private void searchRow() {
        EditBox box = new EditBox(font, contentLeft(), bodyTop(), contentWidth() - SORT_W - UiTheme.PAD_S, UiTheme.BUTTON_H,
                Component.translatable(KEY + "search"));
        box.setMaxLength(64);
        box.setHint(Component.translatable(KEY + "search").withColor(UiTheme.TEXT_MUTED));
        box.setValue(search);
        box.setResponder(text -> {
            search = text;
            scrolls.get(Page.BUY).scrollTo(0);
            refresh();
        });
        addRenderableWidget(box);
        addRenderableWidget(FlatButton.of(Component.translatable(sort.key()), contentRight() - SORT_W, bodyTop(), SORT_W,
                () -> sortBy(1)).onRightClick(() -> sortBy(-1)));
    }

    private void sortBy(int step) {
        sort = Sort.values()[Math.floorMod(sort.ordinal() + step, Sort.values().length)];
        scrolls.get(Page.BUY).scrollTo(0);
        rebuildWidgets();
    }

    private void sellForm() {
        int x = formX() + LABEL_W;
        int width = contentRight() - x;
        int y = bodyTop() + LINE + UiTheme.PAD_S;
        countBox = number(x, y, width, count, 3, text -> count = text);
        y += UiTheme.BUTTON_H + UiTheme.PAD_S;
        priceBox = number(x, y, width, price, 10, text -> price = text);
        y += UiTheme.BUTTON_H + UiTheme.PAD_S;
        addRenderableWidget(FlatButton.of(duration(hours), x, y, width, () -> longer(1)).onRightClick(() -> longer(-1)));
    }

    private EditBox number(int x, int y, int width, String value, int digits, java.util.function.Consumer<String> write) {
        EditBox box = new EditBox(font, x, y, width, UiTheme.BUTTON_H, Component.empty());
        box.setMaxLength(digits);
        box.setFilter(text -> text.chars().allMatch(c -> c >= '0' && c <= '9'));
        box.setValue(value);
        box.setResponder(text -> {
            write.accept(text);
            refresh();
        });
        addRenderableWidget(box);
        return box;
    }

    private void longer(int step) {
        var choices = new TreeSet<Integer>(List.of(rules.hours(), rules.maxHours()));
        for (int one : HOURS) if (one <= rules.maxHours()) choices.add(one);
        List<Integer> all = List.copyOf(choices);
        hours = all.get(Math.floorMod(all.indexOf(hours) + step, all.size()));
        rebuildWidgets();
    }

    private static Component duration(int hours) {
        if (hours % 24 != 0) return Component.translatable(KEY + "hours", hours);
        return hours == 24 ? Component.translatable(KEY + "day") : Component.translatable(KEY + "days", hours / 24);
    }

    // ---- what is shown ----

    /** After anything changed: the rows, and which buttons make sense. */
    private void refresh() {
        long waiting = entries.values().stream().filter(entry -> entry.own() && entry.state() != State.OPEN).count();
        tabs.forEach((one, tab) -> tab.setMessage(one == Page.MINE && waiting > 0
                ? Component.translatable(KEY + "page.mine_waiting", waiting)
                : Component.translatable(KEY + "page." + one.name().toLowerCase(Locale.ROOT))));
        List<Button> buttons = footerButtons();
        if (page == Page.SELL) {
            if (!buttons.isEmpty()) buttons.getFirst().active = sellProblem() == null;
            return;
        }
        rows = page == Page.BUY ? onSale() : own();
        scrolls.get(page).setContentSize(rows.size());
        if (buttons.isEmpty()) return;
        Entry chosen = chosen();
        if (page == Page.BUY) {
            buttons.getFirst().active = chosen != null && !chosen.own();
            buttons.getFirst().setMessage(Component.translatable(KEY + (isBuyArmed ? "buy.sure" : "buy")));
        } else {
            buttons.getFirst().active = waiting > 0;
            buttons.get(1).active = chosen != null;
            buttons.get(1).setMessage(Component.translatable(KEY + (chosen != null && chosen.state() != State.OPEN ? "collect" : "take_back")));
        }
    }

    private List<Entry> onSale() {
        String[] wanted = search.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Entry> found = new ArrayList<>(entries.values().stream().filter(entry -> entry.inMarket()
                && Stream.of(wanted).allMatch(words(entry)::contains)).toList().reversed());
        Comparator<Entry> order = switch (sort) {
            case NEWEST -> null;
            case CHEAPEST -> Comparator.comparingInt(Entry::price);
            case CHEAPEST_EACH -> Comparator.comparingDouble(AuctionScreen::each);
            case ENDS_SOON -> Comparator.comparingLong(entry -> until.get(entry.id()));
            case NAME -> Comparator.comparing((Entry entry) -> entry.item().getHoverName().getString(), String.CASE_INSENSITIVE_ORDER)
                    .thenComparingDouble(AuctionScreen::each);
        };
        if (order != null) found.sort(order);
        return found;
    }

    /** What can be collected comes first. */
    private List<Entry> own() {
        return entries.values().stream().filter(Entry::own)
                .sorted(Comparator.comparing((Entry entry) -> entry.state() == State.OPEN)
                        .thenComparingLong(entry -> until.get(entry.id()))).toList();
    }

    private static double each(Entry entry) { return (double) entry.price() / entry.item().getCount(); }

    private String words(Entry entry) {
        return words.computeIfAbsent(entry.id(), id -> {
            StringBuilder all = new StringBuilder(AuctionGoods.id(entry.item())).append('\n').append(entry.person());
            for (Component line : entry.item().getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, TooltipFlag.NORMAL)) {
                all.append('\n').append(line.getString());
            }
            return all.toString().toLowerCase(Locale.ROOT);
        });
    }

    private Entry chosen() {
        UUID id = selected.get(page);
        return id == null ? null : rows.stream().filter(entry -> entry.id().equals(id)).findFirst().orElse(null);
    }

    private int secondsLeft(Entry entry) {
        return (int) Math.max(0, (until.get(entry.id()) - System.currentTimeMillis()) / 1000);
    }

    // ---- buying and collecting ----

    private void buy() {
        Entry entry = chosen();
        if (entry == null) return;
        if (!isBuyArmed && Payment.held(minecraft.player, entry.priceItem()) >= entry.price()) {
            isBuyArmed = true;
            showNotice(Component.translatable(KEY + "buy.confirm", named(entry), PriceText.of(entry.priceItem(), entry.price())));
        } else {
            isBuyArmed = false;
            hideNotice();
            send(Action.BUY, entry.id());
        }
        refresh();
    }

    private static Component named(Entry entry) { return named(entry.item()); }

    private static Component named(ItemStack stack) {
        return stack.getCount() == 1 ? stack.getHoverName()
                : Component.translatable("gui.storynpcs.price", stack.getCount(), stack.getHoverName());
    }

    private void takeSelected() {
        Entry entry = chosen();
        if (entry != null) send(entry.state() == State.OPEN ? Action.CANCEL : Action.COLLECT, entry.id());
    }

    private void select(Entry entry) {
        if (entry.id().equals(selected.get(page))) return;
        selected.put(page, entry.id());
        isBuyArmed = false;
        hideNotice();
        refresh();
    }

    // ---- selling ----

    private void choose(int slot) {
        this.slot = slot;
        offered = slot < 0 ? ItemStack.EMPTY : minecraft.player.getInventory().getNonEquipmentItems().get(slot).copy();
        count = offered.isEmpty() ? "" : String.valueOf(offered.getCount());
        if (!offered.isEmpty() && !ItemStack.isSameItemSameComponents(offered, priced)) {
            priced = offered;
            price = "";
        }
        if (page != Page.SELL) return;
        if (priceBox != null) priceBox.setValue(price);
        if (countBox != null) countBox.setValue(count);
        refresh();
    }

    /** The thing in the slot can be used up or dropped while the window is open. */
    @Override
    public void tick() {
        super.tick();
        if (slot >= 0) {
            ItemStack now = minecraft.player.getInventory().getNonEquipmentItems().get(slot);
            if (!ItemStack.isSameItemSameComponents(now, offered)) choose(-1);
            else if (now.getCount() != offered.getCount()) offered = now.copy();
        }
        if (page == Page.SELL) refresh();
    }

    private static int read(String number) {
        try {
            return number.isEmpty() ? 0 : Integer.parseInt(number);
        } catch (NumberFormatException tooLarge) {
            return Integer.MAX_VALUE;
        }
    }

    /** What is still missing, or null when it can be sold. */
    private Component sellProblem() {
        long taken = entries.values().stream().filter(entry -> entry.own() && entry.state() != State.SOLD).count();
        if (taken >= rules.places()) return Component.translatable("message.storynpcs.auction.no_place", rules.places());
        if (offered.isEmpty()) return Component.translatable(KEY + "choose_item");
        var refusal = AuctionGoods.refusal(offered, rules.priceItem(), rules.accepts(), rules.blocked());
        if (refusal.isPresent()) return Component.translatable("message.storynpcs.auction." + refusal.get());
        int many = read(count);
        if (many < 1 || many > offered.getCount()) return Component.translatable(KEY + "choose_count", offered.getCount());
        if (price.isEmpty()) return Component.translatable(KEY + "choose_price");
        int asked = read(price);
        if (asked < rules.minPrice() || asked > rules.maxPrice()) {
            return Component.translatable("message.storynpcs.auction.price", rules.minPrice(), rules.maxPrice());
        }
        return Payment.missing(minecraft.player, rules.priceItem(), AuctionListing.fee(asked, rules.listingFeePercent())).orElse(null);
    }

    private void sell() {
        if (sellProblem() != null) return;
        ClientPacketDistributor.sendToServer(ServerboundAuctionPayload.sell(AuctionGoods.id(offered), slot, read(count), read(price), hours));
    }

    // ---- mouse and keys ----

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (button == 0 && page == Page.SELL) {
            int at = slotAt(mouseX, mouseY);
            if (at >= 0 && !minecraft.player.getInventory().getNonEquipmentItems().get(at).isEmpty()) {
                choose(at);
                return true;
            }
        } else if (button == 0) {
            Entry entry = rowAt(mouseX, mouseY);
            if (entry != null) {
                select(entry);
                setFocused(null);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private Entry rowAt(double mouseX, double mouseY) {
        if (page == Page.SELL || mouseX < contentLeft() || mouseX >= contentRight() || mouseY < listTop()) return null;
        int row = (int) (mouseY - listTop()) / ROW;
        int index = scrolls.get(page).offset() + row;
        return row < rowsShown() && index < rows.size() ? rows.get(index) : null;
    }

    /** The slot of the inventory, whose last row is the one in the hands as in every other window. */
    private int slotAt(double mouseX, double mouseY) {
        int column = (int) Math.floor((mouseX - contentLeft()) / SLOT);
        if (column < 0 || column >= COLUMNS) return -1;
        for (int row = 0; row < 4; row++) {
            int top = slotTop(row);
            if (mouseY >= top && mouseY < top + SLOT) return row == 3 ? column : COLUMNS * (row + 1) + column;
        }
        return -1;
    }

    private int slotTop(int row) { return bodyTop() + row * SLOT + (row == 3 ? UiTheme.PAD_S : 0); }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return page != Page.SELL && scrolls.get(page).wheel(scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        int step = switch (keyCode) {
            case GLFW.GLFW_KEY_DOWN -> 1;
            case GLFW.GLFW_KEY_UP -> -1;
            case GLFW.GLFW_KEY_PAGE_DOWN -> rowsShown();
            case GLFW.GLFW_KEY_PAGE_UP -> -rowsShown();
            default -> 0;
        };
        if (step == 0 || page == Page.SELL || rows.isEmpty()) return super.keyPressed(event);
        Entry now = chosen();
        int at = now == null ? (step > 0 ? 0 : rows.size() - 1) : Math.clamp(rows.indexOf(now) + step, 0, rows.size() - 1);
        select(rows.get(at));
        ScrollState scroll = scrolls.get(page);
        if (at < scroll.offset()) scroll.scrollTo(at);
        else if (at >= scroll.offset() + rowsShown()) scroll.scrollTo(at - rowsShown() + 1);
        return true;
    }

    // ---- drawing ----

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (page == Page.SELL) {
            renderSelling(graphics, mouseX, mouseY);
            return;
        }
        if (rows.isEmpty()) {
            Component empty = Component.translatable(KEY + (page == Page.MINE ? rules.enabled() ? "empty.mine" : "empty.off"
                    : search.isBlank() ? "empty.buy" : "empty.search"));
            int y = listTop() + UiTheme.PAD_M;
            for (var line : font.split(empty, contentWidth() - UiTheme.PAD_L * 2)) {
                graphics.centeredText(font, line, panelX + panelW / 2, y, UiTheme.TEXT_MUTED);
                y += LINE;
            }
            return;
        }
        ScrollState scroll = scrolls.get(page);
        Entry over = rowAt(mouseX, mouseY);
        for (int i = 0; i < rowsShown() && scroll.offset() + i < rows.size(); i++) {
            Entry entry = rows.get(scroll.offset() + i);
            renderRow(graphics, entry, listTop() + i * ROW, entry == over);
        }
        if (scroll.scrollable()) renderBar(graphics, scroll);
        if (over != null && mouseX < contentLeft() + SLOT + UiTheme.PAD_XS) explain(graphics, over.item(), mouseX, mouseY);
    }

    private void explain(GuiGraphicsExtractor graphics, ItemStack stack, int mouseX, int mouseY) {
        graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY);
    }

    private void renderRow(GuiGraphicsExtractor graphics, Entry entry, int top, boolean isOver) {
        int left = contentLeft();
        int right = contentRight() - UiTheme.PAD_S;
        if (entry.id().equals(selected.get(page))) graphics.fill(left, top, contentRight(), top + ROW, UiTheme.ROW_SELECTED);
        else if (isOver) graphics.fill(left, top, contentRight(), top + ROW, UiTheme.ROW_HOVER);
        graphics.item(entry.item(), left + 2, top + 3);
        graphics.itemDecorations(font, entry.item(), left + 2, top + 3);

        boolean isMine = page == Page.MINE;
        Component cost = isMine && entry.state() == State.RETURNED ? Component.empty()
                : isMine ? Component.translatable(KEY + "you_get", PriceText.of(entry.priceItem(), entry.proceeds()))
                : PriceText.of(entry.priceItem(), entry.price());
        boolean canPay = isMine || entry.own() || Payment.held(minecraft.player, entry.priceItem()) >= entry.price();
        int costW = font.width(cost);
        graphics.text(font, cost, right - costW, top + 2, canPay ? UiTheme.WARNING : UiTheme.DANGER);
        int secondW = 0;
        if (!isMine && entry.item().getCount() > 1) {
            Component each = Component.translatable(KEY + "each", amount(each(entry)));
            secondW = font.width(each);
            graphics.text(font, each, right - secondW, top + 12, UiTheme.TEXT_MUTED);
        }

        int x = left + SLOT + UiTheme.PAD_S;
        draw(graphics, entry.item().getHoverName(), x, top + 2, right - costW - UiTheme.PAD_M - x,
                entry.state() == State.OPEN ? UiTheme.TEXT : UiTheme.SUCCESS);
        int seconds = secondsLeft(entry);
        Component time = BoardTime.of(seconds);
        Component about = switch (entry.state()) {
            case SOLD -> Component.translatable(KEY + "sold_to", entry.person());
            case RETURNED -> Component.translatable(KEY + "came_back");
            case OPEN -> isMine ? Component.translatable(KEY + "time_left", time)
                    : entry.own() ? Component.translatable(KEY + "yours", time)
                    : Component.translatable(KEY + "by", entry.person(), time);
        };
        draw(graphics, about, x, top + 12, right - secondW - UiTheme.PAD_M - x,
                entry.state() == State.OPEN && seconds < SOON ? UiTheme.WARNING : UiTheme.TEXT_MUTED);
    }

    /** With one digit behind the point when it needs one. */
    private static String amount(double each) {
        return String.format(Locale.ROOT, each == Math.rint(each) ? "%,.0f" : "%,.1f", each);
    }

    private void draw(GuiGraphicsExtractor graphics, Component text, int x, int y, int room, int color) {
        String all = text.getString();
        if (font.width(all) > room) all = font.plainSubstrByWidth(all, Math.max(0, room - font.width("…"))) + "…";
        graphics.text(font, all, x, y, color);
    }

    private void renderBar(GuiGraphicsExtractor graphics, ScrollState scroll) {
        int x = contentRight() + 2;
        int room = rowsShown() * ROW;
        int size = Math.max(8, room * scroll.viewportSize() / scroll.contentSize());
        int at = listTop() + (room - size) * scroll.offset() / Math.max(1, scroll.maxOffset());
        graphics.fill(x, listTop(), x + 3, listTop() + room, UiTheme.FIELD_BG);
        graphics.fill(x, at, x + 3, at + size, UiTheme.CONTROL_BORDER);
    }

    private void renderSelling(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        var items = minecraft.player.getInventory().getNonEquipmentItems();
        int over = slotAt(mouseX, mouseY);
        for (int row = 0; row < 4; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                int index = row == 3 ? column : COLUMNS * (row + 1) + column;
                int x = contentLeft() + column * SLOT;
                int y = slotTop(row);
                graphics.fill(x, y, x + SLOT - 1, y + SLOT - 1, index == slot ? UiTheme.CONTROL_CHOSEN
                        : index == over ? UiTheme.CONTROL_HOVER : UiTheme.FIELD_BG);
                graphics.outline(x, y, SLOT, SLOT, index == slot ? UiTheme.ACCENT : UiTheme.BORDER);
                ItemStack stack = items.get(index);
                graphics.item(stack, x + 1, y + 1);
                graphics.itemDecorations(font, stack, x + 1, y + 1);
            }
        }
        int x = formX();
        int y = bodyTop();
        draw(graphics, offered.isEmpty() ? Component.translatable(KEY + "nothing_chosen") : offered.getHoverName(), x, y,
                contentRight() - x, offered.isEmpty() ? UiTheme.TEXT_MUTED : UiTheme.WARNING);
        y += LINE + UiTheme.PAD_S + 3;
        for (String label : List.of("count", "price", "time")) {
            draw(graphics, Component.translatable(KEY + label), x, y, LABEL_W - UiTheme.PAD_XS, UiTheme.TEXT_MUTED);
            y += UiTheme.BUTTON_H + UiTheme.PAD_S;
        }
        renderSummary(graphics, Math.max(y, gridBottom()) + UiTheme.PAD_S);
        if (over >= 0 && !items.get(over).isEmpty()) explain(graphics, items.get(over), mouseX, mouseY);
    }

    private void renderSummary(GuiGraphicsExtractor graphics, int y) {
        Component problem = sellProblem();
        if (problem != null) y = line(graphics, problem, y, offered.isEmpty() ? UiTheme.TEXT_MUTED : UiTheme.DANGER);
        int asked = read(price);
        if (!offered.isEmpty() && asked >= rules.minPrice() && asked <= rules.maxPrice()) {
            int fee = AuctionListing.fee(asked, rules.saleFeePercent());
            y = line(graphics, fee == 0 ? Component.translatable(KEY + "you_get", PriceText.of(rules.priceItem(), asked))
                    : Component.translatable(KEY + "you_get_after_fee", PriceText.of(rules.priceItem(), asked - fee),
                            PriceText.of(rules.priceItem(), fee)), y, UiTheme.SUCCESS);
            int first = AuctionListing.fee(asked, rules.listingFeePercent());
            if (first > 0) y = line(graphics, Component.translatable(KEY + "pay_first", PriceText.of(rules.priceItem(), first)), y, UiTheme.WARNING);
        }
        if (!offered.isEmpty()) {
            var cheapest = entries.values().stream().filter(entry -> entry.inMarket() && !entry.own()
                            && entry.priceItem().equals(rules.priceItem()) && ItemStack.isSameItemSameComponents(entry.item(), offered))
                    .mapToDouble(AuctionScreen::each).min();
            y = line(graphics, cheapest.isPresent() ? Component.translatable(KEY + "others_ask", amount(cheapest.getAsDouble()))
                    : Component.translatable(KEY + "nobody_else"), y, UiTheme.TEXT_MUTED);
        }
        long taken = entries.values().stream().filter(entry -> entry.own() && entry.state() != State.SOLD).count();
        line(graphics, Component.translatable(KEY + "places", taken, rules.places()), y, UiTheme.TEXT_MUTED);
    }

    private int line(GuiGraphicsExtractor graphics, Component text, int y, int color) {
        for (var part : font.split(text, contentWidth())) {
            if (y + LINE > contentBottom()) return y;
            graphics.text(font, part, contentLeft(), y, color);
            y += LINE;
        }
        return y;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
