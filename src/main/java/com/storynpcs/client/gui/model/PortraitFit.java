package com.storynpcs.client.gui.model;

/**
 * How large an NPC is drawn beside the text of a conversation. NPC heights run
 * from a few centimetres to dozens of blocks, so bigger NPCs look bigger only
 * within limits: a giant still shows its head and feet, and a tiny NPC can
 * still be recognised.
 */
public final class PortraitFit {

    /** Blocks that fill the frame at the usual scale; a player-sized NPC takes a bit under half. */
    private static final float USUAL_BLOCKS = 4;
    /** Share of the frame height that a tiny NPC takes at least. */
    private static final float SMALLEST = 0.3f;
    /** Share of the frame height that a giant takes at most. */
    private static final float TALLEST = 0.88f;
    /** How far a body reaches out of its hitbox: a player model is 1 block wide, its hitbox 0.6. */
    private static final float HUMANOID_REACH = 1.85f;
    private static final float OTHER_REACH = 1.6f;

    private PortraitFit() {}

    /** Width of the drawn body in blocks, also while it turns towards the mouse. */
    public static float drawnWidth(float hitboxWidth, boolean humanoid) {
        return hitboxWidth * (humanoid ? HUMANOID_REACH : OTHER_REACH);
    }

    /**
     * Pixels per block for an NPC of the given drawn size in blocks, at least 1.
     * The width limit goes last, so a wide NPC may end up below the smallest height.
     */
    public static int pixelsPerBlock(int frameWidth, int frameHeight, float npcWidth, float npcHeight) {
        float width = Math.max(npcWidth, 0.001f);
        float height = Math.max(npcHeight, 0.001f);
        float scale = Math.max(frameHeight / USUAL_BLOCKS, frameHeight * SMALLEST / height);
        scale = Math.min(scale, frameHeight * TALLEST / height);
        scale = Math.min(scale, frameWidth / width);
        return Math.max(1, (int) scale);
    }
}
