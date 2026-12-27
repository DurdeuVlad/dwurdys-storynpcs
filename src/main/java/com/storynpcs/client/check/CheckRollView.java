package com.storynpcs.client.check;

import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.service.CheckRoll;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Draws the dice of a skill check. A conversation takes the roll over and waits for it; when none goes on,
 * such as after an answer that opens a shop, it is drawn above whatever the player looks at.
 */
public final class CheckRollView {

    private static final int DIE = 30;
    private static final int GAP = 6;
    private static final int UNTAKEN_MS = 1_000;

    private static final AtomicReference<CheckRollView> CURRENT = new AtomicReference<>();

    private final RollTimeline time;
    private final long startedAt = Util.getMillis();
    private int lastTurn = -1;
    private boolean landed;

    private CheckRollView(CheckRoll roll) {
        time = new RollTimeline(roll, startedAt, StoryNpcsClientConfig.ROLL_DICE.get());
    }

    public static void start(CheckRoll roll) { CURRENT.set(new CheckRollView(roll)); }

    /** The roll that belongs to the line that comes now, or null. It is no longer drawn by itself then. */
    public static CheckRollView take() {
        CheckRollView view = CURRENT.getAndSet(null);
        return view != null && Util.getMillis() - view.startedAt < UNTAKEN_MS ? view : null;
    }

    public CheckRoll roll() { return time.roll(); }

    public boolean isCovering() { return time.isCovering(Util.getMillis()); }

    public void skip() { time.skip(Util.getMillis()); }

    /** For a roll that no conversation took over. */
    public static void drawAlone(GuiGraphicsExtractor graphics) {
        CheckRollView current = CURRENT.get();
        if (current == null) return;
        if (!current.time.isShown(Util.getMillis())) {
            CURRENT.set(null);
            return;
        }
        Font font = Minecraft.getInstance().font;
        int width = current.width(font);
        current.draw(graphics, (graphics.guiWidth() - width) / 2, graphics.guiHeight() / 5);
    }

    /** In the middle of a part of the screen. */
    public void drawCentered(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom) {
        Font font = Minecraft.getInstance().font;
        draw(graphics, (left + right - width(font)) / 2, Math.max(top, (top + bottom - height(font)) / 2));
    }

    private int width(Font font) {
        int dice = roll().faces().size() * (DIE + GAP) - GAP;
        int text = Math.max(font.width(roll().name()), Math.max(font.width(CheckText.sum(roll())), font.width(CheckText.verdict(roll()))));
        return Math.max(dice, text) + 2 * UiTheme.PAD_L;
    }

    private int height(Font font) {
        return 2 * UiTheme.PAD_M + 3 * (font.lineHeight + UiTheme.PAD_XS) + (roll().faces().isEmpty() ? 0 : DIE + UiTheme.PAD_M);
    }

    private void draw(GuiGraphicsExtractor graphics, int left, int top) {
        long now = Util.getMillis();
        sounds(now);
        Font font = Minecraft.getInstance().font;
        int width = width(font);
        int middle = left + width / 2;
        boolean done = time.hasLanded(now);
        int result = roll().passed() ? UiTheme.SUCCESS : UiTheme.DANGER;
        graphics.nextStratum();
        graphics.fill(left, top, left + width, top + height(font), UiTheme.SURFACE_HEADER);
        graphics.outline(left, top, width, height(font), done ? result : UiTheme.BORDER);
        int y = top + UiTheme.PAD_M;
        graphics.centeredText(font, roll().name(), middle, y, 0xFF000000 | roll().color());
        y += font.lineHeight + UiTheme.PAD_XS;
        List<Integer> faces = time.faces(now);
        if (!faces.isEmpty()) {
            y += UiTheme.PAD_S;
            int x = middle - (faces.size() * (DIE + GAP) - GAP) / 2;
            for (int face : faces) {
                drawDie(graphics, font, x, y, face, done ? result : UiTheme.CONTROL_BORDER);
                x += DIE + GAP;
            }
            y += DIE + UiTheme.PAD_S;
        }
        if (done) {
            graphics.centeredText(font, CheckText.sum(roll()), middle, y, UiTheme.TEXT);
            graphics.centeredText(font, CheckText.verdict(roll()), middle, y + font.lineHeight + UiTheme.PAD_XS, UiTheme.TEXT);
        }
    }

    private static void drawDie(GuiGraphicsExtractor graphics, Font font, int x, int y, int face, int border) {
        // Without its corners a square looks like a die.
        graphics.fill(x + 1, y, x + DIE - 1, y + DIE, UiTheme.FIELD_BG);
        graphics.fill(x, y + 1, x + DIE, y + DIE - 1, UiTheme.FIELD_BG);
        graphics.fill(x + 1, y, x + DIE - 1, y + 1, border);
        graphics.fill(x + 1, y + DIE - 1, x + DIE - 1, y + DIE, border);
        graphics.fill(x, y + 1, x + 1, y + DIE - 1, border);
        graphics.fill(x + DIE - 1, y + 1, x + DIE, y + DIE - 1, border);
        String number = String.valueOf(face);
        float size = number.length() > 2 ? 1.5F : 2.0F;
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + DIE / 2.0F - font.width(number) * size / 2 + size / 2, y + DIE / 2.0F - 3.5F * size);
        graphics.pose().scale(size, size);
        graphics.text(font, number, 0, 0, UiTheme.TEXT, false);
        graphics.pose().popMatrix();
    }

    private void sounds(long now) {
        if (landed) return;
        if (time.hasLanded(now)) {
            landed = true;
            play(roll().passed() ? SoundEvents.PLAYER_LEVELUP : SoundEvents.NOTE_BLOCK_BASS.value(), roll().passed() ? 1.4F : 0.6F, 0.5F);
            Minecraft.getInstance().getNarrator().saySystemNow(CheckText.result(roll()));
            return;
        }
        int turn = time.turn(now);
        if (turn != lastTurn) play(SoundEvents.BONE_BLOCK_HIT, 1.2F + turn * 0.03F, 0.4F);
        lastTurn = turn;
    }

    private static void play(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(sound.location(), SoundSource.PLAYERS, volume,
                pitch, net.minecraft.util.RandomSource.create(), false, 0,
                net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE, 0, 0, 0, true));
    }
}
