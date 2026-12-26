package com.storynpcs.lite.window;

import com.storynpcs.creator.gui.CustomGuiLayout;
import com.storynpcs.domain.role.RoleSerde;
import com.storynpcs.network.ClientboundCustomGuiOpenPayload;
import com.storynpcs.network.ServerboundCustomGuiActionPayload;
import com.storynpcs.network.ServerboundPanelActionPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A window that an author laid out. A dialog has no free places, so its parts stand below each
 * other: first the texts, then the fields, then the buttons, each from top to bottom.
 */
final class OwnGui {
    private static final int LONGEST_INPUT = 128;

    private record Part(String path, CustomGuiLayout.GuiElement element, int x, int y) {}

    private OwnGui() {}

    static void show(ServerPlayer player, Answers answers, ClientboundCustomGuiOpenPayload payload) {
        CustomGuiLayout layout = RoleSerde.fromJson(payload.layoutJson(), CustomGuiLayout.class).orElseThrow();
        List<Part> parts = new ArrayList<>();
        collect(layout.getRoot(), "0", 0, 0, parts);
        parts.sort(Comparator.comparingInt(Part::y).thenComparingInt(Part::x));

        Window window = new Window(player, Component.literal(layout.getId().getPath()));
        Map<String, String> inputs = new LinkedHashMap<>(); // the key in the window, the path in the layout
        for (Part part : parts) {
            switch (part.element().getType()) {
                case "label" -> window.say(label(part.element()));
                case "input" -> {
                    String key = "input" + inputs.size();
                    inputs.put(key, part.path());
                    window.line(key, label(part.element()), "", LONGEST_INPUT);
                }
                default -> {}
            }
        }
        for (Part part : parts) {
            if (!part.element().getType().equals("button")) continue;
            window.button(label(part.element()), null, answer -> {
                Map<String, String> written = new LinkedHashMap<>();
                inputs.forEach((key, path) -> written.put(path, String.valueOf(answer.getText(key))));
                answers.send(player, new ServerboundCustomGuiActionPayload(payload.sessionId(), UUID.randomUUID(),
                        payload.layoutId(), part.path(), RoleSerde.toJson(written)));
            });
        }
        window.exit(Component.translatable("gui.storynpcs.custom_gui.close"), () -> {
            answers.send(player, new ServerboundPanelActionPayload(payload.sessionId(), UUID.randomUUID(),
                    "custom_gui:" + payload.layoutId(), "close", ""));
            Window.close(player);
        }).open();
    }

    /** @param path the places among its brothers from the root on, as the mod names a part */
    private static void collect(CustomGuiLayout.GuiElement element, String path, int left, int top, List<Part> parts) {
        int x = left + element.getX();
        int y = top + element.getY();
        parts.add(new Part(path, element, x, y));
        for (int i = 0; i < element.getChildren().size(); i++) {
            collect(element.getChildren().get(i), path + "/" + i, x, y, parts);
        }
    }

    private static Component label(CustomGuiLayout.GuiElement element) {
        return element.getTextKey() != null && !element.getTextKey().isBlank()
                ? Component.translatable(element.getTextKey())
                : Component.literal(element.getName() == null ? "" : element.getName());
    }
}
