package com.storynpcs.lite.editor;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.editor.block.BlockForm;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.lite.board.Board;
import com.storynpcs.lite.board.BoardKeeper;
import com.storynpcs.lite.board.Boards;
import com.storynpcs.lite.window.Window;
import com.storynpcs.network.ClientboundBlockEditorOpenPayload;
import com.storynpcs.permission.Right;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.List;

/** What a quest board or a ranking board shows, with the form that the mod has for the block. */
final class BoardEditor extends FormWindow {
    private final StoryNpcs mod;
    private final MinecraftServer server;
    private final BlockForm form;
    private Board board;
    private boolean removing;
    private boolean done;

    private BoardEditor(Desk desk, Board board, ClientboundBlockEditorOpenPayload payload) {
        super(desk);
        this.board = board;
        mod = StoryNpcsAccess.mod(desk.player);
        server = desk.player.level().getServer();
        form = new BlockForm(payload.kind(), payload.json(), payload.status(), EditorCatalog.fromJson(payload.catalogJson()));
    }

    static void open(Desk desk, ClientboundBlockEditorOpenPayload payload) {
        Board board = Boards.of(desk.player.level().getServer()).at(desk.player.level(), payload.pos());
        if (board != null) new BoardEditor(desk, board, payload).show();
    }

    @Override Component title() { return Component.translatable("block.storynpcs." + board.kind().path()); }
    @Override FormInput input() { return form; }
    @Override EditorCatalog catalog() { return form.catalog(); }
    @Override List<FormField> rows(boolean all) { return form.fields(all); }
    @Override boolean isDirty() { return form.isDirty(); }
    @Override boolean isDone() { return done; }

    @Override void head(Window window) {
        window.say(Lists.text(form.about()).copy().withStyle(ChatFormatting.GRAY));
        if (form.status() != null) window.say(Lists.text(form.status()).copy().withStyle(ChatFormatting.YELLOW));
    }

    @Override void buttons(Window window, Buttons add) {
        add.add(Component.translatable("gui.storynpcs.lite.board.remove" + (removing ? "_again" : "")).withStyle(ChatFormatting.RED), null, () -> {
            if (removing && mayEdit()) {
                Boards.of(server).remove(board);
                BoardKeeper.tell(desk.player, board, "remove");
                closed();
                return;
            }
            removing = !removing;
            show();
        });
    }

    /** Somebody can lose the right, or the board, while the window is open. */
    private boolean mayEdit() {
        if (!Right.BUILD.has(desk.player)) {
            say(Component.translatable("message.storynpcs.you_must_have_operator_level_2_to_edit"), ChatFormatting.RED);
            return false;
        }
        if (Boards.of(server).at(desk.player.level(), board.pos()) != board) {
            say(Component.translatable("gui.storynpcs.lite.board.gone"), ChatFormatting.RED);
            return false;
        }
        return true;
    }

    @Override void save() {
        var problems = form.problems();
        if (!problems.isEmpty()) {
            sayProblem(problems.getFirst().field(), problems.getFirst().text(), problems.size());
            return;
        }
        if (!mayEdit()) return;
        BlockForm.Submission save = form.submit("SAVE");
        // Read back, because the form goes on changing its own.
        Board changed = board.with(board.kind().read(save.json()));
        Boards.of(server).put(changed);
        board = changed;
        BoardKeeper.tell(desk.player, board, "save");
        form.onResult(save.requestId(), true, BoardKeeper.status(mod, server, board));
        saved(true, "");
    }

    @Override void closed() {
        done = true;
        Window.close(desk.player);
    }
}
