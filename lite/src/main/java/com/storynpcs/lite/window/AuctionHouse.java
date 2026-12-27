package com.storynpcs.lite.window;

import com.storynpcs.domain.auction.AuctionListing;
import com.storynpcs.domain.auction.AuctionListing.State;
import com.storynpcs.item.Payment;
import com.storynpcs.network.ClientboundAuctionPayload;
import com.storynpcs.network.ServerboundAuctionPayload;
import com.storynpcs.network.ServerboundAuctionPayload.Action;
import com.storynpcs.runtime.auction.AuctionGoods;
import com.storynpcs.runtime.auction.AuctionView.Entry;
import com.storynpcs.runtime.auction.AuctionView.Rules;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;

/** An auctioneer as a chest: what is on sale, something of one's own to sell, and what the player sells or can collect. */
final class AuctionHouse extends Chest {
    private static final String KEY = "gui.storynpcs.auction.";
    private static final int ROWS = 6;
    private static final int ON_A_PAGE = 4 * WIDTH;
    private static final int LAST_ROW = (ROWS - 1) * WIDTH;
    private static final int NEW_TIMES_TICKS = 200;
    private static final int SOON = 3_600;
    private static final int[] HOURS = {1, 3, 6, 12, 24, 48, 72, 120, 168, 336, 720};
    /** Those who are at an auctioneer, also while they write a price in another window. */
    private static final Map<UUID, AuctionHouse> OPEN = new HashMap<>();

    private enum Page {
        BUY(Items.GOLD_INGOT), SELL(Items.WRITABLE_BOOK), MINE(Items.CHEST);

        final Item icon;

        Page(Item icon) { this.icon = icon; }
    }

    private enum Sort { NEWEST, CHEAPEST, CHEAPEST_EACH, ENDS_SOON, NAME }

    private final Answers answers;
    private final Rules rules;
    /** As the server sent them: what came last is the newest. */
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    private final Map<UUID, Long> until = new HashMap<>();
    private final Map<UUID, String> searched = new HashMap<>();
    private Page page;
    private int turned;
    private String search = "";
    private Sort sort = Sort.NEWEST;
    /** What the first click asked about: the second one buys it. */
    private UUID armed;
    /** Whether another window of this one is on the screen, so that the auctioneer goes on. */
    private boolean isWriting;

    private AuctionHouse(ServerPlayer player, Answers answers, Rules rules) {
        super(player, Component.literal(rules.name()), ROWS);
        this.answers = answers;
        this.rules = rules;
        page = rules.enabled() ? Page.BUY : Page.MINE;
    }

    static void show(ServerPlayer player, Answers answers, ClientboundAuctionPayload payload) {
        AuctionHouse house = OPEN.get(player.getUUID());
        if (payload.rules().isPresent()) {
            // The old chest closes when the new one opens, which must not close the auctioneer.
            if (house != null) house.isWriting = true;
            house = new AuctionHouse(player, answers, payload.rules().get());
            OPEN.put(player.getUUID(), house);
            house.update(payload);
            house.open();
        } else if (house != null) {
            house.update(payload);
            if (!house.isWriting) house.redraw();
        }
    }

    static void tick(ServerPlayer player, int tick) {
        if ((tick + player.getId()) % NEW_TIMES_TICKS != 0) return;
        AuctionHouse open = open(player, AuctionHouse.class);
        if (open != null) open.redraw();
    }

    static void forget(ServerPlayer player) { OPEN.remove(player.getUUID()); }

    private void update(ClientboundAuctionPayload payload) {
        for (Entry entry : payload.entries()) {
            entries.put(entry.id(), entry);
            until.put(entry.id(), System.currentTimeMillis() + entry.secondsLeft() * 1000L);
        }
        for (UUID id : payload.gone()) {
            entries.remove(id);
            until.remove(id);
            searched.remove(id);
        }
    }

    @Override protected void closed() {
        if (isWriting) return;
        OPEN.remove(player.getUUID(), this);
        send(Action.CLOSE, null);
    }

    private void send(Action action, UUID id) { answers.send(player, ServerboundAuctionPayload.of(action, id)); }

    /** Another window in front of this one, which has to lead {@link #back}. */
    private void write(Window window) {
        isWriting = true;
        player.getBukkitEntity().closeInventory();
        window.open();
    }

    private void back() {
        Window.close(player);
        open();
        isWriting = false;
    }

    // ---- what there is to see ----

    @Override protected void fill() {
        List<Page> pages = rules.enabled() ? List.of(Page.values()) : List.of(Page.MINE);
        for (int i = 0; i < pages.size(); i++) putTab(1 + i * 2, pages.get(i));
        put(7, picture(new ItemStack(Items.BUNDLE), purse(rules.priceItem()), List.of()), null);
        putClose(LAST_ROW + WIDTH / 2);
        if (page == Page.SELL) {
            fillSelling();
            return;
        }
        List<Entry> rows = page == Page.BUY ? onSale() : own();
        int pagesOfRows = Math.max(1, (rows.size() + ON_A_PAGE - 1) / ON_A_PAGE);
        turned = Math.clamp(turned, 0, pagesOfRows - 1);
        for (int i = 0; i < ON_A_PAGE && turned * ON_A_PAGE + i < rows.size(); i++) putEntry(WIDTH + i, rows.get(turned * ON_A_PAGE + i));
        if (rows.isEmpty()) {
            List<Component> why = wrapped(text(page == Page.MINE ? rules.enabled() ? "empty.mine" : "empty.off"
                    : search.isBlank() ? "empty.buy" : "empty.search"), ChatFormatting.GRAY);
            put(2 * WIDTH + WIDTH / 2, picture(new ItemStack(Items.PAPER), why.getFirst(), why.subList(1, why.size())), null);
        }
        if (turned > 0) putArrow(LAST_ROW, "lite.previous", turned, pagesOfRows, -1);
        if (turned < pagesOfRows - 1) putArrow(LAST_ROW + WIDTH - 1, "lite.next", turned + 2, pagesOfRows, 1);
        if (page == Page.BUY) {
            List<Component> now = new ArrayList<>();
            if (!search.isBlank()) now.add(Component.literal("\"" + search + "\"").withStyle(ChatFormatting.YELLOW));
            put(LAST_ROW + 2, picture(new ItemStack(Items.SPYGLASS), text("search").withStyle(ChatFormatting.WHITE), now), this::search);
            List<Component> sorts = new ArrayList<>();
            for (Sort one : Sort.values()) {
                sorts.add(Component.literal(one == sort ? "\u25b6 " : "   ").append(name(one))
                        .withStyle(one == sort ? ChatFormatting.YELLOW : ChatFormatting.DARK_GRAY));
            }
            int slot = LAST_ROW + WIDTH - 3;
            put(slot, picture(new ItemStack(Items.HOPPER), name(sort).withStyle(ChatFormatting.WHITE), sorts), () -> sortBy(1));
            onRightClick(slot, () -> sortBy(-1));
        } else if (waiting() > 0) {
            put(LAST_ROW + 2, picture(new ItemStack(Items.HOPPER), text("collect_all").withStyle(ChatFormatting.GREEN), List.of()),
                    () -> send(Action.COLLECT_ALL, null));
        }
    }

    private void putTab(int slot, Page one) {
        ItemStack icon = plain(new ItemStack(one.icon));
        if (one == page) icon.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        MutableComponent name = one == Page.MINE && waiting() > 0 ? text("page.mine_waiting", waiting())
                : text("page." + one.name().toLowerCase(Locale.ROOT));
        put(slot, picture(icon, name.withStyle(one == page ? ChatFormatting.YELLOW : ChatFormatting.WHITE), List.of()), () -> {
            page = one;
            turned = 0;
            armed = null;
            redraw();
        });
    }

    private void putArrow(int slot, String key, int to, int of, int by) {
        put(slot, picture(new ItemStack(Items.ARROW), Component.translatable("gui.storynpcs." + key, to, of), List.of()), () -> {
            turned += by;
            armed = null;
            redraw();
        });
    }

    private void putEntry(int slot, Entry entry) {
        boolean isMine = page == Page.MINE;
        int seconds = secondsLeft(entry);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.empty());
        if (isMine) {
            if (entry.state() != State.RETURNED) {
                lines.add(text("you_get", money(entry, entry.proceeds())).withStyle(ChatFormatting.GOLD));
            }
        } else {
            boolean canPay = entry.own() || canPay(entry);
            lines.add(money(entry, entry.price()).copy().withStyle(canPay ? ChatFormatting.GOLD : ChatFormatting.RED));
            if (entry.item().getCount() > 1) lines.add(text("each", amount(each(entry))).withStyle(ChatFormatting.GRAY));
        }
        lines.add((switch (entry.state()) {
            case SOLD -> text("sold_to", entry.person());
            case RETURNED -> text("came_back");
            case OPEN -> isMine ? text("time_left", time(seconds))
                    : entry.own() ? text("yours", time(seconds)) : text("by", entry.person(), time(seconds));
        }).withStyle(entry.state() != State.OPEN ? ChatFormatting.GREEN : seconds < SOON ? ChatFormatting.YELLOW : ChatFormatting.GRAY));
        Runnable click = null;
        if (isMine) {
            boolean isOpen = entry.state() == State.OPEN;
            lines.add(does("click", text(isOpen ? "take_back" : "collect")));
            click = () -> send(isOpen ? Action.CANCEL : Action.COLLECT, entry.id());
        } else if (!entry.own()) {
            boolean isArmed = entry.id().equals(armed);
            lines.add(isArmed ? does("click", text("buy.sure").withStyle(ChatFormatting.GREEN)) : does("click", text("buy")));
            click = () -> buy(entry);
            if (isArmed) lines.addAll(wrapped(text("buy.confirm", named(entry.item()), money(entry, entry.price())), ChatFormatting.GREEN));
        }
        put(slot, picture(entry.item(), null, lines), click);
    }

    private void buy(Entry entry) {
        if (canPay(entry) && !entry.id().equals(armed)) {
            armed = entry.id();
        } else {
            armed = null;
            send(Action.BUY, entry.id());
        }
        redraw();
    }

    private boolean canPay(Entry entry) { return Payment.held(player, entry.priceItem()) >= entry.price(); }

    // ---- which, and in what order ----

    private List<Entry> onSale() {
        String[] wanted = search.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Entry> found = new ArrayList<>(entries.values().stream().filter(entry -> entry.inMarket()
                && Stream.of(wanted).allMatch(wordsOf(entry)::contains)).toList().reversed());
        Comparator<Entry> order = switch (sort) {
            case NEWEST -> null;
            case CHEAPEST -> Comparator.comparingInt(Entry::price);
            case CHEAPEST_EACH -> Comparator.comparingDouble(AuctionHouse::each);
            case ENDS_SOON -> Comparator.comparingLong(entry -> until.get(entry.id()));
            case NAME -> Comparator.comparing((Entry entry) -> words(entry.item().getHoverName()), String.CASE_INSENSITIVE_ORDER)
                    .thenComparingDouble(AuctionHouse::each);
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

    private long waiting() { return entries.values().stream().filter(entry -> entry.own() && entry.state() != State.OPEN).count(); }

    /** Everything that the item says about itself, such as the enchantment of a book. */
    private String wordsOf(Entry entry) {
        return searched.computeIfAbsent(entry.id(), id -> {
            StringBuilder all = new StringBuilder(AuctionGoods.id(entry.item())).append('\n').append(entry.person());
            for (Component line : entry.item().getTooltipLines(Item.TooltipContext.of(player.level()), player, TooltipFlag.NORMAL)) {
                all.append('\n').append(words(line));
            }
            return all.toString().toLowerCase(Locale.ROOT);
        });
    }

    private void sortBy(int step) {
        sort = Sort.values()[Math.floorMod(sort.ordinal() + step, Sort.values().length)];
        turned = 0;
        redraw();
    }

    private void search() {
        write(new Window(player, text("search")).line("search", text("search"), search, 64)
                .exit(Component.translatable("gui.done"), answer -> {
                    search = answer == null || answer.getText("search") == null ? "" : answer.getText("search");
                    turned = 0;
                    back();
                }));
    }

    // ---- selling ----

    private void fillSelling() {
        long taken = entries.values().stream().filter(entry -> entry.own() && entry.state() != State.SOLD).count();
        boolean isFull = taken >= rules.places();
        put(2 * WIDTH + WIDTH / 2, picture(new ItemStack(isFull ? Items.BARRIER : Items.WRITABLE_BOOK),
                isFull ? Component.translatable("message.storynpcs.auction.no_place", rules.places()).withStyle(ChatFormatting.RED)
                        : text("choose_item").withStyle(ChatFormatting.YELLOW),
                List.of(text("places", taken, rules.places()).withStyle(ChatFormatting.GRAY))), null);
    }

    @Override protected void ownItem(int slot) {
        if (page != Page.SELL || slot < 0 || slot >= player.getInventory().getNonEquipmentItems().size()) return;
        ItemStack offered = player.getInventory().getNonEquipmentItems().get(slot).copy();
        if (!offered.isEmpty()) new Offer(slot, offered).ask(null);
    }

    /** Something that the player is about to sell: first how many and for what, then what comes of it. */
    private final class Offer {
        private final int slot;
        private final ItemStack item;
        private String count;
        private String price = "";
        private int hours = rules.hours();

        Offer(int slot, ItemStack item) {
            this.slot = slot;
            this.item = item;
            count = String.valueOf(item.getCount());
        }

        void ask(Component problem) {
            Window window = new Window(player, text("sell")).say(named(item).copy().withStyle(ChatFormatting.YELLOW));
            var refusal = AuctionGoods.refusal(item, rules.priceItem(), rules.accepts(), rules.blocked());
            if (refusal.isPresent()) {
                window.say(Component.translatable("message.storynpcs.auction." + refusal.get()).withStyle(ChatFormatting.RED));
                write(window.exit(Component.translatable("gui.storynpcs.player_mail.back"), AuctionHouse.this::back));
                return;
            }
            entries.values().stream().filter(entry -> entry.inMarket() && !entry.own()
                            && entry.priceItem().equals(rules.priceItem()) && ItemStack.isSameItemSameComponents(entry.item(), item))
                    .mapToDouble(AuctionHouse::each).min().ifPresentOrElse(
                            each -> window.say(text("others_ask", amount(each)).withStyle(ChatFormatting.GRAY)),
                            () -> window.say(text("nobody_else").withStyle(ChatFormatting.GRAY)));
            if (problem != null) window.say(problem.copy().withStyle(ChatFormatting.RED));
            if (item.getCount() > 1) window.line("count", text("count"), count, 3);
            Map<String, Component> times = new LinkedHashMap<>();
            for (int one : times()) times.put(String.valueOf(one), duration(one));
            window.say(purse(rules.priceItem())).line("price", text("price"), price, 10)
                    .choice("hours", text("time"), times, String.valueOf(hours))
                    .button(text("sell").withStyle(ChatFormatting.GREEN), null, answer -> {
                        if (item.getCount() > 1) count = answer.getText("count").trim();
                        price = answer.getText("price").trim();
                        hours = read(answer.getText("hours"));
                        Component wrong = problem();
                        if (wrong != null) ask(wrong);
                        else confirm();
                    });
            write(window.exit(Component.translatable("gui.storynpcs.player_mail.back"), AuctionHouse.this::back));
        }

        private Component problem() {
            int many = read(count), asked = read(price);
            if (many < 1 || many > item.getCount()) return text("choose_count", item.getCount());
            if (price.isEmpty()) return text("choose_price");
            if (asked < rules.minPrice() || asked > rules.maxPrice()) {
                return Component.translatable("message.storynpcs.auction.price", rules.minPrice(), rules.maxPrice());
            }
            return Payment.missing(player, rules.priceItem(), AuctionListing.fee(asked, rules.listingFeePercent())).orElse(null);
        }

        private void confirm() {
            int asked = read(price);
            int fee = AuctionListing.fee(asked, rules.saleFeePercent());
            int first = AuctionListing.fee(asked, rules.listingFeePercent());
            Window window = new Window(player, text("sell"))
                    .say(named(item.copyWithCount(read(count))).copy().withStyle(ChatFormatting.YELLOW))
                    .say(Component.empty().append(money(asked)).append(", ").append(duration(hours)))
                    .say((fee == 0 ? text("you_get", money(asked)) : text("you_get_after_fee", money(asked - fee), money(fee)))
                            .withStyle(ChatFormatting.GREEN));
            if (first > 0) window.say(text("pay_first", money(first)).withStyle(ChatFormatting.YELLOW));
            window.button(text("sell").withStyle(ChatFormatting.GREEN), () -> {
                // The auctioneer checks everything again: what is in the slot can be used up by now.
                answers.send(player, ServerboundAuctionPayload.sell(AuctionGoods.id(item), slot, read(count), asked, hours));
                back();
            }).exit(Component.translatable("gui.storynpcs.player_mail.back"), () -> ask(null)).open();
        }
    }

    private TreeSet<Integer> times() {
        var choices = new TreeSet<>(List.of(rules.maxHours()));
        choices.add(rules.hours());
        for (int one : HOURS) if (one <= rules.maxHours()) choices.add(one);
        return choices;
    }

    // ---- words ----

    private static MutableComponent text(String key, Object... with) { return Component.translatable(KEY + key, with); }

    private static MutableComponent name(Sort one) { return text("sort." + one.name().toLowerCase(Locale.ROOT)); }

    private Component money(int count) { return com.storynpcs.lite.window.Items.price(player, rules.priceItem(), count); }

    private Component money(Entry entry, int count) { return com.storynpcs.lite.window.Items.price(player, entry.priceItem(), count); }

    private int secondsLeft(Entry entry) { return (int) Math.max(0, (until.get(entry.id()) - System.currentTimeMillis()) / 1000); }

    private static double each(Entry entry) { return (double) entry.price() / entry.item().getCount(); }

    /** With one digit behind the point when it needs one. */
    private static String amount(double each) { return String.format(Locale.ROOT, each == Math.rint(each) ? "%,.0f" : "%,.1f", each); }

    private static Component named(ItemStack stack) {
        return stack.getCount() == 1 ? stack.getHoverName()
                : Component.translatable("gui.storynpcs.price", stack.getCount(), stack.getHoverName());
    }

    private static Component duration(int hours) {
        if (hours % 24 != 0) return text("hours", hours);
        return hours == 24 ? text("day") : text("days", hours / 24);
    }

    private static int read(String number) {
        if (number == null || number.isEmpty() || !number.chars().allMatch(c -> c >= '0' && c <= '9')) return 0;
        try {
            return Integer.parseInt(number);
        } catch (NumberFormatException tooLarge) {
            return Integer.MAX_VALUE;
        }
    }
}
