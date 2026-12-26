package com.storynpcs.editor.skin;

/** The body parts of a skin. Left and right are the NPC's own. */
public enum SkinPart {
    HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG;

    /** The part on the other side; head and body are their own mirror image. */
    public SkinPart mirrored() {
        return switch (this) {
            case RIGHT_ARM -> LEFT_ARM;
            case LEFT_ARM -> RIGHT_ARM;
            case RIGHT_LEG -> LEFT_LEG;
            case LEFT_LEG -> RIGHT_LEG;
            default -> this;
        };
    }
}
