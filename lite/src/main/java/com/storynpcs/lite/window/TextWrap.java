package com.storynpcs.lite.window;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Breaks long texts for the description of an item, which Minecraft shows in one line however long it is. */
public final class TextWrap {
    private static final int LONGEST = 42;

    private TextWrap() {}

    public static List<String> of(String text, int longest) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.strip().split("\\R")) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.strip().split("\\s+")) {
                if (!line.isEmpty() && line.length() + 1 + word.length() > longest) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                if (!line.isEmpty()) line.append(' ');
                line.append(word);
            }
            if (!line.isEmpty()) lines.add(line.toString());
        }
        return lines;
    }

    static List<Component> lines(String text, ChatFormatting color) {
        return of(text, LONGEST).stream().map(line -> (Component) Component.literal(line).withStyle(color)).toList();
    }
}
