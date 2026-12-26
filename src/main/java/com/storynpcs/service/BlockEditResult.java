package com.storynpcs.service;

/**
 * What came of an author's change to a placed block.
 *
 * @param text   which of the texts of the block editor says so
 * @param detail a name or reason that the text mentions
 */
public record BlockEditResult(boolean success, String text, String detail) {

    /** There is a building of that name already; the author has to say that it may be replaced. */
    public static final String EXISTS = "copy_exists";

    public static BlockEditResult done(String text, String detail) { return new BlockEditResult(true, text, detail); }
    public static BlockEditResult failed(String text) { return failed(text, ""); }
    public static BlockEditResult failed(String text, String detail) {
        return new BlockEditResult(false, text, detail);
    }
}
