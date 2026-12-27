package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.domain.board.BoardBook.State;
import com.storynpcs.network.ServerboundBoardPayload;
import com.storynpcs.network.ServerboundBoardPayload.Action;
import com.storynpcs.runtime.board.BoardView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** A quest board: the tasks of the player, what they pay, and the chest behind the last of them. */
public class BoardScreen extends UiScreen {

    private static final String KEY = "gui.storynpcs.board.";
    private static final int LINE = 10;
    private static final int BUTTON_W = 82;
    private static final int ICON = 16;
    private static final int CHEST_H = 22;
    private static final int GAP = 3;

    private BoardView view;
    private long until;
    private final ScrollState scroll = new ScrollState();
    /** The task whose button to give it up was pressed once. */
    private String armed;
    private boolean asked;

    public BoardScreen(BoardView view) {
        super(Component.literal(view.name()));
        take(view);
    }

    public boolean shows(String board) { return view.id().equals(board); }

    public void update(BoardView view) {
        take(view);
        armed = null;
        rebuildWidgets();
    }

    private void take(BoardView view) {
        this.view = view;
        until = System.currentTimeMillis() + view.secondsLeft() * 1000L;
        asked = false;
    }

    private void send(Action action, String task) {
        hideNotice();
        ClientPacketDistributor.sendToServer(new ServerboundBoardPayload(action, view.id(), task));
    }

    // ---- places ----

    private int headH() { return LINE * (1 + about().size()) + UiTheme.PAD_XS; }

    private List<FormattedCharSequence> about() {
        var lines = view.about().isBlank() ? List.<FormattedCharSequence>of()
                : font.split(Component.literal(view.about()), contentWidth());
        return lines.subList(0, Math.min(2, lines.size()));
    }

    private boolean hasChest() { return !view.chest().isEmpty(); }

    private int listTop() { return contentTop() + headH(); }

    private int listBottom() { return contentBottom() - (hasChest() ? CHEST_H + UiTheme.PAD_XS : 0); }

    private int textX() { return contentLeft() + ICON + UiTheme.PAD_M; }

    private int textW() { return contentRight() - BUTTON_W - UiTheme.PAD_M - textX(); }

    /** One line for the name, then what there is to do and what it pays, as many lines as they need. */
    private List<Text> texts(BoardView.Task task) {
        List<Text> out = new ArrayList<>();
        boolean done = task.state() == State.DONE;
        for (var step : task.steps()) {
            MutableComponent text = step.text().copy();
            if (step.required() > 1) text.append(Component.literal("  " + step.current() + "/" + step.required()));
            add(out, text, done || step.current() >= step.required() ? UiTheme.SUCCESS : UiTheme.TEXT);
        }
        if (task.timeLimitSeconds() > 0 && !done) {
            add(out, Component.translatable(KEY + "time_limit", time(task.timeLimitSeconds())), UiTheme.WARNING);
        }
        if (!task.rewards().isEmpty()) {
            MutableComponent rewards = Component.empty();
            for (Component reward : task.rewards()) {
                if (!rewards.getSiblings().isEmpty()) rewards.append(", ");
                rewards.append(Component.literal(reward.getString().strip()));
            }
            add(out, Component.translatable(KEY + "pays", rewards), done ? UiTheme.TEXT_DISABLED : UiTheme.TEXT_MUTED);
        }
        return out;
    }

    private record Text(FormattedCharSequence line, int color) {}

    private void add(List<Text> out, Component text, int color) {
        font.split(text, textW()).forEach(line -> out.add(new Text(line, color)));
    }

    private int height(BoardView.Task task) {
        return Math.max(2 * (UiTheme.BUTTON_H + UiTheme.PAD_XS), LINE * (1 + texts(task).size())) + 2 * UiTheme.PAD_XS;
    }

    /** The tasks that fit, with the height at which each of them begins. */
    private List<Integer> tops() {
        List<Integer> tops = new ArrayList<>();
        int y = listTop();
        for (int i = scroll.offset(); i < view.tasks().size(); i++) {
            int h = height(view.tasks().get(i));
            if (y + h > listBottom() && !tops.isEmpty()) break;
            tops.add(y);
            y += h + GAP;
        }
        return tops;
    }

    @Override
    protected int contentHeight() {
        return headH() + view.tasks().stream().mapToInt(task -> height(task) + GAP).sum()
                + (view.tasks().isEmpty() ? 3 * LINE : 0) + (hasChest() ? CHEST_H + UiTheme.PAD_XS : 0);
    }

    // ---- buttons ----

    @Override
    protected void initContent() {
        int room = listBottom() - listTop();
        int fit = 0;
        for (int i = view.tasks().size() - 1, used = 0; i >= 0; i--, fit++) {
            used += height(view.tasks().get(i)) + (fit == 0 ? 0 : GAP);
            if (used > room) break;
        }
        scroll.setViewportSize(Math.max(1, fit));
        scroll.setContentSize(view.tasks().size());
        List<Integer> tops = tops();
        for (int i = 0; i < tops.size(); i++) {
            var task = view.tasks().get(scroll.offset() + i);
            int y = tops.get(i) + UiTheme.PAD_XS;
            if (task.state() == State.OPEN) {
                button("begin", y, () -> send(Action.BEGIN, task.id()));
                if (view.swapsLeft() > 0) swapButton(task, y + UiTheme.BUTTON_H + UiTheme.PAD_XS);
            } else if (task.state() == State.BEGUN) {
                int next = y;
                if (view.canShare()) {
                    button("share", y, () -> send(Action.SHARE, task.id()))
                            .setTooltip(Tooltip.create(Component.translatable(KEY + "share.hint")));
                    next += UiTheme.BUTTON_H + UiTheme.PAD_XS;
                }
                button(task.id().equals(armed) ? "give_up.sure" : "give_up", next, () -> giveUp(task));
            }
        }
        if (hasChest()) {
            Button open = FlatButton.builder(view.chests() > 1 ? Component.translatable(KEY + "open_chests", view.chests())
                            : Component.translatable(KEY + "open_chest"), b -> send(Action.OPEN_CHEST, ""))
                    .bounds(contentRight() - BUTTON_W, chestTop() + (CHEST_H - UiTheme.BUTTON_H) / 2, BUTTON_W, UiTheme.BUTTON_H).build();
            open.active = view.chests() > 0;
            addRenderableWidget(open);
        }
        addFooterAction(Component.translatable("gui.storynpcs.close"), b -> onClose());
    }

    private Button button(String label, int y, Runnable press) {
        Button button = FlatButton.builder(Component.translatable(KEY + label), b -> press.run())
                .bounds(contentRight() - BUTTON_W - UiTheme.PAD_XS, y, BUTTON_W, UiTheme.BUTTON_H).build();
        addRenderableWidget(button);
        return button;
    }

    private void swapButton(BoardView.Task task, int y) {
        ItemStack price = view.price();
        Button swap = button(price.isEmpty() ? "swap.free" : "swap", y, () -> send(Action.SWAP, task.id()));
        if (!price.isEmpty()) swap.setMessage(Component.translatable(KEY + "swap.price", price.getCount(), price.getHoverName()));
        swap.setTooltip(Tooltip.create((price.isEmpty() ? Component.translatable(KEY + "swap.hint.free")
                : Component.translatable(KEY + "swap.hint", price.getCount(), price.getHoverName()))
                .append(CommonComponents.NEW_LINE).append(Component.translatable(KEY + "swap.left", view.swapsLeft()))));
    }

    private void giveUp(BoardView.Task task) {
        if (task.id().equals(armed)) {
            send(Action.GIVE_UP, task.id());
            return;
        }
        armed = task.id();
        rebuildWidgets();
        echo(Component.translatable(KEY + "give_up.hint"), 4000);
    }

    private int chestTop() { return contentBottom() - CHEST_H; }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!scroll.wheel(scrollY)) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        rebuildWidgets();
        return true;
    }

    /** When it is time for new tasks, the board fetches them. */
    @Override
    public void tick() {
        super.tick();
        if (!asked && System.currentTimeMillis() >= until + 500) {
            asked = true;
            send(Action.REFRESH, "");
        }
    }

    // ---- drawing ----

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int middle = panelX + panelW / 2;
        int y = contentTop();
        for (var line : about()) {
            graphics.centeredText(font, line, middle, y, UiTheme.TEXT);
            y += LINE;
        }
        graphics.centeredText(font, Component.translatable(KEY + "new_tasks", time((int) Math.max(0,
                (until - System.currentTimeMillis()) / 1000))), middle, y, UiTheme.TEXT_MUTED);
        if (view.tasks().isEmpty()) {
            int at = listTop() + LINE;
            for (var line : font.split(Component.translatable(KEY + "empty"), contentWidth())) {
                graphics.centeredText(font, line, middle, at, UiTheme.TEXT_MUTED);
                at += LINE;
            }
        }
        List<Integer> tops = tops();
        for (int i = 0; i < tops.size(); i++) renderTask(graphics, view.tasks().get(scroll.offset() + i), tops.get(i), mouseX, mouseY);
        if (scroll.scrollable()) renderBar(graphics);
        if (hasChest()) renderChest(graphics, mouseX, mouseY);
    }

    private void renderTask(GuiGraphicsExtractor graphics, BoardView.Task task, int top, int mouseX, int mouseY) {
        int bottom = Math.min(listBottom(), top + height(task));
        boolean done = task.state() == State.DONE;
        graphics.fill(contentLeft(), top, contentRight(), bottom, UiTheme.SURFACE_RAISED);
        graphics.fill(contentLeft(), top, contentLeft() + 2, bottom, switch (task.state()) {
            case OPEN -> UiTheme.CONTROL_BORDER;
            case BEGUN -> UiTheme.ACCENT;
            case DONE -> UiTheme.SUCCESS;
        });
        graphics.item(task.icon(), contentLeft() + UiTheme.PAD_S + 1, top + UiTheme.PAD_S);
        int y = top + UiTheme.PAD_XS + 1;
        var title = font.split(task.title(), textW());
        if (!title.isEmpty()) graphics.text(font, title.getFirst(), textX(), y, done ? UiTheme.TEXT_MUTED : UiTheme.WARNING);
        for (Text text : texts(task)) {
            y += LINE;
            if (y + LINE <= bottom + 2) graphics.text(font, text.line(), textX(), y, text.color());
        }
        if (done) {
            Component word = Component.translatable(KEY + "done");
            graphics.text(font, word, contentRight() - UiTheme.PAD_M - font.width(word), top + (bottom - top - 8) / 2, UiTheme.SUCCESS);
        }
        boolean over = mouseX >= contentLeft() && mouseX < contentRight() - BUTTON_W - UiTheme.PAD_M && mouseY >= top && mouseY < bottom;
        if (over && !task.about().isBlank()) {
            graphics.setTooltipForNextFrame(font, font.split(Component.literal(task.about()), 220), mouseX, mouseY);
        }
    }

    private void renderBar(GuiGraphicsExtractor graphics) {
        int x = contentRight() + 2;
        int room = listBottom() - listTop();
        int size = Math.max(8, room * scroll.viewportSize() / scroll.contentSize());
        int at = listTop() + (room - size) * scroll.offset() / Math.max(1, scroll.maxOffset());
        graphics.fill(x, listTop(), x + 3, listBottom(), UiTheme.FIELD_BG);
        graphics.fill(x, at, x + 3, at + size, UiTheme.CONTROL_BORDER);
    }

    private void renderChest(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int top = chestTop();
        graphics.fill(contentLeft(), top, contentRight(), top + CHEST_H, UiTheme.SURFACE_HEADER);
        graphics.item(new ItemStack(Items.CHEST), contentLeft() + UiTheme.PAD_S, top + 3);
        int x = textX();
        Component text = view.chests() > 0 ? Component.translatable(KEY + "chest.ready")
                : view.chestOpened() ? Component.translatable(KEY + "chest.opened")
                : Component.translatable(KEY + "chest.progress", Math.min(view.done(), view.needed()), view.needed());
        graphics.text(font, font.plainSubstrByWidth(text.getString(), textW()), x, top + 4,
                view.chests() > 0 ? UiTheme.WARNING : UiTheme.TEXT_MUTED);
        int width = textW();
        graphics.fill(x, top + 15, x + width, top + 18, UiTheme.FIELD_BG);
        if (view.needed() > 0) {
            graphics.fill(x, top + 15, x + width * Math.min(view.done(), view.needed()) / view.needed(), top + 18,
                    view.done() >= view.needed() ? UiTheme.WARNING : UiTheme.ACCENT);
        }
        if (mouseX >= contentLeft() && mouseX < contentRight() - BUTTON_W && mouseY >= top && mouseY < top + CHEST_H) {
            List<FormattedCharSequence> lines = new ArrayList<>();
            lines.add(Component.translatable(KEY + "chest.inside").withColor(UiTheme.TEXT_MUTED).getVisualOrderText());
            view.chest().forEach(reward -> lines.add(reward.getVisualOrderText()));
            graphics.setTooltipForNextFrame(font, lines, mouseX, mouseY);
        }
    }

    /** "2 h 5 min", "45 s": the two largest parts. */
    private static Component time(int seconds) {
        int days = seconds / 86_400, hours = seconds / 3600 % 24, minutes = seconds / 60 % 60;
        if (days > 0) return Component.translatable(KEY + "time.days", days, hours);
        if (hours > 0) return Component.translatable(KEY + "time.hours", hours, minutes);
        return minutes > 0 ? Component.translatable(KEY + "time.minutes", minutes)
                : Component.translatable(KEY + "time.seconds", seconds);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
