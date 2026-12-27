package com.storynpcs.client.cutscene;

import net.minecraft.client.GameNarrator;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.lwjgl.glfw.GLFW;

/** Nothing to see: it keeps keys and the mouse away from the game while a cutscene plays. */
final class CutsceneScreen extends Screen {

    CutsceneScreen() { super(GameNarrator.NO_TITLE); }

    @Override
    protected void init() { cursor(GLFW.GLFW_CURSOR_HIDDEN); }

    @Override
    public void removed() { cursor(GLFW.GLFW_CURSOR_NORMAL); }

    private void cursor(int mode) {
        if (minecraft != null) GLFW.glfwSetInputMode(minecraft.getWindow().handle(), GLFW.GLFW_CURSOR, mode);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {}

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public boolean shouldCloseOnEsc() { return false; }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ESCAPE && minecraft != null) {
            minecraft.setScreen(new PauseScreen(true));
            return true;
        }
        hint();
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        hint();
        return true;
    }

    private static void hint() {
        CutsceneView view = CutsceneView.playing();
        if (view != null) view.showHint();
    }
}
