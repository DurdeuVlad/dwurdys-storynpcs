package com.storynpcs.editor.world;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.worldevent.CalendarDays;
import com.storynpcs.domain.worldevent.EventMoment;
import com.storynpcs.domain.worldevent.EventOccupation;
import com.storynpcs.domain.worldevent.EventPlace;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.domain.worldevent.EventStage;
import com.storynpcs.domain.worldevent.EventStage.Goal;
import com.storynpcs.domain.worldevent.EventStart;
import com.storynpcs.domain.worldevent.EventStart.When;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.RowBuilder;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * An event, told from the beginning to the end: where, when, what happens, and what comes of it. A stage,
 * a group of enemies, a start or a reward is one line; a click opens it.
 */
public final class EventForm extends DefinitionForm<WorldEvent> {

    private enum Where { SPOT, REGION, PLAYER }

    private static final String ID = "world.event.";
    private static final int MAX_REWARD = 1_000_000;

    private final Whereabouts here;
    /** Not to be read from the event while its region is still to be chosen. */
    private Where where;
    private final Set<Object> open = Collections.newSetFromMap(new IdentityHashMap<>());

    public EventForm(String json, EditorCatalog catalog, Whereabouts here) {
        super(WorldEvent.class, json, new WorldEvent(), catalog);
        this.here = here;
        if (json.isEmpty()) {
            definition.startAsRaid(NamespacedId.of(here.now().dimension()), pointHere());
        }
        EventPlace place = definition.getPlace();
        where = place.isNearPlayer() ? Where.PLAYER : place.getRegion() != null ? Where.REGION : Where.SPOT;
    }

    private EventPoint pointHere() {
        Spot spot = here.now();
        return new EventPoint(spot.x(), spot.y(), spot.z());
    }

    @Override
    public String title() { return definition.getName(); }

    // ---- what is still missing ----

    @Override
    protected FormText missing() {
        List<EventStage> stages = definition.getStages();
        if (stages.isEmpty()) return FormText.of(ID + "error.no_stage");
        for (int i = 0; i < stages.size(); i++) {
            EventStage stage = stages.get(i);
            if (!stage.hasGoal()) return FormText.of(ID + "error." + RowBuilder.lower(stage.getGoal()), i + 1);
            if (stage.problem() != null) return FormText.of(ID + "error.enemies", i + 1);
            if (stage.getGoal() == Goal.ESCORT && where == Where.PLAYER) return FormText.of(ID + "error.escort_anywhere", i + 1);
        }
        for (int i = 0; i < definition.getStarts().size(); i++) {
            if (definition.getStarts().get(i).problem(definition.getPlace()) != null) {
                return FormText.of(ID + "error.start", i + 1);
            }
        }
        EventOccupation occupation = definition.getOccupation();
        if (occupation != null && (occupation.getEnemies().isEmpty()
                || occupation.getEnemies().stream().anyMatch(squad -> squad.getId() == null))) {
            return FormText.of(ID + "error.occupation");
        }
        List<List<QuestReward>> rewards = new ArrayList<>(List.of(definition.getRewards(), definition.getBestRewards(),
                definition.getLostRewards()));
        if (occupation != null) rewards.add(occupation.getRewards());
        boolean unfinished = rewards.stream().flatMap(List::stream).anyMatch(reward -> !open.contains(reward)
                && reward.getType() != QuestReward.Type.EXPERIENCE
                && (reward.getTarget() == null || reward.getTarget().isBlank()));
        return unfinished ? FormText.of(ID + "error.reward") : null;
    }

    // ---- lines that open ----

    private void openOrClose(Object thing) {
        if (!open.remove(thing)) openOnly(thing);
    }

    /** One stage, one group, one start and one reward at a time: otherwise the page gets endless. */
    private void openOnly(Object thing) {
        open.removeIf(other -> other.getClass() == thing.getClass());
        open.add(thing);
    }

    private static <T> List<T> without(List<T> list, int at) {
        List<T> fewer = new ArrayList<>(list);
        fewer.remove(at);
        return fewer;
    }

    private static <T> List<T> with(List<T> list, T added) {
        List<T> more = new ArrayList<>(list);
        more.add(added);
        return more;
    }

    @Override
    protected List<FormField> rows() { return new EventRows().build(); }

    private final class EventRows extends Rows {
        EventRows() { super(EventForm.this); }

        List<FormField> build() {
            text(ID + "name", WorldEvent.MAX_NAME, definition::getName,
                    value -> definition.setName(value.trim())).required();
            hinted(text(ID + "about", WorldEvent.MAX_TEXT, definition::getAbout, definition::setAbout));
            place();
            starts();
            stages();
            header(ID + "header.won");
            text(ID + "won.text", WorldEvent.MAX_TEXT, definition.getWon()::getText, definition.getWon()::setText)
                    .label(FormText.of(ID + "says")).hint(FormText.of(ID + "says.hint")).whenEmpty(FormText.of(ID + "usual"));
            rewards(ID + "rewards", definition.getRewards(), definition::setRewards);
            advanced = true;
            rewards(ID + "best", definition.getBestRewards(), definition::setBestRewards);
            if (!definition.getBestRewards().isEmpty()) {
                hinted(whole(ID + "best_players", 1, 100, definition::getBestPlayers, definition::setBestPlayers));
            }
            moment(ID + "won", definition.getWon());
            advanced = false;
            header(ID + "header.lost");
            text(ID + "lost.text", WorldEvent.MAX_TEXT, definition.getLost()::getText, definition.getLost()::setText)
                    .label(FormText.of(ID + "says")).hint(FormText.of(ID + "says.hint")).whenEmpty(FormText.of(ID + "usual"));
            occupation();
            advanced = true;
            rewards(ID + "lost_rewards", definition.getLostRewards(), definition::setLostRewards);
            moment(ID + "lost", definition.getLost());
            more();
            return rows();
        }

        // ---- where ----

        private void place() {
            EventPlace place = definition.getPlace();
            header(ID + "header.where");
            hinted(choice(ID + "where", "event_where", Where.values(), () -> where, this::move)).listed();
            switch (where) {
                case SPOT -> {
                    pick("world.dimension", Source.DIMENSION, () -> text(place.getDimension()),
                            value -> place.setDimension(id(value))).required().advanced(true);
                    place(ID + "at", () -> place.getAt() == null ? null : new Spot(place.getDimension().toString(),
                            place.getAt().x(), place.getAt().y(), place.getAt().z(), 0), spot -> {
                        place.setAt(new EventPoint(spot.x(), spot.y(), spot.z()));
                        place.setDimension(NamespacedId.of(spot.dimension()));
                    }, here);
                }
                case REGION -> {
                    hinted(pick(ID + "region", Source.REGION, () -> text(place.getRegion()),
                            value -> place.setRegion(id(value)))).required();
                    named(point(ID + "middle", place::getAt, place::setAt), ID + "middle")
                            .whenEmpty(FormText.of(ID + "middle.empty"));
                }
                case PLAYER -> {
                    hinted(whole(ID + "distance", 0, EventPlace.MAX_DISTANCE, place::getDistance, place::setDistance))
                            .unit("blocks");
                    hinted(pick(ID + "only_region", Source.REGION, () -> text(place.getRegion()),
                            value -> place.setRegion(id(value)))).whenEmpty(FormText.of(ID + "only_region.empty")).advanced(true);
                }
            }
            hinted(whole(ID + "radius", EventPlace.MIN_RADIUS, EventPlace.MAX_RADIUS, place::getRadius, place::setRadius))
                    .unit("blocks");
            hinted(whole(ID + "enemy_distance", 0, EventPlace.MAX_DISTANCE, place::getEnemyDistance,
                    place::setEnemyDistance)).unit("blocks").advanced(true);
        }

        private void move(Where to) {
            if (to == where) return;
            where = to;
            EventPlace place = definition.getPlace();
            place.setNearPlayer(to == Where.PLAYER);
            place.setRegion(null);
            place.setAt(to == Where.SPOT ? pointHere() : null);
            if (to == Where.SPOT) place.setDimension(NamespacedId.of(here.now().dimension()));
        }

        // ---- when ----

        private void starts() {
            hinted(header(ID + "header.starts"));
            List<EventStart> starts = definition.getStarts();
            if (starts.isEmpty()) note(ID + "no_start");
            for (int i = 0; i < starts.size(); i++) {
                String id = ID + "start." + i;
                int at = i;
                EventStart start = starts.get(i);
                entry(id, start, startLine(start), () -> {
                    definition.setStarts(without(starts, at));
                    forget(ID + "start.");
                });
                if (open.contains(start)) start(id, start);
            }
            if (starts.size() < WorldEvent.MAX_STARTS) {
                hinted(add(ID + "start.add", Kind.ACTION)).run(() -> {
                    EventStart added = new EventStart();
                    definition.setStarts(with(starts, added));
                    openOnly(added);
                });
            }
            calendar();
            advanced = true;
            conditions(ID + "condition", definition.getConditions(), WorldEvent.MAX_CONDITIONS, definition::setConditions);
            hinted(whole(ID + "min_players", 1, 1000, definition::getMinPlayers, definition::setMinPlayers));
            hinted(whole(ID + "cooldown", 0, EventStart.MAX_MINUTES, definition::getCooldownMinutes,
                    definition::setCooldownMinutes)).unit("minutes");
            moment(ID + "started", definition.getStarted());
            advanced = false;
        }

        private void start(String id, EventStart start) {
            List<When> offered = Arrays.stream(When.values())
                    .filter(when -> when != When.NEAR || where != Where.PLAYER || start.getWhen() == when).toList();
            named(choice(id + ".when", "event_when", offered.toArray(When[]::new), start::getWhen, when -> {
                if (when == start.getWhen()) return;
                start.setWhen(when);
                boolean isTime = when == When.GAME_TIME || when == When.REAL_TIME;
                if (isTime && start.getTime().isEmpty()) start.setAt(when == When.GAME_TIME ? "18:00" : "20:00");
                forget(id + ".at");
            }).listed(), ID + "start.when");
            switch (start.getWhen()) {
                case GAME_TIME -> time(id, start);
                case REAL_TIME -> {
                    time(id, start);
                    for (DayOfWeek day : DayOfWeek.values()) {
                        titled(toggle(id + "." + lower(day),
                                () -> start.getDays().isEmpty() || start.getDays().contains(day), on -> only(start, day, on)),
                                "option.day." + lower(day));
                    }
                }
                case EVERY -> named(whole(id + ".minutes", 1, EventStart.MAX_MINUTES, start::getMinutes, start::setMinutes),
                        ID + "start.minutes").unit("minutes");
                case NEAR -> {
                    named(add(id + ".blocks", Kind.NUMBER).unit("blocks").whenEmpty(FormText.of(ID + "start.blocks.empty"))
                            .bind(() -> start.getBlocks() == 0 ? "" : String.valueOf(start.getBlocks()),
                                    value -> start.setBlocks(value.isBlank() ? 0
                                            : number(value, 0, EventPlace.MAX_RADIUS, true).intValue())), ID + "start.blocks");
                    titled(whole(id + ".players", 1, 100, start::getPlayers, start::setPlayers), ID + "start.players");
                }
            }
            named(whole(id + ".chance", 1, 100, start::getChancePercent, start::setChancePercent), ID + "start.chance")
                    .unit("percent");
        }

        private void time(String id, EventStart start) {
            named(text(id + ".at", 5, start::getAt, value -> {
                String before = start.getAt();
                start.setAt(value);
                if (start.getTime().isPresent()) return;
                start.setAt(before);
                throw new FormException(FormText.of(ID + "error.time"));
            }).required(), ID + "start.at." + lower(start.getWhen()));
        }

        /** All days are on when the file names none, and a week has at least one. */
        private void only(EventStart start, DayOfWeek day, boolean on) {
            List<DayOfWeek> days = new ArrayList<>(start.getDays().isEmpty() ? List.of(DayOfWeek.values()) : start.getDays());
            days.remove(day);
            if (on) days.add(day);
            if (days.isEmpty()) throw new FormException(FormText.of(ID + "error.no_day"));
            start.setDays(days.size() == DayOfWeek.values().length ? List.of() : days);
        }

        private FormText startLine(EventStart start) {
            String key = ID + "start.line." + lower(start.getWhen());
            FormText line = switch (start.getWhen()) {
                case GAME_TIME -> FormText.of(key, start.getAt());
                case REAL_TIME -> start.getDays().isEmpty() ? FormText.of(key, start.getAt())
                        : start.getDays().size() == 1 ? FormText.of(key + "_day", start.getAt(),
                                FormText.of("option.day." + lower(start.getDays().get(0))))
                        : FormText.of(key + "_days", start.getAt(), start.getDays().size());
                case EVERY -> FormText.of(key, start.getMinutes());
                case NEAR -> FormText.of(key);
            };
            return start.getChancePercent() == 100 ? line : FormText.of(ID + "start.line.chance", line, start.getChancePercent());
        }

        private void calendar() {
            List<CalendarDays> calendar = definition.getCalendar();
            for (int i = 0; i < calendar.size(); i++) {
                String id = ID + "calendar." + i;
                int at = i;
                named(text(id + ".days", 24, () -> definition.getCalendar().get(at).asText(), value -> {
                    CalendarDays days = CalendarDays.parse(value)
                            .orElseThrow(() -> new FormException(FormText.of(ID + "error.days")));
                    replace(at, new CalendarDays(days.from(), days.to(), definition.getCalendar().get(at).name()));
                }).required(), ID + "calendar.days").remove(() -> {
                    definition.setCalendar(without(calendar, at));
                    forget(ID + "calendar.");
                });
                named(text(id + ".name", WorldEvent.MAX_NAME, () -> definition.getCalendar().get(at).name(), value -> {
                    CalendarDays days = definition.getCalendar().get(at);
                    replace(at, new CalendarDays(days.from(), days.to(), value.trim()));
                }), ID + "calendar.name");
            }
            if (calendar.size() < WorldEvent.MAX_CALENDAR) {
                hinted(add(ID + "calendar.add", Kind.ACTION)).run(() ->
                        definition.setCalendar(with(calendar, new CalendarDays("12-20", "01-06", ""))));
            }
        }

        private void replace(int at, CalendarDays days) {
            List<CalendarDays> changed = new ArrayList<>(definition.getCalendar());
            changed.set(at, days);
            definition.setCalendar(changed);
        }

        // ---- what happens ----

        private void stages() {
            hinted(header(ID + "header.stages"));
            List<EventStage> stages = definition.getStages();
            for (int i = 0; i < stages.size(); i++) {
                String id = ID + "stage." + i;
                int at = i;
                EventStage stage = stages.get(i);
                entry(id, stage, stageLine(stage, i + 1), () -> {
                    definition.setStages(without(stages, at));
                    forget(ID + "stage.");
                });
                if (open.contains(stage)) stage(id, stage);
            }
            if (stages.size() < WorldEvent.MAX_STAGES) {
                hinted(add(ID + "stage.add", Kind.ACTION)).run(() -> {
                    EventStage added = new EventStage();
                    definition.setStages(with(stages, added));
                    openOnly(added);
                });
            }
            hinted(whole(ID + "minutes", 1, 1440, definition::getMinutes, definition::setMinutes)).unit("minutes");
            people(ID + "protect", definition.getProtect(), WorldEvent.MAX_PROTECTED, definition::setProtect);
        }

        private FormText stageLine(EventStage stage, int number) {
            Object what = stage.getName().isBlank() ? FormText.of("option.event_goal." + lower(stage.getGoal()))
                    : FormText.literal(stage.getName());
            int enemies = stage.getEnemies().stream().mapToInt(EventSquad::getCount).sum();
            return enemies == 0 ? FormText.of(ID + "stage.line", number, what)
                    : FormText.of(ID + "stage.line.enemies", number, what, enemies);
        }

        private void stage(String id, EventStage stage) {
            choiceOfGoal(id, stage);
            switch (stage.getGoal()) {
                case DEFEAT -> { }
                case SURVIVE -> named(whole(id + ".seconds", 1, EventStage.MAX_SECONDS, stage::getSeconds, stage::setSeconds),
                        ID + "stage.survive").unit("seconds");
                case HOLD -> named(whole(id + ".amount", 1, EventStage.MAX_SECONDS, stage::getAmount, stage::setAmount),
                        ID + "stage.hold").unit("seconds");
                case GATHER -> {
                    titled(item(id + ".item", stage::getItem, stage::setItem).required(), ID + "stage.item");
                    named(whole(id + ".amount", 1, EventStage.MAX_AMOUNT, stage::getAmount, stage::setAmount),
                            ID + "stage.amount");
                }
                case ESCORT -> {
                    people(id + ".caravan", stage.getCaravan(), EventStage.MAX_CARAVAN, stage::setCaravan,
                            ID + "stage.caravan");
                    route(id + ".route", stage);
                }
            }
            if (stage.getGoal() == Goal.HOLD || stage.getGoal() == Goal.GATHER) {
                named(point(id + ".at", stage::getAt, stage::setAt), ID + "stage.at").whenEmpty(FormText.of(ID + "in_the_middle"));
                titled(whole(id + ".radius", 1, 64, stage::getRadius, stage::setRadius), ID + "stage.radius").unit("blocks");
            }
            squads(id + ".enemies", stage.getEnemies(), stage::setEnemies, stage.getGoal() == Goal.ESCORT);
            named(text(id + ".name", WorldEvent.MAX_NAME, stage::getName, value -> stage.setName(value.trim())),
                    ID + "stage.name");
            advanced = true;
            named(text(id + ".text", WorldEvent.MAX_TEXT, stage::getText, stage::setText), ID + "stage.text")
                    .whenEmpty(FormText.of(ID + "usual"));
            if (stage.getGoal() != Goal.SURVIVE) {
                named(whole(id + ".limit", 0, EventStage.MAX_SECONDS, stage::getSeconds, stage::setSeconds),
                        ID + "stage.limit").unit("seconds");
            }
            named(whole(id + ".pause", 0, EventStage.MAX_SECONDS, stage::getPauseSeconds, stage::setPauseSeconds),
                    ID + "stage.pause").unit("seconds");
            if (stage.getGoal() == Goal.ESCORT) {
                named(whole(id + ".speed", 10, 300, stage::getSpeedPercent, stage::setSpeedPercent), ID + "stage.speed")
                        .unit("percent");
                named(whole(id + ".wait", 0, 128, stage::getWaitBlocks, stage::setWaitBlocks), ID + "stage.wait").unit("blocks");
            }
            named(pick(id + ".scene", Source.SCENE, () -> text(stage.getScene()), value -> stage.setScene(id(value))),
                    ID + "stage.scene");
            advanced = false;
        }

        private void choiceOfGoal(String id, EventStage stage) {
            named(choice(id + ".goal", "event_goal", Goal.values(), stage::getGoal, goal -> {
                if (goal == stage.getGoal()) return;
                // For one goal it is the way to win, for the others a limit.
                stage.setSeconds(goal == Goal.SURVIVE ? 60 : 0);
                stage.setGoal(goal);
                forget(id + ".");
            }).listed(), ID + "stage.goal");
        }

        private void route(String id, EventStage stage) {
            List<EventPoint> route = stage.getRoute();
            for (int i = 0; i < route.size(); i++) {
                int at = i;
                point(id + "." + i, () -> stage.getRoute().get(at), value -> {
                    List<EventPoint> changed = new ArrayList<>(stage.getRoute());
                    changed.set(at, value);
                    stage.setRoute(changed);
                }).required().label(FormText.of(ID + "stage.point", i + 1)).hint(FormText.of("world.place.hint")).remove(() -> {
                    stage.setRoute(without(route, at));
                    forget(id + ".");
                });
            }
            if (route.size() < EventStage.MAX_ROUTE) {
                named(add(id + ".add", Kind.ACTION), ID + "stage.point.add").run(() -> stage.setRoute(with(route, pointHere())));
            }
        }

        // ---- enemies ----

        private void squads(String id, List<EventSquad> squads, Consumer<List<EventSquad>> set, boolean onTheWay) {
            for (int i = 0; i < squads.size(); i++) {
                int at = i;
                EventSquad squad = squads.get(i);
                entry(id + "." + i, squad, squadLine(squad), () -> {
                    set.accept(without(squads, at));
                    forget(id + ".");
                });
                if (open.contains(squad)) squad(id + "." + i, squad, onTheWay);
            }
            if (squads.size() < EventStage.MAX_SQUADS) {
                named(add(id + ".add", Kind.ACTION), ID + "squad.add").run(() -> {
                    EventSquad added = new EventSquad(NamespacedId.of("minecraft:zombie"), 4);
                    set.accept(with(squads, added));
                    openOnly(added);
                });
            }
        }

        private FormText squadLine(EventSquad squad) {
            Object who = squad.getId() == null ? "?" : FormText.literal(catalog()
                    .labelOf(Source.SPAWNABLE, squad.getId().toString()).orElse(readable(squad.getId().toString())));
            return squad.getAtPoint() > 0 ? FormText.of(ID + "squad.line.point", squad.getCount(), who, squad.getAtPoint())
                    : squad.getAfterSeconds() > 0
                    ? FormText.of(ID + "squad.line.later", squad.getCount(), who, squad.getAfterSeconds())
                    : FormText.of(ID + "squad.line", squad.getCount(), who);
        }

        private void squad(String id, EventSquad squad, boolean onTheWay) {
            named(pick(id + ".who", Source.HELPER, () -> text(squad.getId()), value -> squad.setId(id(value))).required(),
                    ID + "squad.who");
            titled(whole(id + ".count", 1, EventSquad.MAX_COUNT, squad::getCount, squad::setCount), ID + "squad.count");
            named(toggle(id + ".grows", () -> !squad.isFixed(), grows -> squad.setFixed(!grows)), ID + "squad.grows");
            named(whole(id + ".after", 0, EventStage.MAX_SECONDS, squad::getAfterSeconds, squad::setAfterSeconds),
                    ID + "squad.after").unit("seconds");
            if (onTheWay) {
                named(whole(id + ".point", 0, EventStage.MAX_ROUTE, squad::getAtPoint, squad::setAtPoint), ID + "squad.point");
            }
            named(point(id + ".at", squad::getAt, squad::setAt), ID + "squad.at").whenEmpty(FormText.of(ID + "squad.at.empty"));
        }

        // ---- what comes of it ----

        private void occupation() {
            hinted(toggle(ID + "occupation", () -> definition.getOccupation() != null, on -> {
                if (on == (definition.getOccupation() != null)) return;
                EventOccupation occupation = on ? new EventOccupation() : null;
                if (on) occupation.setEnemies(List.of(new EventSquad(NamespacedId.of("minecraft:husk"), 6)));
                definition.setOccupation(occupation);
            }));
            EventOccupation occupation = definition.getOccupation();
            if (occupation == null) return;
            String id = ID + "occupation.";
            squads(id + "enemies", occupation.getEnemies(), occupation::setEnemies, false);
            hinted(whole(id + "minutes", 0, EventStart.MAX_MINUTES, occupation::getMinutes, occupation::setMinutes))
                    .unit("minutes");
            hinted(toggle(id + "closes", occupation::isClosesServices, occupation::setClosesServices));
            rewards(id + "rewards", occupation.getRewards(), occupation::setRewards);
            advanced = true;
            hinted(text(id + "text", WorldEvent.MAX_TEXT, occupation::getText, occupation::setText))
                    .whenEmpty(FormText.of(ID + "usual"));
            moment(id + "freed", occupation.getFreed());
            advanced = false;
        }

        /** What an author rarely needs at the beginning, at the end, or when a place is free again. */
        private void moment(String id, EventMoment moment) {
            header(id + ".header");
            if (moment == definition.getStarted() || definition.getOccupation() != null
                    && moment == definition.getOccupation().getFreed()) {
                named(text(id + ".text", WorldEvent.MAX_TEXT, moment::getText, moment::setText), ID + "says")
                        .whenEmpty(FormText.of(ID + "usual"));
            }
            titled(pick(id + ".sound", Source.SOUND, moment::getSound, moment::setSound), ID + "moment.sound");
            named(pick(id + ".scene", Source.SCENE, () -> text(moment.getScene()), value -> moment.setScene(id(value))),
                    ID + "moment.scene");
            named(pick(id + ".next", Source.EVENT, () -> text(moment.getNext()), value -> moment.setNext(id(value))),
                    ID + "moment.next");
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
                        }), ID + "moment.command");
                if (!isNew) {
                    row.remove(() -> {
                        moment.setCommands(without(commands, at));
                        forget(id + ".command.");
                    });
                }
            }
        }

        private void rewards(String id, List<QuestReward> rewards, Consumer<List<QuestReward>> set) {
            for (int i = 0; i < rewards.size(); i++) {
                int at = i;
                QuestReward reward = rewards.get(i);
                entry(id + "." + i, reward, rewardLine(reward), () -> {
                    set.accept(without(rewards, at));
                    forget(id + ".");
                });
                if (open.contains(reward)) reward(id + "." + i, reward);
            }
            if (rewards.size() < WorldEvent.MAX_REWARDS) {
                hinted(add(id + ".add", Kind.ACTION)).run(() -> {
                    QuestReward added = new QuestReward(QuestReward.Type.ITEM, "minecraft:emerald", 5);
                    set.accept(with(rewards, added));
                    openOnly(added);
                });
            }
        }

        private FormText rewardLine(QuestReward reward) {
            String target = reward.getTarget() == null ? "" : reward.getTarget();
            if (reward.getType() == QuestReward.Type.CUSTOM) {
                return FormText.of(ID + "reward.line.other", OutsideMod.kind(reward.getCustomType())
                        .<Object>map(kind -> FormText.of(kind.formText())).orElse(reward.getCustomType()), readable(target));
            }
            return switch (reward.getType()) {
                case EXPERIENCE -> FormText.of(ID + "reward.line.experience", reward.getAmount());
                case ITEM -> FormText.of(ID + "reward.line.item", reward.getAmount(), readable(target));
                case FACTION_POINTS -> FormText.of(ID + "reward.line.faction_points", reward.getAmount(), FormText.literal(
                        catalog().labelOf(Source.FACTION, target).orElse(readable(target))));
                case TITLE -> FormText.of(ID + "reward.line.other", FormText.of("option.reward.title"), FormText.literal(
                        catalog().labelOf(Source.TITLE, target).orElse(readable(target))));
                default -> FormText.of(ID + "reward.line.other",
                        FormText.of("option.reward." + lower(reward.getType())), readable(target));
            };
        }

        private void reward(String id, QuestReward reward) {
            QuestReward.Type[] own = Arrays.stream(QuestReward.Type.values())
                    .filter(type -> type != QuestReward.Type.CUSTOM).toArray(QuestReward.Type[]::new);
            titled(withOutside(choice(id + ".type", "reward", own, reward::getType, type -> { }), OutsideKind.Use.REWARD,
                    reward.getCustomType()).listed().bind(() -> reward.getType() == QuestReward.Type.CUSTOM
                    ? reward.getCustomType() : reward.getType().name(), value -> become(id, reward, value)), ID + "reward.type");
            boolean counts = true;
            switch (reward.getType()) {
                case EXPERIENCE -> { }
                case ITEM -> titled(item(id + ".target", () -> itemOf(reward), kind -> {
                    reward.setTarget(kind == null ? "" : kind.itemId().toString());
                    reward.setItemData(kind == null ? "" : kind.data());
                }).required(), ID + "reward.item");
                case FACTION_POINTS -> titled(pick(id + ".target", Source.FACTION, reward::getTarget, reward::setTarget)
                        .required(), ID + "reward.faction");
                case TITLE -> {
                    titled(pick(id + ".target", Source.TITLE, reward::getTarget, reward::setTarget).required(), ID + "reward.title");
                    counts = false;
                }
                case COMMAND -> {
                    named(text(id + ".target", EventMoment.MAX_COMMAND, reward::getTarget,
                            value -> reward.setTarget(value.trim())).required(), ID + "reward.command");
                    counts = false;
                }
                case CUSTOM -> {
                    OutsideKind kind = OutsideMod.kind(reward.getCustomType()).orElse(null);
                    if (kind == null) return;
                    outsideTarget(id + ".target", kind, reward::getTarget, reward::setTarget);
                    counts = kind.hasAmount();
                }
                default -> titled(text(id + ".target", 256, reward::getTarget, reward::setTarget).required(), ID + "reward.what");
            }
            if (!counts) return;
            int least = reward.getType() == QuestReward.Type.FACTION_POINTS ? -MAX_REWARD : 1;
            titled(whole(id + ".amount", least, MAX_REWARD, reward::getAmount, reward::setAmount), ID + "reward.amount");
        }

        private static ItemKind itemOf(QuestReward reward) {
            String target = reward.getTarget();
            return target == null || target.isBlank() ? null : ItemKind.of(target + reward.getItemData());
        }

        private void become(String id, QuestReward reward, String type) {
            boolean outside = OutsideMod.kind(type).isPresent();
            QuestReward.Type chosen = outside ? QuestReward.Type.CUSTOM : QuestReward.Type.valueOf(type);
            if (chosen == reward.getType() && (!outside || type.equals(reward.getCustomType()))) return;
            reward.setType(chosen);
            reward.setCustomType(outside ? type : "");
            reward.setTarget("");
            reward.setItemData("");
            reward.setAmount(chosen == QuestReward.Type.EXPERIENCE ? 50 : 1);
            forget(id + ".");
        }

        // ---- the rest ----

        private void more() {
            header(ID + "header.strength");
            var growth = definition.getGrowth();
            hinted(whole(ID + "grow.count", 0, 1000, growth::getCountPercent, growth::setCountPercent)).unit("percent");
            hinted(whole(ID + "grow.health", 0, 1000, growth::getHealthPercent, growth::setHealthPercent)).unit("percent");
            hinted(whole(ID + "grow.damage", 0, 1000, growth::getDamagePercent, growth::setDamagePercent)).unit("percent");
            hinted(whole(ID + "grow.players", 1, 100, growth::getMaxPlayers, growth::setMaxPlayers));
            hinted(whole(ID + "max_alive", 1, WorldEvent.MAX_ALIVE, definition::getMaxAlive, definition::setMaxAlive));
            header(ID + "header.more");
            hinted(toggle(ID + "enabled", definition::isEnabled, definition::setEnabled));
            hinted(toggle(ID + "secret", definition::isSecret, definition::setSecret));
            choice(ID + "color", "event_color", WorldEvent.Color.values(), definition::getColor, definition::setColor);
            hinted(choice(ID + "announce", "event_audience", WorldEvent.Audience.values(), definition::getAnnounceTo,
                    definition::setAnnounceTo));
            hinted(pick(ID + "music", Source.SOUND, definition::getMusic, definition::setMusic));
            hinted(whole(ID + "empty", 0, EventStage.MAX_SECONDS, definition::getEmptySeconds, definition::setEmptySeconds))
                    .unit("seconds");
            hinted(toggle(ID + "lost_alone", definition::isLostWhenNobodyCame, definition::setLostWhenNobodyCame));
        }

        // ---- kinds of rows ----

        private void entry(String id, Object thing, FormText line, Runnable remove) {
            add(id, Kind.ENTRY).label(line).bind(() -> String.valueOf(open.contains(thing)), value -> { })
                    .run(() -> openOrClose(thing)).remove(remove);
        }

        /** For rows that come several times: their id says which one, and the text is the same. */
        private static FormField titled(FormField row, String text) { return row.label(FormText.of(text)); }

        private static FormField named(FormField row, String text) {
            return titled(row, text).hint(FormText.of(text + ".hint"));
        }

        /** A place in the dimension of the event, or nothing. */
        private FormField point(String id, Supplier<EventPoint> read, Consumer<EventPoint> write) {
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

        private static String written(EventPoint point) {
            return plain(point.x()) + " " + plain(point.y()) + " " + plain(point.z());
        }

        private void people(String id, List<NamespacedId> people, int most, Consumer<List<NamespacedId>> set) {
            people(id, people, most, set, id);
        }

        /** NPCs, one row each and one to add the next. The same one can be there several times. */
        private void people(String id, List<NamespacedId> people, int most, Consumer<List<NamespacedId>> set, String text) {
            for (int i = 0; i <= people.size() && i < most; i++) {
                int at = i;
                boolean isNew = i == people.size();
                FormField row = pick(id + "." + i, Source.SPAWNABLE, () -> isNew ? "" : text(people.get(at)), value -> {
                    List<NamespacedId> changed = new ArrayList<>(people);
                    if (!isNew) changed.remove(at);
                    NamespacedId chosen = id(value);
                    if (chosen != null) changed.add(at, chosen);
                    set.accept(changed);
                }).label(i == 0 ? FormText.of(text) : FormText.literal("")).hint(FormText.of(text + ".hint"));
                if (!isNew) {
                    row.remove(() -> {
                        set.accept(without(people, at));
                        forget(id + ".");
                    });
                }
            }
        }
    }

    private static String readable(String id) { return id.substring(id.indexOf(':') + 1).replace('_', ' '); }
}
