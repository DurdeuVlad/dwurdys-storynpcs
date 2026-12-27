package com.storynpcs.lite.window;

import com.storynpcs.domain.board.BoardBook.State;
import com.storynpcs.network.ClientboundBoardPayload;
import com.storynpcs.network.ServerboundBoardPayload.Action;
import com.storynpcs.network.ServerboundBoardPayload;
import com.storynpcs.runtime.board.BoardView;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** A quest board as a chest: an item for each task, and the reward chest of the board below them. */
final class TaskBoard extends Chest {
    private static final String KEY = "gui.storynpcs.board.";
    private static final String CLICK = "gui.storynpcs.lite.";
    private static final int TICKS = 20;
    /** Rows of tasks at most, between the row above and the row below them. */
    private static final int MOST_ROWS = 4;

    private final Answers answers;
    private BoardView view;
    private long until;
    private boolean asked;
    /** The task that was asked to be given up once. */
    private String armed;

    private TaskBoard(ServerPlayer player, Answers answers, BoardView view) {
        super(player, Component.literal(view.name()), rowsFor(view.tasks().size()) + 2);
        this.answers = answers;
        take(view);
    }

    private static int rowsFor(int tasks) { return Math.clamp((tasks + WIDTH - 1) / WIDTH, 1, MOST_ROWS); }

    static void show(ServerPlayer player, Answers answers, ClientboundBoardPayload payload) {
        TaskBoard open = open(player, TaskBoard.class);
        if (open != null && open.view.id().equals(payload.view().id())) {
            open.take(payload.view());
            open.redraw();
        } else if (payload.opens()) {
            new TaskBoard(player, answers, payload.view()).open();
        }
    }

    /** Lets the time run, and fetches the new tasks when they are due. */
    static void tick(ServerPlayer player, int tick) {
        if ((tick + player.getId()) % TICKS != 0) return;
        TaskBoard open = open(player, TaskBoard.class);
        if (open == null) return;
        if (!open.asked && open.secondsLeft() == 0) {
            open.asked = true;
            open.send(Action.REFRESH, "");
        } else {
            open.putTime();
        }
    }

    private void take(BoardView view) {
        this.view = view;
        until = System.currentTimeMillis() + view.secondsLeft() * 1000L + 500;
        asked = false;
        armed = null;
    }

    private int secondsLeft() { return (int) Math.max(0, (until - System.currentTimeMillis()) / 1000); }

    private void send(Action action, String task) { answers.send(player, new ServerboundBoardPayload(action, view.id(), task)); }

    // ---- what there is to see ----

    @Override protected void fill() {
        putTime();
        int rows = rowsFor(view.tasks().size());
        int count = Math.min(view.tasks().size(), rows * WIDTH);
        if (count == 0) {
            put(WIDTH + WIDTH / 2, picture(new ItemStack(Items.PAPER), text("empty"), List.of()), null);
        }
        for (int i = 0; i < count; i++) {
            int inRow = Math.min(WIDTH, count - i / WIDTH * WIDTH);
            // Few tasks stand in the middle, with a gap between them where there is room.
            int step = inRow * 2 - 1 <= WIDTH ? 2 : 1;
            int first = (WIDTH - (inRow * step - step + 1)) / 2;
            putTask(WIDTH * (1 + i / WIDTH) + first + i % WIDTH * step, view.tasks().get(i));
        }
        if (!view.chest().isEmpty()) putChest(WIDTH * (rows + 1) + WIDTH / 2);
        put(WIDTH * (rows + 2) - 1, picture(new ItemStack(Items.BARRIER), Component.translatable("gui.storynpcs.close").withStyle(ChatFormatting.WHITE), List.of()),
                () -> player.getBukkitEntity().closeInventory());
    }

    private void putTime() {
        List<Component> lines = new ArrayList<>(TextWrap.lines(view.about(), ChatFormatting.GRAY));
        lines.add(text("new_tasks", time(secondsLeft())).withStyle(ChatFormatting.DARK_AQUA));
        put(WIDTH / 2, picture(new ItemStack(Items.CLOCK), Component.literal(view.name()).withStyle(ChatFormatting.GOLD), lines), null);
    }

    private void putTask(int slot, BoardView.Task task) {
        boolean isDone = task.state() == State.DONE;
        List<Component> lines = new ArrayList<>(TextWrap.lines(task.about(), ChatFormatting.GRAY));
        for (var step : task.steps()) {
            boolean stepDone = isDone || step.current() >= step.required();
            MutableComponent line = Component.literal(stepDone ? "\u2714 " : "\u2022 ").append(step.text());
            if (step.required() > 1) line.append("  " + step.current() + "/" + step.required());
            lines.add(line.withStyle(stepDone ? ChatFormatting.GREEN : ChatFormatting.WHITE));
        }
        if (task.timeLimitSeconds() > 0 && !isDone) {
            lines.add(text("time_limit", time(task.timeLimitSeconds())).withStyle(ChatFormatting.YELLOW));
        }
        for (Component reward : task.rewards()) {
            lines.add(text("pays", reward).withStyle(isDone ? ChatFormatting.DARK_GRAY : ChatFormatting.GOLD));
        }
        lines.add(Component.empty());
        ItemStack icon = plain(task.icon());
        Runnable click = null;
        switch (task.state()) {
            case OPEN -> {
                lines.add(does("click", text("begin")));
                click = () -> send(Action.BEGIN, task.id());
                if (view.swapsLeft() > 0) {
                    ItemStack price = view.price();
                    lines.add(does("right_click", price.isEmpty() ? text("swap.free")
                            : text("swap.price", price.getCount(), price.getHoverName())));
                    lines.add(text("swap.left", view.swapsLeft()).withStyle(ChatFormatting.DARK_GRAY));
                    onRightClick(slot, () -> send(Action.SWAP, task.id()));
                }
            }
            case BEGUN -> {
                icon.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
                if (view.canShare()) {
                    lines.add(does("click", text("share")));
                    lines.addAll(TextWrap.lines(words(text("share.hint")), ChatFormatting.DARK_GRAY));
                    click = () -> send(Action.SHARE, task.id());
                }
                boolean isArmed = task.id().equals(armed);
                lines.add(does("right_click", text(isArmed ? "give_up.sure" : "give_up")
                        .withStyle(isArmed ? ChatFormatting.RED : ChatFormatting.YELLOW)));
                if (isArmed) lines.add(text("give_up.hint").withStyle(ChatFormatting.RED));
                onRightClick(slot, () -> giveUp(task));
            }
            case DONE -> lines.add(text("done").withStyle(ChatFormatting.GREEN));
        }
        put(slot, picture(icon, task.title().copy().withStyle(switch (task.state()) {
            case OPEN -> ChatFormatting.YELLOW;
            case BEGUN -> ChatFormatting.AQUA;
            case DONE -> ChatFormatting.GREEN;
        }), lines), click);
    }

    private void giveUp(BoardView.Task task) {
        if (task.id().equals(armed)) {
            send(Action.GIVE_UP, task.id());
            return;
        }
        armed = task.id();
        redraw();
    }

    private void putChest(int slot) {
        boolean isReady = view.chests() > 0;
        List<Component> lines = new ArrayList<>();
        lines.add((isReady ? text("chest.ready") : view.chestOpened() ? text("chest.opened")
                : text("chest.progress", Math.min(view.done(), view.needed()), view.needed()))
                .withStyle(isReady ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        lines.add(text("chest.inside").withStyle(ChatFormatting.GRAY));
        for (Component reward : view.chest()) lines.add(Component.literal("\u2022 ").append(reward).withStyle(ChatFormatting.WHITE));
        if (isReady) {
            lines.add(Component.empty());
            lines.add(does("click", view.chests() > 1 ? text("open_chests", view.chests()) : text("open_chest")));
        }
        ItemStack chest = new ItemStack(isReady ? Items.ENDER_CHEST : Items.CHEST);
        if (isReady) chest.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        put(slot, picture(chest, Component.translatable("gui.storynpcs.lite.board_chest").withStyle(ChatFormatting.GOLD), lines),
                isReady ? () -> send(Action.OPEN_CHEST, "") : null);
    }

    // ---- words ----

    private static MutableComponent text(String key, Object... with) { return Component.translatable(KEY + key, with); }

    /** "Click: Take". */
    private static Component does(String button, Component what) {
        return Component.translatable(CLICK + button, what.copy().withStyle(style -> style.applyTo(
                net.minecraft.network.chat.Style.EMPTY.withColor(ChatFormatting.YELLOW)))).withStyle(ChatFormatting.GRAY);
    }

    /** "2 h 5 min", "45 s": the two largest parts. */
    private static Component time(int seconds) {
        int days = seconds / 86_400, hours = seconds / 3600 % 24, minutes = seconds / 60 % 60;
        if (days > 0) return text("time.days", days, hours);
        if (hours > 0) return text("time.hours", hours, minutes);
        return minutes > 0 ? text("time.minutes", minutes) : text("time.seconds", seconds);
    }
}
