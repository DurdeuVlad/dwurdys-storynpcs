package com.storynpcs.lite.editor;

import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.history.TextChanges;
import com.storynpcs.lite.window.Window;
import com.storynpcs.network.ClientboundComparisonPayload;
import com.storynpcs.network.ClientboundHistoryPayload;
import com.storynpcs.network.ClientboundHistoryPayload.Row;
import com.storynpcs.network.ClientboundWorldResultPayload;
import com.storynpcs.network.ServerboundWorldPayload;
import com.storynpcs.network.ServerboundWorldPayload.Action;
import com.storynpcs.service.FileRestorer.Difference;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/** The earlier versions of one file, what bringing one back would change, and the button for it. */
final class HistoryWindow {
    private static final String TEXT = "gui.storynpcs.world.history.";
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());
    private static final int MOST_LINES = 120;

    private final Desk desk;
    private final Runnable back;
    private ClientboundHistoryPayload history;
    private Component status;

    private HistoryWindow(Desk desk, ClientboundHistoryPayload history) {
        this.desk = desk;
        this.history = history;
        back = desk.wayBack();
    }

    static void open(Desk desk, ClientboundHistoryPayload history) {
        if (desk.history != null && desk.history.history.file().equals(history.file())) desk.history.history = history;
        else desk.history = new HistoryWindow(desk, history);
        desk.history.show();
    }

    private static MutableComponent text(String key, Object... with) { return Component.translatable(TEXT + key, with); }

    private int inUse() {
        return history.versions().isEmpty() || !history.versions().getFirst().isVersion() ? -1
                : history.versions().getFirst().number();
    }

    private void show() {
        Window window = new Window(desk.player, text("title", history.name(), history.kind()));
        if (status != null) window.say(status);
        status = null;
        if (inUse() < 0) window.say(text("was_deleted").withStyle(ChatFormatting.GRAY));
        else if (history.versions().size() == 1) window.say(text("only_one").withStyle(ChatFormatting.GRAY));
        for (Row row : history.versions()) {
            Component when = row.number() == inUse() ? text("now").withStyle(ChatFormatting.GREEN)
                    : Component.literal(WHEN.format(Instant.ofEpochMilli(row.at())));
            Component label = when.copy().append("  ").append(row.happened().copy().withStyle(ChatFormatting.GRAY));
            window.button(label, () -> {
                if (row.isVersion() && row.number() != inUse()) ask(Action.COMPARE, row.number());
                else show();
            });
        }
        window.exit(Component.translatable("gui.storynpcs.npc_form.back"), () -> {
            desk.history = null;
            back.run();
        }).open();
    }

    private void ask(Action action, int version) {
        desk.send(new ServerboundWorldPayload(UUID.randomUUID(), action, WorldSection.HISTORY, history.file(),
                String.valueOf(version), 0));
    }

    void show(ClientboundComparisonPayload comparison) {
        if (!comparison.file().equals(history.file())) return;
        Window window = new Window(desk.player, text("title", history.name(), history.kind()));
        boolean possible = comparison.problem().isEmpty();
        if (!possible) window.say(text("broken", comparison.problem()).withStyle(ChatFormatting.RED));
        switch (comparison.difference()) {
            case NONE -> window.say(text("this_is_now"));
            case NOT_TEXT -> window.say(text("not_text"));
            case ONLY_WRITTEN_DIFFERENTLY -> window.say(text("same_meaning"));
            case LINES -> {
                if (possible) window.say(text(inUse() < 0 ? "comes_back" : "legend").withStyle(ChatFormatting.GRAY));
                window.say(lines(comparison));
            }
        }
        if (possible && comparison.difference() != Difference.NONE) {
            window.button(text("restore").withStyle(ChatFormatting.GREEN), () -> ask(Action.RESTORE, comparison.number()));
        }
        window.exit(Component.translatable("gui.storynpcs.npc_form.back"), () -> show()).open();
    }

    private static Component lines(ClientboundComparisonPayload comparison) {
        MutableComponent all = Component.empty();
        int count = 0;
        for (TextChanges.Line line : comparison.lines()) {
            if (count > 0) all.append("\n");
            if (count++ == MOST_LINES) return all.append(text("more").withStyle(ChatFormatting.GRAY));
            all.append(switch (line.kind()) {
                case SAME -> Component.literal(line.text()).withStyle(ChatFormatting.GRAY);
                case GOES -> Component.literal("- " + line.text()).withStyle(ChatFormatting.RED);
                case COMES -> Component.literal("+ " + line.text()).withStyle(ChatFormatting.GREEN);
                case GAP -> Component.literal("...").withStyle(ChatFormatting.DARK_GRAY);
                case MORE -> text("more").withStyle(ChatFormatting.GRAY);
            });
        }
        return all;
    }

    void onResult(ClientboundWorldResultPayload result) {
        status = result.message().copy().withStyle(result.success() ? ChatFormatting.GREEN : ChatFormatting.RED);
        show();
    }
}
