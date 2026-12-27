package com.storynpcs.client.gui;

import static com.storynpcs.client.ui.UiText.tr;

import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.check.CheckRollView;
import com.storynpcs.client.check.CheckText;
import com.storynpcs.client.gui.model.PortraitFit;
import com.storynpcs.client.model.DialogueScreenModel;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.entity.FakeLivingEntity;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.network.ServerboundDialogueChoosePayload;
import com.storynpcs.network.ServerboundToolSessionClosePayload;
import com.storynpcs.service.CheckTag;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import com.storynpcs.compat.net.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Player dialogue screen for an NPC conversation node. Migrated onto the
 * shared {@link UiScreen} chrome (issue #205): the speaker name rides the
 * panel header, the node text word-wraps inside the content band, options are
 * kit buttons bottom-anchored above the footer, and a lit entity portrait —
 * the NPC under the crosshair at open time, carried across node transitions —
 * replaces the unlit silhouette bleed-through reported in audit D3.
 *
 * <p>Digit shortcuts 1–9, consequence hint tags and terminal-node Close are
 * preserved; Esc closes via {@link DialogueScreenModel#handleKeyPress}.
 */
public class DialogueScreen extends UiScreen {

    private static final int OPTION_H = 20;
    private static final int OPTION_GAP = 4;
    private static final int PORTRAIT_W = 84;
    private static final int MIN_TEXT_H = 24;
    private static final int MIN_TEXT_W = 40;
    private static final UUID ZERO_SESSION = new UUID(0L, 0L);

    private final DialogueScreenModel model;
    private final UUID sessionId;
    private final LivingEntity portrait;
    /** True only while the portrait entity is being drawn; read by the NPC renderer. */
    private boolean drawingPortrait;

    public boolean isDrawingPortrait() {
        return drawingPortrait;
    }
    private boolean soundPlayed = false;
    /** The dice that decided on this line, or null. The line waits until they lie still. */
    private CheckRollView roll;
    private final List<Button> answers = new ArrayList<>();

    public DialogueScreen(DialogueScreenModel model, UUID sessionId, LivingEntity portrait) {
        super(Component.literal(
                model.getNpcName().isEmpty() ? tr("gui.storynpcs.dialogue.dialogue") : model.getNpcName()));
        this.model = model;
        this.sessionId = sessionId != null ? sessionId : new UUID(0L, 0L);
        this.portrait = portrait;
    }

    public static DialogueScreen create(
            String dialogueId,
            String nodeId,
            String text,
            String sound,
            List<String> options,
            boolean isTerminal,
            String npcName,
            List<String> optionHints,
            UUID sessionId,
            List<String> optionTokens,
            List<Optional<CheckTag>> optionChecks,
            CheckRollView roll
    ) {
        DialogueScreen screen = create(dialogueId, nodeId, text, sound, options, isTerminal, npcName,
                optionHints, sessionId, optionTokens, resolvePortrait(npcName, sessionId));
        screen.model.withChecks(optionChecks, System::currentTimeMillis);
        screen.roll = roll;
        return screen;
    }

    public static DialogueScreen create(
            String dialogueId, String nodeId, String text, String sound,
            List<String> options, boolean isTerminal, String npcName,
            List<String> optionHints, UUID sessionId, List<String> optionTokens,
            LivingEntity portrait
    ) {
        final List<String> tokens = optionTokens != null ? optionTokens : List.of();
        DialogueScreenModel model = new DialogueScreenModel(
                dialogueId,
                nodeId,
                text,
                sound,
                options,
                isTerminal,
                // The server accepts only the opaque single-use token issued for
                // this option (P5-2) — never a raw index.
                index -> PacketDistributor.sendToServer(new ServerboundDialogueChoosePayload(
                        sessionId, UUID.randomUUID(),
                        index >= 0 && index < tokens.size() ? tokens.get(index) : "")),
                npcName,
                optionHints,
                optionTokens
        );
        return new DialogueScreen(model, sessionId, portrait);
    }

    /** The player ends the talk, with the button or with Escape. */
    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new ServerboundToolSessionClosePayload(
                ServerboundToolSessionClosePayload.DIALOGUE, sessionId));
        super.onClose();
    }

    /**
     * The NPC this node belongs to, resolved through progressively weaker
     * identity evidence. The payload's {@code npcName} is a speaker label
     * (per-node override → display name → graph title), so it does not always
     * equal the entity's name — name-matching tiers run first, then a tight
     * interact-range scan, then the previous screen's portrait when the same
     * session continues (a speaker change mid-dialogue must not drop it).
     */
    private static LivingEntity resolvePortrait(String npcName, UUID sessionId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return null;
        }
        // Strongest evidence first: a still-open screen of the same session
        // knows the speaker — a speaker change mid-dialogue must not drop the
        // portrait. Zero UUID marks sessionless (terminal) payloads.
        if (mc.screen instanceof DialogueScreen previous && previous.portrait != null
                && !ZERO_SESSION.equals(sessionId) && previous.sessionId.equals(sessionId)) {
            return previous.portrait;
        }
        boolean nameKnown = npcName != null && !npcName.isBlank();
        if (nameKnown && mc.crosshairPickEntity instanceof LivingEntity living
                && isPortraitable(living) && npcName.equals(living.getName().getString())) {
            return living;
        }
        if (!nameKnown) {
            return null;
        }
        // The payload lands a tick or two after the interact, so the crosshair
        // pick is often empty — scan for the named NPC instead.
        LivingEntity named = nearest(mc, e -> npcName.equals(e.getName().getString()), 64.0);
        if (named != null) {
            return named;
        }
        // Speaker-override nodes can't name-match; the NPC the player could
        // have interacted with is within reach regardless of what it's called.
        return nearest(mc, ignored -> true, 9.0); // 3-block entity interaction reach
    }

    /** Whoever stands in front of the player, for a conversation that is only tried out. */
    static LivingEntity nearestNpc() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null || mc.player == null ? null : nearest(mc, ignored -> true, 36.0);
    }

    private static LivingEntity nearest(Minecraft mc,
            java.util.function.Predicate<LivingEntity> predicate, double maxDistSq) {
        LivingEntity best = null;
        double bestDist = maxDistSq;
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity living && isPortraitable(living) && predicate.test(living)) {
                double dist = living.distanceToSqr(mc.player);
                if (dist < bestDist) {
                    best = living;
                    bestDist = dist;
                }
            }
        }
        return best;
    }

    private static boolean isPortraitable(LivingEntity entity) {
        return entity instanceof StoryNpcEntity || entity instanceof FakeLivingEntity;
    }

    public DialogueScreenModel getModel() {
        return model;
    }

    @Override
    protected void initContent() {
        if (!isWaitingForDice()) playVoice();
        addAnswers();

        // Esc always closes; the footer keeps the affordance visible on every
        // node (terminal nodes included) rather than only at the end.
        addFooterAction(Component.literal(model.isTerminal() ? tr("gui.storynpcs.dialogue.close_esc") : tr("gui.storynpcs.dialogue.close")),
                b -> { model.close(); onClose(); });
    }

    private boolean isWaitingForDice() { return roll != null && roll.isCovering(); }

    private void playVoice() {
        // init() also fires on window resize, so guard against replaying the same line.
        String soundId = model.getSound();
        if (!soundPlayed && soundId != null && !soundId.isBlank()) {
            soundPlayed = true;
            ResourceLocation rl = ResourceLocation.tryParse(soundId);
            if (rl != null) {
                Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(
                        rl, SoundSource.VOICE, 1.0F, 1.0F, RandomSource.create(), false, 0,
                        SoundInstance.Attenuation.NONE, 0.0, 0.0, 0.0, true));
            }
        }
    }

    private void addAnswers() {
        answers.clear();
        // Clamp the option stack to the band: a long dialogue keeps digit
        // shortcuts for every option, but only the ones that fit render.
        int count = Math.min(model.getOptionCount(), maxVisibleOptions());
        int optionsTop = optionsTop();
        for (int i = 0; i < count; i++) {
            final int optionIndex = i;
            answers.add(addRenderableWidget(FlatButton.builder(Component.empty(), b -> model.chooseOption(optionIndex))
                    .bounds(contentLeft(), optionsTop + i * (OPTION_H + OPTION_GAP),
                            contentWidth(), OPTION_H)
                    .build()));
        }
        updateAnswers();
    }

    /** What the answers say, and whether they can be chosen: a locked one tells how long it takes. */
    private void updateAnswers() {
        for (int i = 0; i < answers.size(); i++) {
            Button answer = answers.get(i);
            CheckTag check = model.getCheck(i);
            var label = Component.literal((i + 1) + ". ");
            if (check != null) label.append(CheckText.tag(check, model.getWaitSeconds(i))).append(" ");
            label.append(model.getOptions().get(i));
            // Consequence hints render dimmed so choices are informed without visual noise
            String hint = model.getOptionHint(i);
            if (!hint.isEmpty()) label.append(Component.literal(" [" + hint + "]").withStyle(
                    model.isLocked(i) ? ChatFormatting.DARK_GRAY : ChatFormatting.YELLOW));
            boolean isNew = !label.equals(answer.getMessage());
            answer.active = !model.isLocked(i);
            answer.visible = !isWaitingForDice();
            if (!isNew) continue;
            answer.setMessage(label);
            if (check != null) answer.setTooltip(Tooltip.create(CheckText.details(check, model.getWaitSeconds(i))));
        }
    }

    @Override
    public void tick() {
        super.tick();
        updateAnswers();
        if (!isWaitingForDice()) playVoice();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (isWaitingForDice()) {
            roll.skip();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Options that fit the band while leaving room for at least a line of text. */
    private int maxVisibleOptions() {
        int usable = contentBottom() - contentTop() - MIN_TEXT_H;
        return Math.max(0, usable / (OPTION_H + OPTION_GAP));
    }

    private int optionsTop() {
        return contentBottom()
                - Math.min(model.getOptionCount(), maxVisibleOptions()) * (OPTION_H + OPTION_GAP);
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int textLeft = contentLeft();
        int textWidth = contentWidth();
        // The rail only exists while the band is wide enough to still hold text
        // beside it. An NPC whom an answer has sent away is still the one who speaks.
        if (portrait != null
                && contentWidth() >= PORTRAIT_W + MIN_TEXT_W) {
            int railBottom = Math.max(contentTop() + 1, optionsTop() - UiTheme.PAD_S);
            int railRight = contentLeft() + PORTRAIT_W;
            graphics.fill(contentLeft(), contentTop(), railRight, railBottom, UiTheme.FIELD_BG);
            // A big NPC's own box reaches further up, so ask the projection.
            var look = portrait instanceof StoryNpcEntity npc ? npc.displayProjection() : null;
            float height = look != null ? look.hitbox().height() : portrait.getBbHeight();
            float width = look != null
                    ? PortraitFit.drawnWidth(look.hitbox().width(), !look.isMob())
                    : PortraitFit.drawnWidth(portrait.getBbWidth(), false);
            drawingPortrait = true;
            try {
                int size = PortraitFit.pixelsPerBlock(PORTRAIT_W, railBottom - contentTop(), width, height);
                int middleX = (contentLeft() + railRight) / 2;
                int middleY = (contentTop() + railBottom) / 2;
                // The figure is anchored at its feet, half its height below the middle of the rail.
                int feet = middleY + Math.round(height / 2 * size);
                graphics.enableScissor(contentLeft(), contentTop(), railRight, railBottom);
                InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, middleX, feet, size,
                        middleX - mouseX, middleY - mouseY, portrait);
                graphics.disableScissor();
            } finally {
                drawingPortrait = false;
            }
            textLeft = railRight + UiTheme.PAD_M;
            textWidth = Math.max(1, contentRight() - textLeft);
        }
        if (isWaitingForDice()) {
            roll.drawCentered(graphics, textLeft, contentTop(), textLeft + textWidth, contentBottom());
            return;
        }
        int textTop = contentTop() + UiTheme.PAD_S;
        if (roll != null) {
            for (var line : this.font.split(CheckText.result(roll.roll()), textWidth)) {
                graphics.drawString(this.font, line, textLeft, textTop, UiTheme.TEXT);
                textTop += this.font.lineHeight + 1;
            }
            textTop += UiTheme.PAD_S;
        }
        graphics.drawWordWrap(this.font, Component.literal(model.getText()), textLeft, textTop, textWidth, UiTheme.TEXT);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (isWaitingForDice() && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            roll.skip();
            return true;
        }
        // A focused widget owns Enter/Space (footer Close, option buttons);
        // otherwise they fall through to the model's hovered-option path.
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER
                || keyCode == GLFW.GLFW_KEY_SPACE) && getFocused() != null) {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (model.handleKeyPress(keyCode)) {
            if (model.isClosed()) {
                this.onClose();
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
