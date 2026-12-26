package com.storynpcs.client.gui;

import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * The player's own settings, opened from the Mods list. Forge for 1.20.1 has
 * no built-in screen for a config file. A left click steps to the next value,
 * a right click steps back.
 */
public final class ClientSettingsScreen extends UiScreen {

    private static final int ROW_STEP = UiTheme.BUTTON_H + UiTheme.PAD_S;

    private final Screen parent;
    private int row;

    public ClientSettingsScreen(Screen parent) {
        super(Component.translatable("storynpcs.configuration.title"));
        this.parent = parent;
    }

    @Override
    protected void initContent() {
        row = 0;
        toggle("showTracker", StoryNpcsClientConfig.SHOW_TRACKER);
        side("trackerSide", StoryNpcsClientConfig.TRACKER_SIDE);
        percent("trackerHeight", StoryNpcsClientConfig.TRACKER_HEIGHT, 0, 100, 10);
        percent("trackerScale", StoryNpcsClientConfig.TRACKER_SCALE, 50, 200, 25);
        add("trackerMaxQuests", () -> Component.literal(String.valueOf(StoryNpcsClientConfig.TRACKER_MAX_QUESTS.get())),
                direction -> StoryNpcsClientConfig.TRACKER_MAX_QUESTS.set(
                        step(StoryNpcsClientConfig.TRACKER_MAX_QUESTS.get(), direction, 1, 10, 1)));
        toggle("showArrows", StoryNpcsClientConfig.SHOW_ARROWS);
        toggle("suggestQuests", StoryNpcsClientConfig.SUGGEST_QUESTS);
        toggle("showToasts", StoryNpcsClientConfig.SHOW_TOASTS);
        toggle("showParty", StoryNpcsClientConfig.SHOW_PARTY);
        side("partySide", StoryNpcsClientConfig.PARTY_SIDE);
        percent("partyHeight", StoryNpcsClientConfig.PARTY_HEIGHT, 0, 100, 10);
        percent("partyScale", StoryNpcsClientConfig.PARTY_SCALE, 50, 200, 25);
        toggle("downloadSkins", StoryNpcsClientConfig.DOWNLOAD_SKINS);
        toggle("editorShowsAll", StoryNpcsClientConfig.EDITOR_SHOWS_ALL);
        addFooterAction(CommonComponents.GUI_DONE, b -> onClose());
    }

    private interface Step {
        void by(int direction);
    }

    private void toggle(String key, ForgeConfigSpec.BooleanValue value) {
        add(key, () -> value.get() ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF,
                direction -> value.set(!value.get()));
    }

    private void side(String key, ForgeConfigSpec.EnumValue<StoryNpcsClientConfig.Side> value) {
        add(key, () -> Component.translatable(value.get() == StoryNpcsClientConfig.Side.LEFT
                        ? "options.mainHand.left" : "options.mainHand.right"),
                direction -> value.set(value.get() == StoryNpcsClientConfig.Side.LEFT
                        ? StoryNpcsClientConfig.Side.RIGHT : StoryNpcsClientConfig.Side.LEFT));
    }

    private void percent(String key, ForgeConfigSpec.DoubleValue value, int min, int max, int by) {
        add(key, () -> Component.literal(Math.round(value.get() * 100) + "%"),
                direction -> value.set(step((int) Math.round(value.get() * 100), direction, min, max, by) / 100.0));
    }

    /** The next value in steps of {@code by}, wrapping around at the ends. */
    private static int step(int now, int direction, int min, int max, int by) {
        int next = now + direction * by;
        return next > max ? min : next < min ? max : next;
    }

    /** Two columns, so every setting fits a small window. */
    private void add(String key, java.util.function.Supplier<Component> value, Step step) {
        int width = (contentWidth() - UiTheme.PAD_M) / 2;
        int x = contentLeft() + (row % 2) * (width + UiTheme.PAD_M);
        int y = contentTop() + (row / 2) * ROW_STEP;
        row++;
        Component name = Component.translatable("storynpcs.configuration." + key);
        FlatButton[] button = new FlatButton[1];
        button[0] = FlatButton.of(CommonComponents.optionNameValue(name, value.get()), x, y, width,
                () -> change(button[0], name, value, step, 1));
        button[0].onRightClick(() -> change(button[0], name, value, step, -1));
        addRenderableWidget(button[0]);
    }

    private static void change(FlatButton button, Component name,
                               java.util.function.Supplier<Component> value, Step step, int direction) {
        step.by(direction);
        StoryNpcsClientConfig.SPEC.save();
        button.setMessage(CommonComponents.optionNameValue(name, value.get()));
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
