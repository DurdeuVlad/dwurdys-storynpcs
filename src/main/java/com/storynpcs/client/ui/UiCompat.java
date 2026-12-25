package com.storynpcs.client.ui;

import net.minecraft.network.chat.Style;
import org.joml.Quaternionf;

import java.util.function.UnaryOperator;

/** Small client calls that later Minecraft versions have built in. */
public final class UiCompat {

    private UiCompat() {}

    /** Text colour for {@code withStyle}; the alpha byte of theme colours is not part of a text colour. */
    public static UnaryOperator<Style> color(int rgb) {
        return style -> style.withColor(rgb & 0xFFFFFF);
    }

    /**
     * Turns something towards the camera with x to the right and z towards the
     * viewer. Up to 1.20.6 the camera rotation itself points the other way.
     */
    public static Quaternionf facing(Quaternionf camera) {
        return new Quaternionf(camera).rotateY((float) Math.PI);
    }
}
