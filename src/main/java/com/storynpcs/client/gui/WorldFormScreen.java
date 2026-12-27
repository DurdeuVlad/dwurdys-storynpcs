package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.world.Spot;
import com.storynpcs.editor.world.WorldEditSession;
import com.storynpcs.editor.world.WorldForm;
import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.network.ClientboundWorldEntryPayload;
import com.storynpcs.network.ClientboundWorldResultPayload;
import com.storynpcs.network.ServerboundWorldPayload;
import com.storynpcs.network.ServerboundWorldPayload.Action;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.storynpcs.compat.net.PacketDistributor;

import java.util.List;

/** One entry of the {@link WorldScreen}: what it is for on the left, its rows on the right. */
public class WorldFormScreen extends FormScreen implements ChildScreen {

    protected static final int SIDEBAR_W = 104;
    private static final int CLICK_AGAIN_MS = 5000;

    protected final WorldEditSession session;
    private final String name;
    /** Null for a form that a command opened. */
    private final WorldScreen parent;
    private long armedUntilMs;
    private boolean playWhenSaved;

    /** @param name what the entry is called when its form does not say */
    WorldFormScreen(WorldEditSession session, String name, WorldScreen parent) {
        super(Component.empty());
        this.session = session;
        this.name = name;
        this.parent = parent;
    }

    /** Opens what the server sent, above the screen it was asked for from. */
    public static void open(ClientboundWorldEntryPayload payload, WorldScreen parent) {
        WorldEditSession session = new WorldEditSession(payload.section(), payload.id(), payload.json(),
                payload.revision(), EditorCatalog.fromJson(payload.catalogJson()), HERE);
        Minecraft.getInstance().setScreen(payload.section() == WorldSection.RECIPES
                ? new RecipeScreen(session, parent) : new WorldFormScreen(session, payload.name(), parent));
    }

    static final WorldForm.Whereabouts HERE = new WorldForm.Whereabouts() {
        @Override public Spot now() { return here(); }

        @Override public com.storynpcs.creator.scene.CameraPath.Pose view() {
            var player = Minecraft.getInstance().player;
            return new com.storynpcs.creator.scene.CameraPath.Pose(player.getX(), player.getEyeY(), player.getZ(),
                    net.minecraft.util.Mth.wrapDegrees(player.getYRot()), player.getXRot());
        }

        @Override public String block() { return QuestPartScreen.AIM.block(); }
    };

    /** Where the player stands, to the half block, so places read well. */
    private static Spot here() {
        var player = Minecraft.getInstance().player;
        return new Spot(player.level().dimension().location().toString(), Math.floor(player.getX()) + 0.5,
                Math.round(player.getY() * 2) / 2.0, Math.floor(player.getZ()) + 0.5, Math.round(player.getYRot()));
    }

    @Override public Screen parent() { return parent; }
    @Override protected FormInput input() { return session.form(); }
    @Override protected EditorCatalog catalog() { return session.form().catalog(); }
    @Override protected List<FormField> buildRows(boolean all) { return session.form().fields(all); }
    @Override protected boolean isDirty() { return session.isDirty(); }
    @Override protected boolean isSaving() { return session.isSaving(); }
    @Override protected void act(FormField.Action action) {}

    @Override
    public Component getTitle() {
        String title = name.isEmpty() ? session.form().title() : name;
        if (title.isEmpty() && session.isNew()) {
            return Component.translatable("gui.storynpcs.world.new." + session.section().key());
        }
        return Component.literal(title.isEmpty() ? session.id() : title);
    }

    // ---- layout ----

    @Override
    protected void initContent() {
        int formX = contentLeft() + SIDEBAR_W + UiTheme.PAD_M;
        placeForm(formX, contentRight() - formX);
        addDetailSwitch(contentLeft(), SIDEBAR_W);
        rebuildRows();
        boolean player = session.section() == WorldSection.PLAYERS;
        if (!session.isNew()) {
            addFooterAction(Component.translatable(player ? "gui.storynpcs.world.start_over"
                    : "gui.storynpcs.world.delete"), b -> delete(player));
        }
        String play = switch (session.section()) {
            case SCENES -> "play_now";
            case EVENTS -> "start_now";
            case DUNGEONS -> "to_building";
            default -> null;
        };
        if (play != null) addFooterAction(Component.translatable("gui.storynpcs.world." + play), b -> play());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.save"), b -> save());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.close"), b -> onClose());
        refreshStatus();
        focusFirst();
    }

    /** A new place is named first. */
    private void focusFirst() {
        if (!session.isNew() || !session.form().title().isEmpty()) return;
        if (session.section() == WorldSection.TRAVEL) focusText("world.travel.name");
        if (session.section() == WorldSection.SCENES) focusText("world.scene.name");
        if (session.section() == WorldSection.EVENTS) focusText("world.event.name");
        if (session.section() == WorldSection.REGIONS) focusText("world.region.name");
        if (session.section() == WorldSection.DUNGEONS) focusText("world.dungeon.name");
        if (session.section() == WorldSection.BOARDS) focusText("world.board.name");
        if (session.section() == WorldSection.TITLES) focusText("world.title.name");
        if (session.section() == WorldSection.SITES) focusText("world.site.name");
        if (session.section() == WorldSection.CHECKS) focusText("world.check.name");
    }

    // ---- input ----

    @Override
    protected void save() {
        List<WorldForm.Problem> problems = session.form().problems();
        if (!problems.isEmpty()) {
            showProblem(problems.get(0).field(), problems.get(0).text(), problems.size());
            return;
        }
        if (!session.isDirty()) {
            showSaveResult(true, "");
            return;
        }
        WorldEditSession.Submission save = session.submit();
        PacketDistributor.sendToServer(new ServerboundWorldPayload(save.requestId(), Action.SAVE, session.section(),
                save.id(), save.json(), save.expectedRevision()));
        showSaving();
    }

    /** A scene plays where the author stands, an event begins, and to a dungeon the author goes, to build it. */
    private Action whatPlayDoes() { return session.section() == WorldSection.DUNGEONS ? Action.GO_THERE : Action.PLAY; }

    /** Saves first if that is still to be done. */
    private void play() {
        playWhenSaved = session.isDirty() || session.isNew();
        if (playWhenSaved) save();
        else WorldScreen.send(whatPlayDoes(), session.section(), session.id(), "");
        if (!session.isSaving()) playWhenSaved = false;
    }

    private void delete(boolean player) {
        if (System.currentTimeMillis() >= armedUntilMs) {
            armedUntilMs = System.currentTimeMillis() + CLICK_AGAIN_MS;
            echo(Component.translatable(player ? "gui.storynpcs.world.start_over_again"
                    : "gui.storynpcs.world.delete_again").withStyle(UiCompat.color(UiTheme.WARNING)), CLICK_AGAIN_MS);
            return;
        }
        armedUntilMs = 0;
        WorldScreen.send(Action.DELETE, session.section(), session.id(), "");
    }

    public void onResult(ClientboundWorldResultPayload result) {
        if (result.action() == Action.DELETE) {
            if (result.success()) {
                if (parent != null) parent.sayOnReturn(result.message().copy().withStyle(UiCompat.color(UiTheme.SUCCESS)));
                else if (minecraft.player != null) minecraft.player.displayClientMessage(result.message(), true);
                closed();
            } else {
                showSaveResult(false, result.message().getString());
            }
            return;
        }
        if (result.action() == whatPlayDoes()) {
            if (!result.success()) {
                showSaveResult(false, result.message().getString());
                return;
            }
            // The form would hide it.
            minecraft.setScreen(null);
            if (minecraft.player != null) minecraft.player.displayClientMessage(result.message(), true);
            return;
        }
        boolean wasNew = session.isNew();
        if (!session.onResult(result.requestId(), result.success(), result.id(), result.revision())) return;
        // A new entry can be deleted from now on.
        if (wasNew && result.success()) rebuildWidgets();
        showSaveResult(result.success(), result.message().getString());
        if (playWhenSaved && result.success()) WorldScreen.send(whatPlayDoes(), session.section(), session.id(), "");
        playWhenSaved = false;
    }

    @Override
    protected void closed() { minecraft.setScreen(parent); }

    // ---- drawing ----

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderContent(graphics, mouseX, mouseY, partialTick);
        renderSidebar(graphics, mouseX, mouseY);
    }

    /** What the entry is for, in a few words. */
    protected void renderSidebar(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = contentTop() + UiTheme.PAD_XS;
        for (var line : this.font.split(
                Component.translatable("gui.storynpcs.world.help." + session.section().key()), SIDEBAR_W)) {
            graphics.drawString(this.font, line, contentLeft(), y, UiTheme.TEXT_MUTED);
            y += this.font.lineHeight + 1;
        }
    }
}
