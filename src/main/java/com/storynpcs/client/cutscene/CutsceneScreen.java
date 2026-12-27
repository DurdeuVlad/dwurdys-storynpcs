package com.storynpcs.client.cutscene;

import net.minecraft.client.GameNarrator;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

/** Nothing to see: it keeps keys and the mouse away from the game while a cutscene plays. */
final class CutsceneScreen extends Screen {

    CutsceneScreen() { super(GameNarrator.NO_TITLE); }

    @Override
    protected void init() { cursor(GLFW.GLFW_CURSOR_HIDDEN); }

    @Override
    public void removed() { cursor(GLFW.GLFW_CURSOR_NORMAL); }

    private void cursor(int mode) {
        if (minecraft != null) GLFW.glfwSetInputMode(minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, mode);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public boolean shouldCloseOnEsc() { return false; }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && minecraft != null) {
            minecraft.setScreen(new PauseScreen(true));
            return true;
        }
        hint();
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        hint();
        return true;
    }

    private static void hint() {
        CutsceneView view = CutsceneView.playing();
        if (view != null) view.showHint();
    }
}
