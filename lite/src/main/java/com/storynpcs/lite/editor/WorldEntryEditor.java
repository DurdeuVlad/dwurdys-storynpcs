package com.storynpcs.lite.editor;

import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.world.RecipeForm;
import com.storynpcs.editor.world.Spot;
import com.storynpcs.editor.world.WorldEditSession;
import com.storynpcs.editor.world.WorldForm;
import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.lite.window.Window;
import com.storynpcs.network.ClientboundWorldEntryPayload;
import com.storynpcs.network.ClientboundWorldResultPayload;
import com.storynpcs.network.ServerboundWorldPayload.Action;
import com.storynpcs.network.ServerboundWorldPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

/** One entry of the hub, such as a spawner, a scene, a dungeon or a recipe, or the progress of a player. */
final class WorldEntryEditor extends FormWindow {
    private static final String TEXT = "gui.storynpcs.world.";

    private final WorldEditSession session;
    private final String name;
    private final Runnable back;
    private boolean deleting;
    private boolean done;

    private WorldEntryEditor(Desk desk, ClientboundWorldEntryPayload payload) {
        super(desk);
        session = new WorldEditSession(payload.section(), payload.id(), payload.json(), payload.revision(),
                EditorCatalog.fromJson(payload.catalogJson()), this::here);
        name = payload.name();
        back = desk.wayBack();
    }

    static void open(Desk desk, ClientboundWorldEntryPayload payload) {
        desk.entry = new WorldEntryEditor(desk, payload);
        desk.entry.show();
    }

    /** Where the player stands, to the half block, so places read well. */
    private Spot here() {
        var player = desk.player;
        return new Spot(player.level().dimension().identifier().toString(), Math.floor(player.getX()) + 0.5,
                Math.round(player.getY() * 2) / 2.0, Math.floor(player.getZ()) + 0.5, Math.round(player.getYRot()));
    }

    @Override Component title() {
        String title = name.isEmpty() ? session.form().title() : name;
        return title.isEmpty() ? Component.translatable(TEXT + "new." + session.section().key()) : Component.literal(title);
    }

    @Override FormInput input() { return session.form(); }
    @Override EditorCatalog catalog() { return session.form().catalog(); }
    @Override List<FormField> rows(boolean all) { return session.form().fields(all); }
    @Override boolean isDirty() { return session.isDirty(); }
    @Override boolean isDone() { return done; }

    @Override void closed() {
        done = true;
        desk.entry = null;
        back.run();
    }

    @Override void head(Window window) {
        window.say(Component.translatable(TEXT + "help." + session.section().key()).withStyle(ChatFormatting.GRAY));
    }

    @Override void buttons(Window window, Buttons add) {
        if (session.form() instanceof RecipeForm recipe) {
            add.add(Component.translatable("gui.storynpcs.lite.recipe_items"), null, () -> new RecipeGrid(this, recipe).open());
        }
        String play = switch (session.section()) {
            case SCENES -> "play_now";
            case EVENTS -> "start_now";
            case DUNGEONS -> "to_building";
            default -> null;
        };
        if (play != null) add.add(Component.translatable(TEXT + play), null, this::play);
        if (session.isNew()) return;
        String label = session.section() == WorldSection.PLAYERS ? "start_over" : "delete";
        add.add(Component.translatable(TEXT + (deleting ? label + "_again" : label)).withStyle(ChatFormatting.RED), null, () -> {
            if (deleting) send(UUID.randomUUID(), Action.DELETE, session.id(), "", 0);
            deleting = !deleting;
            if (!done) show();
        });
    }

    @Override void save() {
        List<WorldForm.Problem> problems = session.form().problems();
        if (!problems.isEmpty()) {
            sayProblem(problems.getFirst().field(), problems.getFirst().text(), problems.size());
            return;
        }
        if (!session.isDirty()) {
            saved(true, "");
            return;
        }
        WorldEditSession.Submission save = session.submit();
        send(save.requestId(), Action.SAVE, save.id(), save.json(), save.expectedRevision());
    }

    /** A scene plays where the author stands, an event begins, and to a dungeon the author goes, to build it. */
    private Action whatPlayDoes() { return session.section() == WorldSection.DUNGEONS ? Action.GO_THERE : Action.PLAY; }

    /** Saves first if that is still to be done. */
    private void play() {
        if (session.isDirty() || session.isNew()) save();
        if (!session.isDirty() && !session.isNew()) send(UUID.randomUUID(), whatPlayDoes(), session.id(), "", 0);
        if (!done) show();
    }

    private void send(UUID request, Action action, String id, String text, long revision) {
        desk.send(new ServerboundWorldPayload(request, action, session.section(), id, text, revision));
    }

    void onResult(ClientboundWorldResultPayload result) {
        String message = desk.words(result.message());
        if (result.action() == Action.SAVE) {
            if (session.onResult(result.requestId(), result.success(), result.id(), result.revision())) {
                saved(result.success(), message);
            }
        } else if (!result.success()) {
            saved(false, message);
        } else if (result.action() == Action.DELETE) {
            if (desk.hub != null) desk.hub.say(result.message(), ChatFormatting.GREEN);
            closed();
        } else if (result.action() == whatPlayDoes()) {
            // The form would hide what is played.
            done = true;
            desk.entry = null;
            Window.close(desk.player);
            desk.player.displayClientMessage(result.message(), true);
        }
    }
}
