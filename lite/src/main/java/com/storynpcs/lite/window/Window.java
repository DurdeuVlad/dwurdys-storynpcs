package com.storynpcs.lite.window;

import com.storynpcs.lite.Texts;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/**
 * One of Minecraft's own dialogs with the texts of the mod in it. It stays open after a click, so
 * what a button does has to open the next window or {@link #close} this one.
 */
public final class Window {
    /** All buttons get the same width, and that is known only once all of them are there. */
    private record Button(net.kyori.adventure.text.Component label, IntFunction<ActionButton> make) {}

    private static final int WIDTH = 300;
    /** As wide as a button may get for a long text. Every usual window of the game has room for it. */
    private static final int WIDEST = 400;
    private static final int PADDING = 12;
    private static final Duration ANSWERED_FOR = Duration.ofHours(1);

    private final ServerPlayer player;
    private final Component title;
    private final List<DialogBody> body = new ArrayList<>();
    private final List<DialogInput> inputs = new ArrayList<>();
    private final List<Button> buttons = new ArrayList<>();
    private ActionButton exit;
    private int columns = 1;

    public Window(ServerPlayer player, Component title) {
        this.player = player;
        this.title = title;
    }

    private net.kyori.adventure.text.Component text(Component text) { return Texts.render(player, text); }

    public Window say(Component line) {
        body.add(DialogBody.plainMessage(text(line), WIDTH));
        return this;
    }

    public Window columns(int columns) {
        this.columns = columns;
        return this;
    }

    public Window button(Component label, Runnable action) { return button(label, null, answer -> action.run()); }

    /** @param hint shown while the mouse is on the button, or null */
    public Window button(Component label, Component hint, Consumer<DialogResponseView> action) {
        buttons.add(new Button(text(label), width -> make(label, hint, action, width)));
        return this;
    }

    /** Whether a button can show all of this text. */
    boolean hasRoomFor(Component label) { return columns == 1 && TextWidth.of(text(label)) + PADDING <= WIDEST; }

    private int buttonWidth() {
        if (columns > 1) return (WIDTH - 2 * (columns - 1)) / columns;
        int needed = buttons.stream().mapToInt(button -> TextWidth.of(button.label) + PADDING).max().orElse(0);
        return Math.clamp(needed, WIDTH, WIDEST);
    }

    /** The button at the bottom, which is also what the escape key does. */
    public Window exit(Component label, Runnable action) { return exit(label, answer -> action.run()); }

    /** @param action gets what was typed, but nothing after the escape key */
    public Window exit(Component label, Consumer<DialogResponseView> action) {
        exit = make(label, null, action, 150);
        return this;
    }

    /** Copies a text for the player to paste outside the game. */
    public Window copy(Component label, String text) {
        buttons.add(new Button(text(label), width -> ActionButton.builder(text(label)).width(width)
                .action(DialogAction.staticAction(ClickEvent.copyToClipboard(text))).build()));
        return this;
    }

    private ActionButton make(Component label, Component hint, Consumer<DialogResponseView> action, int width) {
        return ActionButton.builder(text(label)).width(width).tooltip(hint == null ? null : text(hint))
                .action(DialogAction.customClick((answer, clicker) -> {
                    if (!player.hasDisconnected()) action.accept(answer);
                }, ClickCallback.Options.builder().uses(ClickCallback.UNLIMITED_USES).lifetime(ANSWERED_FOR).build()))
                .build();
    }

    /** @param key letters, digits and underscores */
    public Window line(String key, Component label, String value, int longest) {
        inputs.add(DialogInput.text(key, text(label)).width(WIDTH).initial(cut(value, longest)).maxLength(longest).build());
        return this;
    }

    public Window lines(String key, Component label, String value, int longest) {
        inputs.add(DialogInput.text(key, text(label)).width(WIDTH).initial(cut(value, longest)).maxLength(longest)
                .multiline(TextDialogInput.MultilineOptions.create(null, 100)).build());
        return this;
    }

    public Window toggle(String key, Component label, boolean on) {
        inputs.add(DialogInput.bool(key, text(label)).initial(on).build());
        return this;
    }

    /** @param options what to show for each value, in order; the answer holds the value */
    public Window choice(String key, Component label, Map<String, Component> options, String chosen) {
        List<SingleOptionDialogInput.OptionEntry> entries = new ArrayList<>();
        options.forEach((value, shown) ->
                entries.add(SingleOptionDialogInput.OptionEntry.create(value, text(shown), value.equals(chosen))));
        inputs.add(DialogInput.singleOption(key, text(label), entries).width(WIDTH).build());
        return this;
    }

    private static String cut(String value, int longest) {
        return value == null ? "" : value.length() > longest ? value.substring(0, longest) : value;
    }

    public void open() {
        if (exit == null) exit(Component.translatable("gui.storynpcs.close"), () -> close(player));
        var base = DialogBase.builder(text(title)).pause(false)
                // Escape would leave without what was typed.
                .canCloseWithEscape(inputs.isEmpty())
                .afterAction(DialogBase.DialogAfterAction.NONE).body(body).inputs(inputs).build();
        int width = buttonWidth();
        var type = buttons.isEmpty() ? DialogType.notice(exit)
                : DialogType.multiAction(buttons.stream().map(button -> button.make.apply(width)).toList()).exitAction(exit).columns(columns).build();
        player.getBukkitEntity().showDialog(Dialog.create(made -> made.empty().base(base).type(type)));
    }

    public static void close(ServerPlayer player) { player.getBukkitEntity().closeDialog(); }
}
