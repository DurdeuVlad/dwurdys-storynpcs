package com.storynpcs.client.hud;

import com.storynpcs.network.ClientboundFadePayload;
import net.minecraft.util.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.neoforge.client.gui.GuiLayer;
import net.minecraft.util.Mth;

import java.util.concurrent.atomic.AtomicReference;

/** The screen goes black for a moment, while a place changes or a scene begins. */
public final class FadeLayer implements GuiLayer {

    private record Shown(ClientboundFadePayload fade, long since) {}

    private static final AtomicReference<Shown> SHOWN = new AtomicReference<>();
    private static final float MS_PER_TICK = 50;

    public static void start(ClientboundFadePayload payload) { SHOWN.set(new Shown(payload, Util.getMillis())); }

    public static void clear() { SHOWN.set(null); }

    @Override
    public void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Shown shown = SHOWN.get();
        if (shown == null) return;
        float age = (Util.getMillis() - shown.since()) / MS_PER_TICK;
        var fade = shown.fade();
        float whole = fade.toBlack() + fade.black();
        if (age >= whole + fade.clearing()) {
            SHOWN.compareAndSet(shown, null);
            return;
        }
        float dark = age < fade.toBlack() ? age / fade.toBlack() : age < whole ? 1 : 1 - (age - whole) / fade.clearing();
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), Mth.clamp((int) (255 * dark), 0, 255) << 24);
    }
}
