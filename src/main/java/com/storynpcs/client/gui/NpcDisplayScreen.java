package com.storynpcs.client.gui;

import static com.storynpcs.client.ui.UiText.tr;

import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.editor.NpcDisplayScreenModel;
import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.network.ServerboundNpcSavePayload;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/**
 * Display sub-screen of {@link NpcEditorScreen} (issue #58 — P3-1 display
 * editor coverage). Exposes the full {@link com.storynpcs.domain.npc.NpcDisplay}
 * contract that the main editor panel does not fit: skin source resolution,
 * cloak/glow overlays, visibility, model identity, scale, tint, name
 * visibility, hitbox and boss-bar state, and the animation stance. All
 * mutation routes through the existing whole-definition save payload →
 * saveNpc, so server-side validation is identical to the command path.
 *
 * <p>Migrated onto the shared chrome (#206): the three dense columns become
 * tabbed sections so the form fits the bounded panel even on small windows —
 * fields sync into the model live, so switching tabs never loses input.
 */
public class NpcDisplayScreen extends UiScreen {

    private static String[] tabs() {
        return new String[] {tr("gui.storynpcs.npc_display.appearance"), tr("gui.storynpcs.npc_display.model_body"), tr("gui.storynpcs.npc_display.identity_parts")};
    }
    private static final int ROW_PITCH = UiTheme.BUTTON_H + 4;

    private final NpcDisplayScreenModel model;
    private int tab = 0;
    private long expectedRevision;
    private final PayloadBoundRequestId saveRequestId = new PayloadBoundRequestId();

    public NpcDisplayScreen(NpcDefinition npc) {
        this(npc, 0L);
    }

    public NpcDisplayScreen(NpcDefinition npc, long expectedRevision) {
        super(Component.translatableEscape("gui.storynpcs.npc_display.display",
                    (npc.getId() != null ? npc.getId().toString() : "?")));
        this.model = new NpcDisplayScreenModel(npc);
        this.expectedRevision = Math.max(0L, expectedRevision);
    }

    public NpcDisplayScreenModel getModel() { return model; }

    @Override
    public boolean isPauseScreen() { return true; }

    public void onSaveResult(UUID requestId, boolean success, String message, long revision) {
        if (!saveRequestId.matchesCurrent(requestId)) return;
        model.setStatus(message, !success);
        syncStatus();
        // The response revision is authoritative on success AND on rejection —
        // never guess with ++.
        expectedRevision = Math.max(0L, revision);
        saveRequestId.acknowledge(requestId);
    }

    private String lastEchoed;

    @Override
    protected void onStatusExpired() {
        lastEchoed = null; // identical later results may echo again
    }

    private void syncStatus() {
        String msg = model.getStatusMessage();
        // Rebuilds re-run initContent — don't replay an identical echo.
        if (!msg.isEmpty() && !msg.equals(lastEchoed)) {
            lastEchoed = msg;
            echo(Component.literal(msg)
                    .withColor(model.isStatusError() ? UiTheme.DANGER : UiTheme.TEXT), 4000);
        }
    }

    @Override
    protected void initContent() {
        // Section tabs — model state is live-synced, so switching is lossless.
        int tabW = Math.max(50, (contentWidth() - UiTheme.PAD_S * (tabs().length - 1)) / tabs().length);
        for (int i = 0; i < tabs().length; i++) {
            final int t = i;
            Button tabBtn = Button.builder(Component.literal(tabs()[i]), b -> {
                tab = t;
                rebuildWidgets();
            }).bounds(contentLeft() + i * (tabW + UiTheme.PAD_S), contentTop(), tabW,
                    UiTheme.BUTTON_H).build();
            tabBtn.active = tab != i;
            addRenderableWidget(tabBtn);
        }

        // Two columns per tab keep the dense-editor feel inside the bounded band.
        int colW = Math.max(60, (contentWidth() - UiTheme.PAD_L) / 2);
        int y = contentTop() + UiTheme.BUTTON_H + UiTheme.PAD_M;
        int rightX = contentLeft() + colW + UiTheme.PAD_L;

        switch (tab) {
            case 0 -> { initAppearance(contentLeft(), y, colW, rightX); }
            case 1 -> { initModel(contentLeft(), y, colW, rightX); }
            case 2 -> { initIdentity(contentLeft(), y, colW, rightX); }
        }

        addFooterAction(Component.translatable("gui.storynpcs.npc_display.save"), b -> {
            if (model.apply() != null) {
                syncStatus();
                return; // error status already set by apply()
            }
            sendSave(tr("gui.storynpcs.npc_display.saving_display_definition"));
            syncStatus();
        });
        addFooterAction(Component.translatable("gui.storynpcs.npc_display.back"), b -> {
            // apply() is atomic — a validation failure commits nothing, so on
            // error we stay and surface it instead of silently losing edits.
            if (model.apply() != null) {
                syncStatus();
                return;
            }
            minecraft.setScreen(new NpcEditorScreen(model.getNpc(), expectedRevision));
        });
        syncStatus();
    }

    private void initAppearance(int x, int y, int w, int rightX) {
        int ly = y;
        addRenderableWidget(cycleButton(x, ly, w, tr("gui.storynpcs.npc_display.skin_source"),
                NpcDisplayScreenModel.SKIN_SOURCES[model.getSkinSourceIdx()],
                b -> model.cycleSkinSource(1)));
        ly += ROW_PITCH; field(x, ly, w, tr("gui.storynpcs.npc_display.skin_texture"), model.getSkinTexture(), model::setSkinTexture);
        ly += ROW_PITCH; field(x, ly, w, tr("gui.storynpcs.npc_display.skin_url"), model.getSkinUrl(), model::setSkinUrl);
        ly += ROW_PITCH; field(x, ly, w, tr("gui.storynpcs.npc_display.skin_player"), model.getSkinPlayer(), model::setSkinPlayer, 64);

        int ry = y;
        field(rightX, ry, w, tr("gui.storynpcs.npc_display.cloak_texture"), model.getCloakTexture(), model::setCloakTexture);
        ry += ROW_PITCH; field(rightX, ry, w, tr("gui.storynpcs.npc_display.glow_texture"), model.getGlowTexture(), model::setGlowTexture);
        ry += ROW_PITCH; addRenderableWidget(toggleButton(rightX, ry, w, tr("gui.storynpcs.npc_display.overlay_glow"), model.isOverlayGlowing(),
                b -> model.toggleOverlayGlowing()));
        ry += ROW_PITCH; addRenderableWidget(toggleButton(rightX, ry, w, tr("gui.storynpcs.npc_display.show_layers"), model.isShowLayers(),
                b -> model.toggleShowLayers()));
    }

    private void initModel(int x, int y, int w, int rightX) {
        int ly = y;
        addRenderableWidget(cycleButton(x, ly, w, tr("gui.storynpcs.npc_display.visibility"),
                NpcDisplayScreenModel.VISIBILITIES[model.getVisibilityIdx()],
                b -> model.cycleVisibility(1)));
        ly += ROW_PITCH; field(x, ly, w, tr("gui.storynpcs.npc_display.model_type"), model.getModelType(), model::setModelType, 256);
        ly += ROW_PITCH; field(x, ly, w, tr("gui.storynpcs.npc_display.model_id"), model.getModelId(), model::setModelId, 256);
        ly += ROW_PITCH; field(x, ly, w, tr("gui.storynpcs.npc_display.model_size_1_30"), model.getModelSize(), model::setModelSize, 8);
        ly += ROW_PITCH; field(x, ly, w, tr("gui.storynpcs.npc_display.tint_hex"), model.getTint(), model::setTint, 7);

        int ry = y;
        field(rightX, ry, w, tr("gui.storynpcs.npc_display.scale_x"), model.getScaleX(), model::setScaleX, 10);
        ry += ROW_PITCH; field(rightX, ry, w, tr("gui.storynpcs.npc_display.scale_y"), model.getScaleY(), model::setScaleY, 10);
        ry += ROW_PITCH; field(rightX, ry, w, tr("gui.storynpcs.npc_display.scale_z"), model.getScaleZ(), model::setScaleZ, 10);
        ry += ROW_PITCH; addRenderableWidget(toggleButton(rightX, ry, w, tr("gui.storynpcs.npc_display.living_animation"), model.isLivingAnimation(),
                b -> model.toggleLivingAnimation()));
        ry += ROW_PITCH; addRenderableWidget(cycleButton(rightX, ry, w, tr("gui.storynpcs.npc_display.variant"),
                NpcDisplayScreenModel.VARIANTS[model.getVariantIdx()],
                b -> model.cycleVariant(1)));
    }

    private void initIdentity(int x, int y, int w, int rightX) {
        int ly = y;
        addRenderableWidget(toggleButton(x, ly, w, tr("gui.storynpcs.npc_display.show_name"), model.isShowName(),
                b -> model.toggleShowName()));
        ly += ROW_PITCH; addRenderableWidget(cycleButton(x, ly, w, tr("gui.storynpcs.npc_display.name_mode"),
                NpcDisplayScreenModel.NAME_MODES[model.getNameModeIdx()],
                b -> model.cycleNameMode(1)));
        ly += ROW_PITCH; addRenderableWidget(cycleButton(x, ly, w, tr("gui.storynpcs.npc_display.hitbox"),
                NpcDisplayScreenModel.HITBOX_MODES[model.getHitboxIdx()],
                b -> model.cycleHitbox(1)));
        ly += ROW_PITCH; addRenderableWidget(cycleButton(x, ly, w, tr("gui.storynpcs.npc_display.stance"),
                NpcDisplayScreenModel.ANIMATION_STANCES[model.getStanceIdx()],
                b -> model.cycleStance(1)));
        ly += ROW_PITCH; addRenderableWidget(cycleButton(x, ly, w, tr("gui.storynpcs.npc_display.boss_bar"),
                NpcDisplayScreenModel.BOSS_BAR_MODES[model.getBossBarModeIdx()],
                b -> model.cycleBossBarMode(1)));
        ly += ROW_PITCH; addRenderableWidget(cycleButton(x, ly, w, tr("gui.storynpcs.npc_display.boss_bar_color"),
                NpcDisplayScreenModel.BOSS_BAR_COLORS[model.getBossBarColorIdx()],
                b -> model.cycleBossBarColor(1)));

        int ry = y;
        addRenderableWidget(cycleButton(rightX, ry, w, tr("gui.storynpcs.npc_display.part"),
                NpcDisplayScreenModel.BODY_PARTS[model.getBodyPartIdx()]
                        + (model.isPartEnabled() ? " *" : ""),
                b -> model.cycleBodyPart(1)));
        ry += ROW_PITCH; addRenderableWidget(toggleButton(rightX, ry, w, tr("gui.storynpcs.npc_display.part_enabled"), model.isPartEnabled(),
                b -> model.setPartEnabled(!model.isPartEnabled())));
        ry += ROW_PITCH; field(rightX, ry, w, tr("gui.storynpcs.npc_display.part_type"), model.getPartType(), model::setPartType, 3);
        ry += ROW_PITCH; field(rightX, ry, w, tr("gui.storynpcs.npc_display.part_color_hex"), model.getPartColor(), model::setPartColor, 7);
        ry += ROW_PITCH; addRenderableWidget(cycleButton(rightX, ry, w, tr("gui.storynpcs.npc_display.part_anim"),
                NpcDisplayScreenModel.PART_BEHAVIORS[model.getPartBehaviorIdx()],
                b -> model.cyclePartBehavior(1)));
    }

    // ── Widget helpers ──────────────────────────────────────────────────────

    private void field(int x, int y, int w, String label, String value,
                       java.util.function.Consumer<String> responder) {
        field(x, y, w, label, value, responder, 512);
    }

    private void field(int x, int y, int w, String label, String value,
                       java.util.function.Consumer<String> responder, int maxLength) {
        EditBox box = new EditBox(this.font, x, y, w, UiTheme.BUTTON_H, Component.literal(label));
        // Match the domain's boundedText bounds so the widget never visually
        // accepts what the model would later truncate or reject.
        box.setMaxLength(maxLength);
        box.setValue(value != null ? value : "");
        box.setHint(Component.literal(label));
        // Live-sync into the model so a cycle/toggle/tab rebuild never loses
        // text the user already typed into another field.
        box.setResponder(responder);
        addRenderableWidget(box);
    }

    private Button cycleButton(int x, int y, int w, String label, String value,
                               Button.OnPress onPress) {
        return Button.builder(Component.literal(label + ": " + value), b -> {
            onPress.onPress(b);
            rebuildWidgets();
        }).bounds(x, y, w, UiTheme.BUTTON_H).build();
    }

    private Button toggleButton(int x, int y, int w, String label, boolean value,
                                Button.OnPress onPress) {
        return Button.builder(
                Component.literal(label + ": " + (value ? "§aON" : "§cOFF")), b -> {
            onPress.onPress(b);
            rebuildWidgets();
        }).bounds(x, y, w, UiTheme.BUTTON_H).build();
    }

    private void sendSave(String pendingMessage) {
        NpcDefinition def = model.getNpc();
        if (def.getId() == null) {
            model.setStatus(tr("gui.storynpcs.npc_display.cannot_save_npc_has_no_id"), true);
            return;
        }
        model.setStatus(pendingMessage, false);
        String submittedJson = NpcDefinitionSerde.toJson(def);
        UUID requestId = saveRequestId.forPayload(submittedJson);
        PacketDistributor.sendToServer(new ServerboundNpcSavePayload(
                def.getId().toString(), submittedJson, expectedRevision, requestId));
    }
}
