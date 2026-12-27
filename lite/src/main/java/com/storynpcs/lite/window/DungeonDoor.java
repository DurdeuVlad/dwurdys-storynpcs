package com.storynpcs.lite.window;

import com.storynpcs.dungeon.DungeonView;
import com.storynpcs.dungeon.DungeonView.State;
import com.storynpcs.network.ClientboundDungeonPayload;
import com.storynpcs.network.ServerboundDungeonPayload;
import com.storynpcs.network.ServerboundDungeonPayload.Action;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** The door of a dungeon as a chest: how hard it should be, what is in its chest, who comes along, and the way in. */
final class DungeonDoor extends Chest {
    private static final String KEY = "gui.storynpcs.dungeon.";
    private static final String RANDOM = "random";
    private static final int ROWS = 5;
    private static final int LEVEL_ROW = 2 * WIDTH;
    private static final int BUTTON_ROW = 3 * WIDTH;
    private static final int LAST_ROW = 4 * WIDTH;

    private final Answers answers;
    private DungeonView view;
    private int chosen;
    /** The server means the newest door when it hears that one was closed. */
    private boolean isReplaced;

    private DungeonDoor(ServerPlayer player, Answers answers, DungeonView view) {
        super(player, title(view), ROWS);
        this.answers = answers;
        this.view = view;
        // The hardest one that is open is what most players come for.
        for (int i = 0; i < view.difficulties().size(); i++) if (view.isOpen(view.difficulties().get(i).closed())) chosen = i;
    }

    private static Component title(DungeonView view) {
        return view.id().equals(RANDOM) ? text("random") : Component.literal(view.name());
    }

    static void show(ServerPlayer player, Answers answers, ClientboundDungeonPayload payload) {
        DungeonDoor open = open(player, DungeonDoor.class);
        if (open != null && open.view.id().equals(payload.view().id())) {
            open.view = payload.view();
            open.chosen = Math.clamp(open.chosen, 0, Math.max(0, open.view.difficulties().size() - 1));
            open.redraw();
        } else if (payload.opens()) {
            if (open != null) open.isReplaced = true;
            new DungeonDoor(player, answers, payload.view()).open();
        }
    }

    @Override protected void closed() { if (!isReplaced) send(Action.CLOSE); }

    private void send(Action action) {
        answers.send(player, new ServerboundDungeonPayload(action, view.id(),
                view.difficulties().isEmpty() ? "" : view.difficulties().get(chosen).key()));
    }

    // ---- what there is to see ----

    @Override protected void fill() {
        putAbout(WIDTH / 2 - 2);
        putPeople(WIDTH / 2);
        putRewards(WIDTH / 2 + 2);
        if (!view.news().getString().isEmpty()) {
            List<Component> news = wrapped(view.news(), view.state() == State.CLOSED ? ChatFormatting.RED : ChatFormatting.YELLOW);
            put(WIDTH + WIDTH / 2, picture(new ItemStack(view.state() == State.CLOSED ? Items.IRON_DOOR : Items.CLOCK),
                    news.getFirst(), news.subList(1, news.size())), null);
        }
        putLevels();
        putButtons();
        putClose(LAST_ROW + WIDTH / 2);
    }

    private void putAbout(int slot) {
        boolean random = view.id().equals(RANDOM);
        List<Component> lines = new ArrayList<>(random ? wrapped(text("random.about"), ChatFormatting.GRAY)
                : view.about().isBlank() ? List.of() : TextWrap.lines(view.about(), ChatFormatting.GRAY));
        if (!random) {
            lines.add((view.minPlayers() == view.maxPlayers() ? text("players", view.maxPlayers())
                    : text("players.range", view.minPlayers(), view.maxPlayers())).withStyle(ChatFormatting.AQUA));
        }
        if (!view.price().isEmpty()) {
            lines.add(text("price", view.price().getCount(), view.price().getHoverName()).withStyle(ChatFormatting.YELLOW));
        }
        put(slot, picture(new ItemStack(Items.FILLED_MAP), title(view).copy().withStyle(ChatFormatting.GOLD), lines), null);
    }

    private void putPeople(int slot) {
        List<Component> lines = new ArrayList<>();
        for (var person : view.people()) {
            lines.add(Component.literal(switch (person.answer()) {
                case YES -> "\u2714 ";
                case NONE -> "\u2022 ";
                case CANNOT -> "\u2716 ";
            }).append(person.name()).withStyle(switch (person.answer()) {
                case YES -> ChatFormatting.GREEN;
                case NONE -> ChatFormatting.WHITE;
                case CANNOT -> ChatFormatting.RED;
            }));
        }
        ItemStack heads = new ItemStack(Items.PLAYER_HEAD, Math.clamp(view.people().size(), 1, 64));
        put(slot, picture(heads, text("party").withStyle(ChatFormatting.GOLD), lines), null);
    }

    private void putRewards(int slot) {
        boolean none = view.chestsLeft() == 0;
        List<Component> rewards = new ArrayList<>(view.rewards());
        if (!view.difficulties().isEmpty()) rewards.addAll(view.difficulties().get(chosen).rewards());
        if (rewards.isEmpty()) return;
        List<Component> lines = new ArrayList<>();
        for (Component reward : rewards) {
            lines.add(Component.literal("\u2022 ").append(reward).withStyle(none ? ChatFormatting.DARK_GRAY : ChatFormatting.WHITE));
        }
        MutableComponent name = text("chest");
        if (view.id().equals(RANDOM)) {
            name = none ? text("bonus.taken", time(view.resetSeconds())) : text("bonus");
        } else if (view.chestsLeft() >= 0) {
            lines.addAll(wrapped(none ? text("chests.none", time(view.resetSeconds()))
                    : text("chests.left", view.chestsLeft(), time(view.resetSeconds())), none ? ChatFormatting.YELLOW : ChatFormatting.GRAY));
        }
        put(slot, picture(new ItemStack(Items.CHEST), name.withStyle(none ? ChatFormatting.GRAY : ChatFormatting.GOLD), lines), null);
    }

    /** One item for each difficulty. With more than a row of them, the row moves along with the chosen one. */
    private void putLevels() {
        int all = view.difficulties().size();
        int shown = Math.min(all, WIDTH);
        int from = Math.clamp(chosen - WIDTH / 2, 0, all - shown);
        int step = shown * 2 - 1 <= WIDTH ? 2 : 1;
        int left = (WIDTH - (shown * step - step + 1)) / 2;
        for (int i = 0; i < shown; i++) putLevel(LEVEL_ROW + left + i * step, from + i);
    }

    private void putLevel(int slot, int index) {
        var one = view.difficulties().get(index);
        boolean isOpen = view.isOpen(one.closed());
        List<Component> lines = new ArrayList<>();
        if (!isOpen) lines.addAll(wrapped(one.closed(), ChatFormatting.RED));
        for (Component fact : one.facts()) lines.add(fact.copy().withStyle(ChatFormatting.GRAY));
        if (one.times() > 0) {
            lines.add(text("finished", one.times(), "%d:%02d".formatted(one.best() / 60, one.best() % 60)).withStyle(ChatFormatting.GREEN));
        }
        boolean isChosen = index == chosen;
        ItemStack icon = plain(new ItemStack(isOpen ? levelIcon(index) : Items.IRON_BARS));
        if (isChosen) icon.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        String name = one.name().isBlank() ? words(text("difficulty")) : one.name();
        put(slot, picture(icon, Component.literal((isChosen ? "\u25b6 " : "") + name)
                .withStyle(isChosen ? ChatFormatting.YELLOW : isOpen ? ChatFormatting.WHITE : ChatFormatting.GRAY), lines), () -> {
            chosen = index;
            redraw();
        });
    }

    private static Item levelIcon(int index) {
        return switch (index) {
            case 0 -> Items.IRON_SWORD;
            case 1 -> Items.DIAMOND_SWORD;
            default -> Items.NETHERITE_SWORD;
        };
    }

    private void putButtons() {
        boolean canStart = view.state() == State.FREE && !view.difficulties().isEmpty()
                && view.isOpen(view.difficulties().get(chosen).closed());
        boolean party = view.people().size() > 1;
        int middle = BUTTON_ROW + WIDTH / 2;
        switch (view.state()) {
            case FREE, CLOSED -> {
                boolean alone = party && view.minPlayers() <= 1;
                button(alone ? middle - 1 : middle, party ? "start.party" : "start", Items.LIME_CONCRETE, Action.START, canStart);
                if (alone) button(middle + 1, "start.alone", Items.LIGHT_BLUE_CONCRETE, Action.ALONE, canStart);
            }
            case ASKED -> {
                button(middle - 1, "come", Items.LIME_CONCRETE, Action.COME, true);
                button(middle + 1, "stay", Items.RED_CONCRETE, Action.STAY, true);
            }
            case ASKING, WAITING -> button(middle, "cancel", Items.RED_CONCRETE, Action.STAY, true);
            case RETURN -> button(middle, "return", Items.LIME_CONCRETE, Action.RETURN, true);
        }
    }

    private void button(int slot, String key, Item icon, Action action, boolean isOn) {
        put(slot, picture(new ItemStack(isOn ? icon : Items.GRAY_CONCRETE), text(key).withStyle(isOn ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY),
                List.of()), isOn ? () -> send(action) : null);
    }

    private static MutableComponent text(String key, Object... with) { return Component.translatable(KEY + key, with); }
}
