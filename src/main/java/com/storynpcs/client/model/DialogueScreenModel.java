package com.storynpcs.client.model;

import com.storynpcs.client.check.CheckText;
import com.storynpcs.service.CheckTag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

public class DialogueScreenModel {

    private final String dialogueId;
    private final String nodeId;
    private final String text;
    private final String sound;
    private final List<String> options;
    private final boolean terminal;
    private final Consumer<Integer> optionChooser;
    private final String npcName;
    private final List<String> optionHints;
    /** Opaque server-issued choice tokens (P5-2), parallel to options. */
    private final List<String> optionTokens;

    /** What to show of the skill check of each option, parallel to options. */
    private List<Optional<CheckTag>> checks = List.of();
    private LongSupplier clock = System::currentTimeMillis;
    private long checksSince;

    private int hoveredOptionIndex = -1;
    private boolean closed = false;
    /** Once a choice is sent the server consumes the token — further attempts would be rejected and close the session, so they're swallowed client-side. */
    private boolean choiceSent = false;

    public DialogueScreenModel(
            String dialogueId,
            String nodeId,
            String text,
            String sound,
            List<String> options,
            boolean terminal,
            Consumer<Integer> optionChooser
    ) {
        this(dialogueId, nodeId, text, sound, options, terminal, optionChooser, "", null, null);
    }

    public DialogueScreenModel(
            String dialogueId,
            String nodeId,
            String text,
            String sound,
            List<String> options,
            boolean terminal,
            Consumer<Integer> optionChooser,
            String npcName,
            List<String> optionHints
    ) {
        this(dialogueId, nodeId, text, sound, options, terminal, optionChooser, npcName,
                optionHints, null);
    }

    public DialogueScreenModel(
            String dialogueId,
            String nodeId,
            String text,
            String sound,
            List<String> options,
            boolean terminal,
            Consumer<Integer> optionChooser,
            String npcName,
            List<String> optionHints,
            List<String> optionTokens
    ) {
        this.dialogueId = dialogueId != null ? dialogueId : "";
        this.nodeId = nodeId != null ? nodeId : "";
        this.text = text != null ? text : "";
        this.sound = sound != null ? sound : "";
        this.options = options != null ? new ArrayList<>(options) : Collections.emptyList();
        this.terminal = terminal;
        this.optionChooser = optionChooser;
        this.npcName = npcName != null ? npcName : "";
        this.optionHints = optionHints != null ? new ArrayList<>(optionHints) : Collections.emptyList();
        this.optionTokens = optionTokens != null ? new ArrayList<>(optionTokens) : Collections.emptyList();
    }

    /** @param clock milliseconds, for how long an answer stays locked */
    public DialogueScreenModel withChecks(List<Optional<CheckTag>> checks, LongSupplier clock) {
        this.checks = checks != null ? List.copyOf(checks) : List.of();
        this.clock = clock;
        this.checksSince = clock.getAsLong();
        return this;
    }

    /** The skill check of an option, or null. */
    public CheckTag getCheck(int index) {
        return index < 0 || index >= checks.size() ? null : checks.get(index).orElse(null);
    }

    /** How long until the player can try this option again. */
    public int getWaitSeconds(int index) {
        CheckTag check = getCheck(index);
        return check == null ? 0 : (int) Math.max(0, check.waitSeconds() - (clock.getAsLong() - checksSince) / 1000);
    }

    /** Whether the player failed here and can't choose this option now. */
    public boolean isLocked(int index) {
        CheckTag check = getCheck(index);
        return check != null && CheckText.isLocked(check, getWaitSeconds(index));
    }

    public String getDialogueId() {
        return dialogueId;
    }

    public String getNodeId() {
        return nodeId;
    }

    public String getText() {
        return text;
    }

    public String getSound() {
        return sound;
    }

    public String getNpcName() {
        return npcName;
    }

    /** Consequence hint for option {@code index} ("" when none or out of range). */
    public String getOptionHint(int index) {
        if (index < 0 || index >= optionHints.size()) {
            return "";
        }
        return optionHints.get(index);
    }

    /** Server-issued choice token for option {@code index} ("" when none). */
    public String getOptionToken(int index) {
        if (index < 0 || index >= optionTokens.size()) {
            return "";
        }
        return optionTokens.get(index);
    }

    public List<String> getOptions() {
        return Collections.unmodifiableList(options);
    }

    public int getOptionCount() {
        return options.size();
    }

    public boolean isTerminal() {
        return terminal;
    }

    public int getHoveredOptionIndex() {
        return hoveredOptionIndex;
    }

    public void setHoveredOptionIndex(int hoveredOptionIndex) {
        if (hoveredOptionIndex >= -1 && hoveredOptionIndex < options.size()) {
            this.hoveredOptionIndex = hoveredOptionIndex;
        }
    }

    public boolean isClosed() {
        return closed;
    }

    public void close() {
        this.closed = true;
    }

    public boolean chooseOption(int index) {
        if (closed || choiceSent) return false;
        if (index < 0 || index >= options.size() || isLocked(index)) {
            return false;
        }
        if (optionChooser != null) {
            choiceSent = true;
            optionChooser.accept(index);
        }
        return true;
    }

    /**
     * Handles keyboard shortcuts:
     * Digits '1'..'9' (GLFW keycodes 49..57) choose options 0..8
     * Enter (257) or Space (32) chooses currently hovered option
     * Escape (256) closes dialogue
     */
    public boolean handleKeyPress(int keyCode) {
        if (closed) return false;

        // Escape
        if (keyCode == 256) {
            close();
            return true;
        }

        // Digits '1' to '9'
        if (keyCode >= 49 && keyCode <= 57) {
            int targetIndex = keyCode - 49;
            if (targetIndex < options.size()) {
                return chooseOption(targetIndex);
            }
        }

        // Enter or Space
        if (keyCode == 257 || keyCode == 32) {
            if (hoveredOptionIndex >= 0 && hoveredOptionIndex < options.size()) {
                return chooseOption(hoveredOptionIndex);
            }
        }

        return false;
    }
}