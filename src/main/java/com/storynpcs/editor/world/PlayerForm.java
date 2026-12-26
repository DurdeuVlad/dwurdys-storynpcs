package com.storynpcs.editor.world;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.progression.PlayerDataRecord;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** What one player has done so far, for an operator to look at and correct. Saves only what was changed. */
public final class PlayerForm extends WorldForm {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_POINTS = 100_000;
    private static final int MAX_LISTED = 512;

    private final PlayerDataRecord player;
    /** Quests keep their row when they are set back to "not started", so the choice can be undone. */
    private final Set<NamespacedId> questRows = new LinkedHashSet<>();

    public PlayerForm(String json, EditorCatalog catalog) {
        super(catalog);
        this.player = read(json).orElseThrow(() -> new IllegalArgumentException("no player data"));
        questRows.addAll(player.quests().keySet());
    }

    public static String write(PlayerDataRecord record) {
        try {
            return JSON.writeValueAsString(record);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("player data cannot be written", e);
        }
    }

    public static Optional<PlayerDataRecord> read(String json) {
        try {
            return Optional.of(JSON.readValue(json, PlayerDataRecord.class));
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }

    /** The changes that {@link #submission} wrote; empty when the text is something else. */
    public static Optional<List<PlayerDataRecord.Change>> readChanges(String json) {
        try {
            return Optional.of(JSON.readValue(json, new TypeReference<List<PlayerDataRecord.Change>>() {}));
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }

    public PlayerDataRecord player() { return player; }

    @Override
    public String title() { return ""; }

    @Override
    public String toJson() { return write(player); }

    @Override
    public String submission(String saved) {
        try {
            return JSON.writeValueAsString(read(saved).orElseThrow().changesTo(player));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("player data cannot be written", e);
        }
    }

    @Override
    protected List<FormField> rows() { return new PlayerRows().build(); }

    private final class PlayerRows extends Rows {
        PlayerRows() { super(PlayerForm.this); }

        List<FormField> build() {
            quests();
            factions();
            header("world.player.header.places");
            idList("world.player.places", Source.TRANSPORT, MAX_LISTED, player.places(), changed -> {
                player.places().clear();
                player.places().addAll(changed);
            });
            advanced = true;
            idList("world.player.dialogues", Source.DIALOGUE, MAX_LISTED, player.dialogues(), changed -> {
                player.dialogues().clear();
                player.dialogues().addAll(changed);
            });
            note("world.player.mail", player.mail());
            return rows();
        }

        private void quests() {
            hinted(header("world.player.header.quests"));
            for (NamespacedId quest : questRows) {
                List<QuestProgressState.Status> states = new ArrayList<>(List.of(
                        QuestProgressState.Status.NOT_STARTED, QuestProgressState.Status.IN_PROGRESS,
                        QuestProgressState.Status.COMPLETED));
                // No quest fails any more, but an old world may have one that did.
                if (player.quests().get(quest) == QuestProgressState.Status.FAILED) {
                    states.add(QuestProgressState.Status.FAILED);
                }
                choice("world.player.quest." + quest, "player_quest",
                        states.toArray(QuestProgressState.Status[]::new),
                        () -> player.quests().getOrDefault(quest, QuestProgressState.Status.NOT_STARTED),
                        status -> setQuest(quest, status)).label(named(Source.QUEST, quest));
            }
            pick("world.player.give_quest", Source.QUEST, () -> "", value -> {
                NamespacedId quest = id(value);
                if (quest == null) return;
                questRows.add(quest);
                setQuest(quest, QuestProgressState.Status.IN_PROGRESS);
            });
        }

        private void setQuest(NamespacedId quest, QuestProgressState.Status status) {
            if (status == QuestProgressState.Status.NOT_STARTED) player.quests().remove(quest);
            else player.quests().put(quest, status);
        }

        /** Every faction of the world; an empty number means the points that everybody starts with. */
        private void factions() {
            Set<NamespacedId> all = new LinkedHashSet<>();
            for (EditorCatalog.Entry faction : catalog().of(Source.FACTION)) all.add(NamespacedId.of(faction.id()));
            all.addAll(player.factions().keySet());
            if (all.isEmpty()) return;
            hinted(header("world.player.header.factions"));
            for (NamespacedId faction : all) {
                add("world.player.faction." + faction, Kind.NUMBER).label(named(Source.FACTION, faction))
                        .hint(FormText.of("world.player.faction.hint"))
                        .whenEmpty(FormText.of("world.player.faction.empty"))
                        .bind(() -> player.factions().containsKey(faction)
                                ? String.valueOf(player.factions().get(faction)) : "", value -> {
                            if (value.isBlank()) player.factions().remove(faction);
                            else player.factions().put(faction,
                                    number(value, -MAX_POINTS, MAX_POINTS, true).intValue());
                        });
            }
        }

        private FormText named(Source source, NamespacedId id) {
            return FormText.literal(nameOf(PlayerForm.this, source, id));
        }
    }
}
