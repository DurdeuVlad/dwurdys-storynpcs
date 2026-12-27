package com.storynpcs.domain.block;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Locale;
import java.util.function.Supplier;

/** The blocks that have settings, and how these are written as text. */
public enum BlockKind {
    REDSTONE_BLOCK(RedstoneSettings.class, RedstoneSettings::new),
    BORDER(BorderSettings.class, BorderSettings::new),
    QUEST_LOCATION(LocationSettings.class, LocationSettings::new),
    CARPENTRY_BENCH(BenchSettings.class, BenchSettings::new),
    COPY_BLOCK(CopySettings.class, CopySettings::new),
    BUILDER_BLOCK(BuilderSettings.class, BuilderSettings::new),
    SCRIPTED_BLOCK(ScriptedSettings.class, ScriptedSettings::new),
    SCRIPTED_DOOR(DoorSettings.class, DoorSettings::new),
    RANKING_BOARD(RankingSettings.class, RankingSettings::new),
    QUEST_BOARD(BoardSettings.class, BoardSettings::new);

    // Settings of a newer version may hold more than this one knows.
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final Class<? extends BlockSettings> type;
    private final Supplier<? extends BlockSettings> fresh;

    <S extends BlockSettings> BlockKind(Class<S> type, Supplier<S> fresh) {
        this.type = type;
        this.fresh = fresh;
    }

    /** The name of the block without its namespace. */
    public String path() { return name().toLowerCase(Locale.ROOT); }

    public BlockSettings fresh() { return fresh.get(); }

    /** @throws IllegalArgumentException with the reason when the text is not usable */
    public BlockSettings read(String json) {
        try {
            BlockSettings settings = JSON.readValue(json, type);
            if (settings == null) throw new IllegalArgumentException("the settings are empty");
            return settings;
        } catch (JsonProcessingException e) {
            Throwable cause = e.getCause();
            throw new IllegalArgumentException(
                    cause instanceof IllegalArgumentException ? cause.getMessage() : e.getOriginalMessage(), e);
        }
    }

    public static String write(BlockSettings settings) {
        try {
            return JSON.writeValueAsString(settings);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("block settings cannot be written", e);
        }
    }
}
