package com.storynpcs.editor.world;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.domain.worldevent.EventMoment;
import com.storynpcs.domain.worldevent.EventStage;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.domain.worldevent.EventPoint;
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
import java.util.function.Supplier;

/** A form about something with many parts: each part is one line, and a click opens it. */
abstract class LinesForm<T> extends DefinitionForm<T> {

    /** Texts that began with the events and fit every other file with enemies and moments. */
    private static final String EVENT = "world.event.";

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

    /** Where the author stands, as this file counts places. */
    protected EventPoint pointHere() { throw new UnsupportedOperationException("this form has no places"); }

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

        // ---- enemies, moments and places ----

        protected void squads(String id, List<EventSquad> squads, Consumer<List<EventSquad>> set, boolean onTheWay) {
            for (int i = 0; i < squads.size(); i++) {
                int at = i;
                EventSquad squad = squads.get(i);
                entry(id + "." + i, squad, squadLine(squad), () -> {
                    set.accept(without(squads, at));
                    forget(id + ".");
                });
                if (isOpen(squad)) squad(id + "." + i, squad, onTheWay);
            }
            if (squads.size() < EventStage.MAX_SQUADS) {
                named(add(id + ".add", Kind.ACTION), EVENT + "squad.add").run(() -> {
                    EventSquad added = new EventSquad(NamespacedId.of("minecraft:zombie"), 4);
                    set.accept(with(squads, added));
                    openOnly(added);
                });
            }
        }

        protected FormText squadLine(EventSquad squad) {
            Object who = squad.getId() == null ? "?" : FormText.literal(catalog()
                    .labelOf(Source.SPAWNABLE, squad.getId().toString()).orElse(readable(squad.getId().toString())));
            return squad.getAtPoint() > 0 ? FormText.of(EVENT + "squad.line.point", squad.getCount(), who, squad.getAtPoint())
                    : squad.getAfterSeconds() > 0
                    ? FormText.of(EVENT + "squad.line.later", squad.getCount(), who, squad.getAfterSeconds())
                    : FormText.of(EVENT + "squad.line", squad.getCount(), who);
        }

        protected void squad(String id, EventSquad squad, boolean onTheWay) {
            named(pick(id + ".who", Source.HELPER, () -> text(squad.getId()), value -> squad.setId(id(value))).required(),
                    EVENT + "squad.who");
            titled(whole(id + ".count", 1, EventSquad.MAX_COUNT, squad::getCount, squad::setCount), EVENT + "squad.count");
            named(toggle(id + ".grows", () -> !squad.isFixed(), grows -> squad.setFixed(!grows)), EVENT + "squad.grows");
            named(whole(id + ".after", 0, EventStage.MAX_SECONDS, squad::getAfterSeconds, squad::setAfterSeconds),
                    EVENT + "squad.after").unit("seconds");
            if (onTheWay) {
                named(whole(id + ".point", 0, EventStage.MAX_ROUTE, squad::getAtPoint, squad::setAtPoint), EVENT + "squad.point");
            }
            named(point(id + ".at", squad::getAt, squad::setAt), EVENT + "squad.at").whenEmpty(FormText.of(EVENT + "squad.at.empty"));
        }

        /** What an author rarely needs at the beginning, at the end, or when a place is free again. */
        protected void moment(String id, EventMoment moment, boolean withText, boolean withNext) {
            header(id + ".header");
            if (withText) {
                named(text(id + ".text", WorldEvent.MAX_TEXT, moment::getText, moment::setText), EVENT + "says")
                        .whenEmpty(FormText.of(EVENT + "usual"));
            }
            titled(pick(id + ".sound", Source.SOUND, moment::getSound, moment::setSound), EVENT + "moment.sound");
            named(pick(id + ".scene", Source.SCENE, () -> text(moment.getScene()), value -> moment.setScene(id(value))),
                    EVENT + "moment.scene");
            if (withNext) {
                named(pick(id + ".next", Source.EVENT, () -> text(moment.getNext()), value -> moment.setNext(id(value))),
                        EVENT + "moment.next");
            }
            List<String> commands = moment.getCommands();
            for (int i = 0; i <= commands.size() && i < EventMoment.MAX_COMMANDS; i++) {
                int at = i;
                boolean isNew = i == commands.size();
                FormField row = named(text(id + ".command." + i, EventMoment.MAX_COMMAND, () -> isNew ? "" : commands.get(at),
                        value -> {
                            List<String> changed = new ArrayList<>(commands);
                            if (!isNew) changed.remove(at);
                            if (!value.isBlank()) changed.add(at, value.trim());
                            moment.setCommands(changed);
                        }), EVENT + "moment.command");
                if (!isNew) {
                    row.remove(() -> {
                        moment.setCommands(without(commands, at));
                        forget(id + ".command.");
                    });
                }
            }
        }

        /** A place in the dimension of the event, or nothing. */
        protected FormField point(String id, Supplier<EventPoint> read, Consumer<EventPoint> write) {
            return text(id, 64, () -> read.get() == null ? "" : written(read.get()), value -> {
                if (value.isBlank()) {
                    write.accept(null);
                    return;
                }
                Spot spot = parsePlace(value, null);
                write.accept(new EventPoint(spot.x(), spot.y(), spot.z()));
            }).side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> {
                write.accept(pointHere());
                forget(id);
            });
        }

        protected static String written(EventPoint point) {
            return plain(point.x()) + " " + plain(point.y()) + " " + plain(point.z());
        }
    }
}
