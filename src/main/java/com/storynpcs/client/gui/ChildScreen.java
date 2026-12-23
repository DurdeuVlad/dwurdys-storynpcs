package com.storynpcs.client.gui;

import net.minecraft.client.gui.screens.Screen;

/** A screen that goes back to the one it was opened from. */
public interface ChildScreen {

    /** The screen below this one, or null. */
    Screen parent();

    /** The nearest screen of a kind: the given one, or one it was opened from. Null when there is none. */
    static <T extends Screen> T find(Class<T> type, Screen from) {
        for (Screen screen = from; screen != null; screen = screen instanceof ChildScreen child ? child.parent() : null) {
            if (type.isInstance(screen)) return type.cast(screen);
        }
        return null;
    }
}
