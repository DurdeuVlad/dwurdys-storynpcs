package com.storynpcs.lite.editor;

import com.storynpcs.domain.support.NbtBookService;
import com.storynpcs.item.NbtBookItem;
import com.storynpcs.lite.window.Window;
import com.storynpcs.network.ClientboundNbtBookOpenPayload;
import com.storynpcs.network.ServerboundNbtBookEditPayload;
import com.storynpcs.network.ServerboundToolSessionClosePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;

/** The data of an entity; some of it can be changed. */
final class NbtBook {
    private static final String TEXT = "gui.storynpcs.nbt_book.";
    private static final int LONGEST_BODY_LINE = 80;

    private final Desk desk;
    private ClientboundNbtBookOpenPayload shown;

    NbtBook(Desk desk) { this.desk = desk; }

    /** The mod sends the page again after a change. */
    void show(ClientboundNbtBookOpenPayload payload) {
        shown = payload;
        List<NbtBookService.NbtEntry> entries = NbtBookService.entriesFromJson(payload.entriesJson());
        Window window = new Window(desk.player, Component.translatableEscape(TEXT + "nbt_book", payload.displayName()));
        window.say(Component.translatable(TEXT + (entries.isEmpty() ? "no_nbt_data_for_this_entity"
                : payload.canEdit() ? "click_a_highlighted_row_to_edit" : "read_only_view_edits_require_operator"))
                .withStyle(ChatFormatting.GRAY));
        for (NbtBookService.NbtEntry entry : entries) {
            Component line = Component.literal(cut(entry.path() + " = " + entry.value()));
            if (entry.editable() && payload.canEdit()) {
                window.button(line.copy().withStyle(ChatFormatting.AQUA), () -> edit(entry));
            } else {
                window.say(line);
            }
        }
        window.exit(Component.translatable(TEXT + "close"), this::close).open();
    }

    private static String cut(String line) {
        return line.length() > LONGEST_BODY_LINE ? line.substring(0, LONGEST_BODY_LINE - 1) + "…" : line;
    }

    private void edit(NbtBookService.NbtEntry entry) {
        String value = entry.value();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) value = value.substring(1, value.length() - 1);
        new Window(desk.player, Component.literal(entry.path()))
                .line("value", Component.translatable(TEXT + "edit_value"), value, 256)
                .button(Component.translatable(TEXT + "apply"), null, answer -> desk.send(new ServerboundNbtBookEditPayload(
                        shown.sessionId(), shown.entityId(), entry.path(), answer.getText("value"))))
                .exit(Component.translatable(FormWindow.KEY + "back"), () -> show(shown)).open();
    }

    private void close() {
        desk.send(new ServerboundToolSessionClosePayload(NbtBookItem.SESSION_KIND, shown.sessionId()));
        desk.book = null;
        Window.close(desk.player);
    }
}
