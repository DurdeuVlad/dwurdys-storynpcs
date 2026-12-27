package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.dungeon.DungeonView;
import com.storynpcs.dungeon.DungeonView.State;
import com.storynpcs.network.ServerboundDungeonPayload;
import com.storynpcs.network.ServerboundDungeonPayload.Action;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import com.storynpcs.compat.net.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** A dungeon before the door: how hard it should be, what is in the chest, who comes along, and the way in. */
public class DungeonScreen extends UiScreen {

    private static final String KEY = "gui.storynpcs.dungeon.";
    private static final int LINE = 10;
    private static final int GAP = 8;

    private DungeonView view;
    private int chosen;
    private final ScrollState scroll = new ScrollState();
    private final ScrollState levels = new ScrollState();
    /** Whether each button at the bottom does something now. */
    private final List<Boolean> usable = new ArrayList<>();

    /** @param color 0 for an empty line, half as high */
    private record Text(FormattedCharSequence line, int color) {}

    public DungeonScreen(DungeonView view) {
        super(title(view));
        this.view = view;
        // The hardest one that is open is what most players come for.
        for (int i = 0; i < view.difficulties().size(); i++) if (view.isOpen(view.difficulties().get(i).closed())) chosen = i;
    }

    private static Component title(DungeonView view) {
        return view.id().equals("random") ? Component.translatable(KEY + "random") : Component.literal(view.name());
    }

    public boolean shows(String dungeon) { return view.id().equals(dungeon); }

    public void update(DungeonView view) {
        this.view = view;
        chosen = Mth.clamp(chosen, 0, Math.max(0, view.difficulties().size() - 1));
        rebuildWidgets();
    }

    private void send(Action action) {
        hideNotice();
        PacketDistributor.sendToServer(new ServerboundDungeonPayload(action, view.id(),
                view.difficulties().isEmpty() ? "" : view.difficulties().get(chosen).key()));
    }

    /** Also when another window comes over it. */
    @Override
    public void removed() {
        super.removed();
        send(Action.CLOSE);
    }

    // ---- places ----

    private boolean hasLevels() { return view.difficulties().size() > 1; }

    private int leftW() { return Math.min(130, contentWidth() * 2 / 5); }

    private int textX() { return contentLeft() + leftW() + GAP; }

    private int textW() { return contentRight() - textX() - 6; }

    private int peopleTop() {
        int rows = hasLevels() ? levelRows() * (UiTheme.BUTTON_H + 2) + LINE + GAP : 0;
        return contentTop() + rows;
    }

    /** At most so many as leave room for the party. */
    private int levelRows() {
        int room = contentBottom() - contentTop() - 5 * LINE;
        return Math.max(1, Math.min(view.difficulties().size(), room / (UiTheme.BUTTON_H + 2)));
    }

    @Override
    protected int contentHeight() {
        int left = (hasLevels() ? view.difficulties().size() * (UiTheme.BUTTON_H + 2) + LINE + GAP : 0)
                + (view.people().size() + 2) * LINE;
        return Math.max(left, lines().size() * LINE);
    }

    // ---- words ----

    private List<Text> lines() {
        List<Text> out = new ArrayList<>();
        if (!view.news().getString().isEmpty()) {
            add(out, view.news(), view.state() == State.CLOSED ? UiTheme.DANGER : UiTheme.WARNING);
            gap(out);
        }
        boolean random = view.id().equals("random");
        if (random) add(out, Component.translatable(KEY + "random.about"), UiTheme.TEXT);
        if (!view.about().isBlank()) add(out, Component.literal(view.about()), UiTheme.TEXT);
        if (!random) {
            add(out, view.minPlayers() == view.maxPlayers() ? Component.translatable(KEY + "players", view.maxPlayers())
                    : Component.translatable(KEY + "players.range", view.minPlayers(), view.maxPlayers()), UiTheme.TEXT_MUTED);
        }
        if (!view.price().isEmpty()) {
            add(out, Component.translatable(KEY + "price", view.price().getCount(), view.price().getHoverName()), UiTheme.TEXT_MUTED);
        }
        if (!view.difficulties().isEmpty()) {
            var one = view.difficulties().get(chosen);
            if (!one.name().isBlank() && (hasLevels() || random)) {
                gap(out);
                add(out, Component.literal(one.name()), UiTheme.WARNING);
            }
            if (!view.isOpen(one.closed())) add(out, one.closed(), UiTheme.DANGER);
            for (Component fact : one.facts()) add(out, fact, UiTheme.TEXT);
            if (one.times() > 0) {
                add(out, Component.translatable(KEY + "finished", one.times(), one.best() / 60 + ":"
                        + (one.best() % 60 < 10 ? "0" : "") + one.best() % 60), UiTheme.SUCCESS);
            }
            gap(out);
            chest(out, one, random);
        }
        return out;
    }

    private void chest(List<Text> out, DungeonView.Difficulty one, boolean random) {
        boolean none = view.chestsLeft() == 0;
        if (random) {
            add(out, none ? Component.translatable(KEY + "bonus.taken", BoardTime.of(view.resetSeconds()))
                    : Component.translatable(KEY + "bonus"), none ? UiTheme.TEXT_MUTED : UiTheme.WARNING);
        } else {
            if (view.rewards().isEmpty() && one.rewards().isEmpty()) return;
            add(out, Component.translatable(KEY + "chest"), UiTheme.WARNING);
        }
        for (Component reward : view.rewards()) add(out, item(reward), none ? UiTheme.TEXT_DISABLED : UiTheme.TEXT);
        for (Component reward : one.rewards()) add(out, item(reward), none ? UiTheme.TEXT_DISABLED : UiTheme.TEXT);
        if (random || view.chestsLeft() < 0) return;
        add(out, none ? Component.translatable(KEY + "chests.none", BoardTime.of(view.resetSeconds()))
                : Component.translatable(KEY + "chests.left", view.chestsLeft(), BoardTime.of(view.resetSeconds())),
                none ? UiTheme.WARNING : UiTheme.TEXT_MUTED);
    }

    private static Component item(Component reward) { return Component.literal("- " + reward.getString().strip()); }

    private void add(List<Text> out, Component text, int color) {
        font.split(text, textW()).forEach(line -> out.add(new Text(line, color)));
    }

    private static void gap(List<Text> out) {
        if (!out.isEmpty()) out.add(new Text(FormattedCharSequence.EMPTY, UiTheme.TEXT));
    }

    // ---- buttons ----

    @Override
    protected void initContent() {
        usable.clear();
        scroll.setViewportSize(Math.max(1, (contentBottom() - contentTop()) / LINE));
        scroll.setContentSize(lines().size());
        if (hasLevels()) {
            levels.setViewportSize(levelRows());
            levels.setContentSize(view.difficulties().size());
            int y = contentTop() + LINE + 2;
            for (int i = levels.offset(); i < Math.min(view.difficulties().size(), levels.offset() + levelRows()); i++) {
                int at = i;
                var one = view.difficulties().get(i);
                boolean open = view.isOpen(one.closed());
                Component name = Component.literal((i == chosen ? "> " : "") + one.name())
                        .withStyle(UiCompat.color(i == chosen ? UiTheme.WARNING : open ? UiTheme.TEXT : UiTheme.TEXT_DISABLED));
                Button button = FlatButton.builder(name, b -> {
                    chosen = at;
                    scroll.setContentSize(0);
                    rebuildWidgets();
                }).bounds(contentLeft(), y, leftW(), UiTheme.BUTTON_H).build();
                if (!open) button.setTooltip(Tooltip.create(one.closed()));
                addRenderableWidget(button);
                y += UiTheme.BUTTON_H + 2;
            }
        }
        boolean canStart = view.state() == State.FREE && !view.difficulties().isEmpty()
                && view.isOpen(view.difficulties().get(chosen).closed());
        boolean party = view.people().size() > 1;
        switch (view.state()) {
            case FREE, CLOSED -> {
                button(party ? "start.party" : "start", Action.START, canStart);
                if (party) button("start.alone", Action.ALONE, canStart && view.minPlayers() <= 1);
            }
            case ASKED -> {
                button("come", Action.COME, true);
                button("stay", Action.STAY, true);
            }
            case ASKING, WAITING -> {
                button("cancel", Action.STAY, true);
            }
            case RETURN -> button("return", Action.RETURN, true);
        }
        addFooterAction(Component.translatable("gui.storynpcs.close"), b -> onClose());
    }

    private void button(String key, Action action, boolean active) {
        addFooterAction(Component.translatable(KEY + key), b -> send(action));
        usable.add(active);
    }

    @Override
    protected void postInit() {
        for (int i = 0; i < usable.size(); i++) footerButtons().get(i).active = usable.get(i);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        boolean overLevels = hasLevels() && mouseX < textX() && mouseY < peopleTop();
        if (!(overLevels ? levels : scroll).wheel(scrollY)) return super.mouseScrolled(mouseX, mouseY, scrollY);
        rebuildWidgets();
        return true;
    }

    // ---- drawing ----

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (hasLevels()) {
            graphics.drawString(font, Component.translatable(KEY + "difficulty"), contentLeft(), contentTop(), UiTheme.TEXT_MUTED);
        }
        int y = peopleTop();
        graphics.drawString(font, Component.translatable(KEY + "party"), contentLeft(), y, UiTheme.TEXT_MUTED);
        for (var person : view.people()) {
            y += LINE;
            if (y + LINE > contentBottom()) break;
            int color = switch (person.answer()) {
                case YES -> UiTheme.SUCCESS;
                case NONE -> UiTheme.TEXT;
                case CANNOT -> UiTheme.DANGER;
            };
            graphics.fill(contentLeft(), y + 2, contentLeft() + 4, y + 6, color);
            graphics.drawString(font, font.plainSubstrByWidth(person.name().getString(), leftW() - 8), contentLeft() + 8, y, color);
        }
        graphics.fill(textX() - GAP / 2, contentTop(), textX() - GAP / 2 + 1, contentBottom(), UiTheme.CONTROL_BORDER);
        List<Text> lines = lines();
        int top = contentTop();
        for (int i = scroll.offset(); i < lines.size() && top + LINE <= contentBottom() + 2; i++, top += LINE) {
            graphics.drawString(font, lines.get(i).line(), textX(), top, lines.get(i).color());
        }
        if (scroll.scrollable()) renderBar(graphics);
    }

    private void renderBar(GuiGraphics graphics) {
        int x = contentRight() - 2, room = contentBottom() - contentTop();
        int size = Math.max(8, room * scroll.viewportSize() / scroll.contentSize());
        int at = contentTop() + (room - size) * scroll.offset() / Math.max(1, scroll.maxOffset());
        graphics.fill(x, contentTop(), x + 3, contentBottom(), UiTheme.FIELD_BG);
        graphics.fill(x, at, x + 3, at + size, UiTheme.CONTROL_BORDER);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
