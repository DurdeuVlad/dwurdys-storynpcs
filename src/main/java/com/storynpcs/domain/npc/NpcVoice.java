package com.storynpcs.domain.npc;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntUnaryOperator;

/**
 * What an NPC says out loud and how it sounds: short lines that appear in a
 * bubble over its head, and the sound events that replace the silent default.
 * A conversation with choices is a dialogue graph; this is the small talk.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class NpcVoice {

    public static final int MAX_LINES_PER_MOMENT = 16;
    public static final int MAX_LINE_LENGTH = 256;
    public static final int MIN_IDLE_SECONDS = 5;
    public static final int MAX_IDLE_SECONDS = 3600;
    public static final int MAX_RANGE = 64;

    /** When a line is said. */
    public enum Moment {
        /** A player clicks the NPC and no conversation opens. */
        INTERACT,
        /** Now and then, while a player is near and nothing is going on. */
        IDLE,
        /** The NPC starts to fight someone. */
        ATTACK,
        /** The NPC defeats someone. */
        KILL,
        /** The NPC is defeated. */
        DEATH;

        @JsonValue
        public String wire() { return name().toLowerCase(Locale.ROOT); }

        @JsonCreator
        public static Moment fromWire(String value) {
            return parse(Moment.class, value, "voice line moment");
        }
    }

    /** When a sound plays. */
    public enum Cue {
        IDLE, ATTACK, HURT, DEATH, STEP;

        @JsonValue
        public String wire() { return name().toLowerCase(Locale.ROOT); }

        @JsonCreator
        public static Cue fromWire(String value) {
            return parse(Cue.class, value, "voice sound");
        }
    }

    @JsonProperty
    private Map<Moment, List<String>> lines = new EnumMap<>(Moment.class);

    @JsonProperty
    private Map<Cue, String> sounds = new EnumMap<>(Cue.class);

    /** Average pause between two idle lines. */
    @JsonProperty
    private int idleSeconds = 30;

    /** Players this close (blocks) see the bubble. */
    @JsonProperty
    private int range = 16;

    /** Also write each line in the chat of the players who see the bubble. */
    @JsonProperty
    private boolean showInChat = false;

    @JsonProperty
    private float pitch = 1.0f;

    public Map<Moment, List<String>> getLines() { return lines; }

    public void setLines(Map<Moment, List<String>> lines) {
        Map<Moment, List<String>> checked = new EnumMap<>(Moment.class);
        if (lines != null) {
            lines.forEach((moment, said) -> {
                List<String> kept = checkLines(moment, said);
                if (!kept.isEmpty()) checked.put(moment, kept);
            });
        }
        this.lines = checked;
    }

    public List<String> linesFor(Moment moment) {
        return lines.getOrDefault(moment, List.of());
    }

    public void setLinesFor(Moment moment, List<String> said) {
        List<String> kept = checkLines(moment, said);
        if (kept.isEmpty()) lines.remove(moment);
        else lines.put(moment, kept);
    }

    private static List<String> checkLines(Moment moment, List<String> said) {
        List<String> kept = new ArrayList<>();
        if (said == null) return kept;
        for (String line : said) {
            String text = line == null ? "" : line.trim();
            if (text.isEmpty()) continue;
            if (text.length() > MAX_LINE_LENGTH) {
                throw new IllegalArgumentException("a line for '" + moment.wire() + "' is longer than "
                        + MAX_LINE_LENGTH + " characters");
            }
            kept.add(text);
        }
        if (kept.size() > MAX_LINES_PER_MOMENT) {
            throw new IllegalArgumentException("'" + moment.wire() + "' has more than "
                    + MAX_LINES_PER_MOMENT + " lines");
        }
        return kept;
    }

    public Map<Cue, String> getSounds() { return sounds; }

    public void setSounds(Map<Cue, String> sounds) {
        Map<Cue, String> before = this.sounds;
        this.sounds = new EnumMap<>(Cue.class);
        try {
            if (sounds != null) sounds.forEach(this::setSound);
        } catch (IllegalArgumentException invalid) {
            this.sounds = before;
            throw invalid;
        }
    }

    public Optional<String> soundFor(Cue cue) {
        return Optional.ofNullable(sounds.get(cue));
    }

    /** Sets one sound event id; blank goes back to the default. */
    public void setSound(Cue cue, String soundId) {
        String id = soundId == null ? "" : soundId.trim();
        if (id.isEmpty()) {
            sounds.remove(cue);
            return;
        }
        if (id.length() > 256 || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
            throw new IllegalArgumentException("sound '" + id
                    + "' must look like minecraft:entity.villager.ambient");
        }
        sounds.put(cue, id);
    }

    public int getIdleSeconds() { return idleSeconds; }
    public void setIdleSeconds(int idleSeconds) {
        this.idleSeconds = bounded(idleSeconds, MIN_IDLE_SECONDS, MAX_IDLE_SECONDS, "idleSeconds");
    }

    public int getRange() { return range; }
    public void setRange(int range) { this.range = bounded(range, 1, MAX_RANGE, "range"); }

    public boolean isShowInChat() { return showInChat; }
    public void setShowInChat(boolean showInChat) { this.showInChat = showInChat; }

    public float getPitch() { return pitch; }
    public void setPitch(float pitch) {
        if (!(pitch >= 0.5f && pitch <= 2.0f)) {
            throw new IllegalArgumentException("pitch must be between 0.5 and 2");
        }
        this.pitch = pitch;
    }

    /** True when nothing is authored, so the definition file does not need this block. */
    @JsonIgnore
    public boolean isSilent() { return lines.isEmpty() && sounds.isEmpty(); }

    /**
     * Picks a line for the moment and fills in the names. {@code roll} maps a
     * bound to a number below it, such as {@code RandomSource::nextInt}.
     */
    public Optional<String> pick(Moment moment, IntUnaryOperator roll, String npcName, String playerName) {
        List<String> said = linesFor(moment);
        if (said.isEmpty()) return Optional.empty();
        return Optional.of(said.get(roll.applyAsInt(said.size()))
                .replace("@player", playerName == null || playerName.isBlank() ? "traveller" : playerName)
                .replace("@npc", npcName == null ? "" : npcName));
    }

    private static int bounded(int value, int min, int max, String field) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(field + " must be between " + min + " and " + max);
        }
        return value;
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value, String what) {
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException unknown) {
            throw new IllegalArgumentException("unknown " + what + " '" + value + "', use one of "
                    + java.util.Arrays.toString(type.getEnumConstants()).toLowerCase(Locale.ROOT));
        }
    }
}
