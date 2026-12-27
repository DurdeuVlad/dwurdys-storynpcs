package com.storynpcs.editor.world;

import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.quest.RewardRows;
import com.storynpcs.integration.OutsideMod;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** A form about something with many parts: each part is one line, and a click opens it. */
abstract class LinesForm<T> extends DefinitionForm<T> {

    private final Set<Object> open = Collections.newSetFromMap(new IdentityHashMap<>());
    /** What was chosen for the other kinds of a reward, so that switching to and fro loses nothing. */
    private final Map<QuestReward, Map<String, String>> rewardTargets = new IdentityHashMap<>();

    protected LinesForm(Class<T> type, String json, T fresh, EditorCatalog catalog) { super(type, json, fresh, catalog); }

    protected final boolean isOpen(Object part) { return open.contains(part); }

    private void openOrClose(Object part) {
        if (!open.remove(part)) openOnly(part);
    }

    /** One part of each kind at a time: otherwise the page gets endless. */
    protected final void openOnly(Object part) {
        open.removeIf(other -> other.getClass() == part.getClass());
        open.add(part);
    }

    /** Whether a closed line still lacks what it gives; the rows of an open one say so themselves. */
    protected final boolean isUnfinished(List<QuestReward> rewards) {
        return rewards.stream().anyMatch(reward -> !isOpen(reward) && reward.getType() != QuestReward.Type.EXPERIENCE
                && (reward.getTarget() == null || reward.getTarget().isBlank()));
    }

    protected static <E> List<E> without(List<E> list, int at) {
        List<E> fewer = new ArrayList<>(list);
        fewer.remove(at);
        return fewer;
    }

    protected static <E> List<E> with(List<E> list, E added) {
        List<E> more = new ArrayList<>(list);
        more.add(added);
        return more;
    }

    protected static String readable(String id) { return id.substring(id.indexOf(':') + 1).replace('_', ' '); }

    protected abstract class LineRows extends Rows {

        protected LineRows() { super(LinesForm.this); }

        protected void entry(String id, Object part, FormText line, Runnable remove) {
            add(id, Kind.ENTRY).label(line).bind(() -> String.valueOf(isOpen(part)), value -> { })
                    .run(() -> openOrClose(part)).remove(remove);
        }

        /** For rows that come several times: their id says which one, and the text is the same. */
        protected static FormField titled(FormField row, String text) { return row.label(FormText.of(text)); }

        protected static FormField named(FormField row, String text) {
            return titled(row, text).hint(FormText.of(text + ".hint"));
        }

        protected void rewards(String id, List<QuestReward> rewards, int most, Consumer<List<QuestReward>> set) {
            rewards(id, id, rewards, most, set);
        }

        /** @param text the text of the row that adds one, without its ".add" */
        protected void rewards(String id, String text, List<QuestReward> rewards, int most, Consumer<List<QuestReward>> set) {
            for (int i = 0; i < rewards.size(); i++) {
                int at = i;
                QuestReward reward = rewards.get(i);
                entry(id + "." + i, reward, rewardLine(reward), () -> {
                    set.accept(without(rewards, at));
                    forget(id + ".");
                });
                if (isOpen(reward)) {
                    include(new RewardRows(LinesForm.this, id + "." + i, reward,
                            rewardTargets.computeIfAbsent(reward, one -> new HashMap<>())).build());
                }
            }
            if (rewards.size() < most) {
                named(add(id + ".add", Kind.ACTION), text + ".add").run(() -> {
                    QuestReward added = new QuestReward(QuestReward.Type.ITEM, "minecraft:emerald", 5);
                    set.accept(with(rewards, added));
                    openOnly(added);
                });
            }
        }

        private FormText rewardLine(QuestReward reward) {
            String target = reward.getTarget() == null ? "" : reward.getTarget();
            if (reward.getType() == QuestReward.Type.CUSTOM) {
                return FormText.of("world.reward.line.other", OutsideMod.kind(reward.getCustomType())
                        .<Object>map(kind -> FormText.of(kind.formText())).orElse(reward.getCustomType()), readable(target));
            }
            return switch (reward.getType()) {
                case EXPERIENCE -> FormText.of("world.reward.line.experience", reward.getAmount());
                case ITEM -> FormText.of("world.reward.line.item", reward.getAmount(), readable(target));
                case FACTION_POINTS -> FormText.of("world.reward.line.faction_points", reward.getAmount(),
                        FormText.literal(known(Source.FACTION, target)));
                case TITLE -> FormText.of("world.reward.line.other", FormText.of("option.reward.title"),
                        FormText.literal(known(Source.TITLE, target)));
                default -> FormText.of("world.reward.line.other",
                        FormText.of("option.reward." + lower(reward.getType())), readable(target));
            };
        }

        /** What the world calls it, or the readable end of its id. */
        protected String known(Source source, String id) { return catalog().labelOf(source, id).orElse(readable(id)); }
    }
}
