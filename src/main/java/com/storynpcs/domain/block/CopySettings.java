package com.storynpcs.domain.block;

import com.fasterxml.jackson.annotation.JsonProperty;

/** A part of the world to be saved as a building. */
public class CopySettings extends BlockSettings {

    public static final int MAX_SIZE = 128;
    public static final int MAX_OFFSET = 128;

    /** The building is saved under this name. */
    @JsonProperty
    private String name = "";
    /** Along x. */
    @JsonProperty
    private int width = 10;
    @JsonProperty
    private int height = 10;
    /** Along z. */
    @JsonProperty
    private int length = 10;
    /** From the block to the corner with the lowest coordinates. */
    @JsonProperty
    private int offsetX = 1;
    @JsonProperty
    private int offsetY = 0;
    @JsonProperty
    private int offsetZ = 1;

    public String getName() { return name; }
    public void setName(String name) { this.name = checkedName(name); }

    public int getWidth() { return width; }
    public void setWidth(int width) { this.width = within("the size", width, 1, MAX_SIZE); }

    public int getHeight() { return height; }
    public void setHeight(int height) { this.height = within("the size", height, 1, MAX_SIZE); }

    public int getLength() { return length; }
    public void setLength(int length) { this.length = within("the size", length, 1, MAX_SIZE); }

    public int getOffsetX() { return offsetX; }
    public void setOffsetX(int offsetX) { this.offsetX = within("the offset", offsetX, -MAX_OFFSET, MAX_OFFSET); }

    public int getOffsetY() { return offsetY; }
    public void setOffsetY(int offsetY) { this.offsetY = within("the offset", offsetY, -MAX_OFFSET, MAX_OFFSET); }

    public int getOffsetZ() { return offsetZ; }
    public void setOffsetZ(int offsetZ) { this.offsetZ = within("the offset", offsetZ, -MAX_OFFSET, MAX_OFFSET); }

    /** File names that work on every system and that a schematic can be found by. */
    private static String checkedName(String name) {
        String text = text("the name", name, MAX_NAME);
        if (!text.matches("[a-z0-9_-]*")) {
            throw new IllegalArgumentException("the name can only have small letters, digits, _ and -");
        }
        return text;
    }
}
