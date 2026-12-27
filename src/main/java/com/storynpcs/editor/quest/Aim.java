package com.storynpcs.editor.quest;

/** What the author of a quest is near: the place they stand at and the block they look at. */
public interface Aim {

    /** For authors who are in no world, as in tests. */
    Aim NOWHERE = new Aim() {
        @Override public String place() { return ""; }
        @Override public String block() { return ""; }
    };

    /** As {@code dimension@x,y,z}; empty when there is none. */
    String place();

    /** As {@code dimension@x,y,z}; empty when they look at no block. */
    String block();
}
