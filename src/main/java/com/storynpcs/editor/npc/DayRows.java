package com.storynpcs.editor.npc;

import com.storynpcs.domain.ai.WaypointPath;
import com.storynpcs.domain.boss.BossLook;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcInventory.ItemSlot;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.npc.NpcVoice;
import com.storynpcs.domain.routine.Activity;
import com.storynpcs.domain.routine.GameClock;
import com.storynpcs.domain.routine.Routine;
import com.storynpcs.domain.routine.RoutinePlace;
import com.storynpcs.domain.routine.RoutineStep;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.RowBuilder;
import com.storynpcs.editor.world.Spot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/**
 * The page of the NPC editor for the day of the NPC. A part of the day is one line; a click opens it.
 * Only what an author changes gets into the file.
 */
final class DayRows extends RowBuilder {

    private final NpcForm form;
    private final NpcDefinition npc;

    DayRows(NpcForm form) {
        super(form);
        this.form = form;
        this.npc = form.npc();
    }

    List<FormField> build() {
        Routine day = npc.getRoutine();
        hinted(toggle("day.enabled", () -> npc.getRoutine() != null && npc.getRoutine().isEnabled(), on -> {
            if (npc.getRoutine() != null) npc.getRoutine().setEnabled(on);
            else if (on) npc.setRoutine(Routine.usualDay());
        }));
        if (day == null || !day.isEnabled()) {
            note("day.about");
            return rows();
        }
        for (int i = 0; i < day.getSteps().size(); i++) step("day." + i, day, i);
        if (day.getSteps().isEmpty()) {
            add("day.usual", Kind.ACTION).run(() -> day.setSteps(Routine.usualDay().getSteps()));
        }
        if (day.getSteps().size() < Routine.MAX_STEPS) {
            add("day.add", Kind.ACTION).run(() -> {
                RoutineStep added = new RoutineStep("12:00", Activity.STAND);
                List<RoutineStep> more = new ArrayList<>(day.getSteps());
                more.add(added);
                day.setSteps(more);
                form.toggleInDay(added);
            });
        }
        return rows();
    }

    private void step(String id, Routine day, int at) {
        RoutineStep step = day.getSteps().get(at);
        add(id, Kind.ENTRY).label(line(step)).bind(() -> String.valueOf(form.isOpenInDay(step)), value -> { })
                .run(() -> form.toggleInDay(step)).remove(() -> {
                    List<RoutineStep> fewer = new ArrayList<>(day.getSteps());
                    fewer.remove(at);
                    day.setSteps(fewer);
                    form.forget("day.");
                });
        if (!form.isOpenInDay(step)) return;
        Activity activity = step.getActivity();
        text(id + ".at", 5, step::getAt, value -> {
            if (GameClock.parse(value).isEmpty()) throw new FormException(FormText.of("error.time"));
            step.setAt(value.trim());
        }).required().label(FormText.of("day.at")).hint(FormText.of("day.at.hint"));
        choice(id + ".do", "activity", Activity.values(), step::getActivity, chosen -> {
            if (chosen == step.getActivity()) return;
            step.setActivity(chosen);
            step.setRadius(null);
            form.forget(id + ".");
        }).listed().label(FormText.of("day.do")).hint(FormText.of("day.do." + lower(activity)));
        if (activity == Activity.PATROL) {
            WaypointPath path = step.getPath() == null || step.getPath().size() == 0 ? npc.getAi().getWaypointPath() : step.getPath();
            add(id + ".path", Kind.NOTE).label(FormText.of("day.path", path.size()));
        } else {
            place(id + ".place", step);
        }
        if (activity.rests()) {
            whole(id + ".search", 0, RoutineStep.MAX_SEARCH, step::search, value -> {
                if (value != step.search()) step.setRadius(value);
            }).unit("blocks").label(FormText.of("day.search")).hint(FormText.of("day.search.hint"));
        } else if (activity == Activity.WANDER) {
            whole(id + ".range", 0, RoutineStep.MAX_RADIUS, () -> range(step), value -> {
                if (value != range(step)) step.setRadius(value);
            }).unit("blocks").label(FormText.of("move.range"));
        }
        toggle(id + ".services", step::offersServices, value -> {
            if (value != step.offersServices()) step.setServices(value);
        }).label(FormText.of("day.services")).hint(FormText.of("day.services.hint"));
        toggle(id + ".talk", step::talks, value -> {
            if (value != step.talks()) step.setTalk(value);
        }).label(FormText.of("day.talk")).hint(FormText.of("day.talk.hint"));
        if (!step.talks() || !step.offersServices()) {
            text(id + ".refusal", NpcVoice.MAX_LINE_LENGTH, step::getRefusal, value -> step.setRefusal(blankToNull(value)))
                    .label(FormText.of("day.refusal")).hint(FormText.of("day.refusal.hint"));
        }
        text(id + ".say", NpcVoice.MAX_LINE_LENGTH, step::getSay, value -> step.setSay(blankToNull(value)))
                .label(FormText.of("day.say")).hint(FormText.of("day.say.hint"));
        if (step.talks()) {
            pick(id + ".dialogue", Source.DIALOGUE, () -> text(step.getDialogueId()), value -> step.setDialogueId(id(value)))
                    .label(FormText.of("day.dialogue")).hint(FormText.of("day.dialogue.hint"))
                    .whenEmpty(FormText.of("boss.usual"));
        }
        advanced = true;
        details(id, step);
        advanced = false;
    }

    private void details(String id, RoutineStep step) {
        if (step.getActivity() != Activity.SLEEP) lines(id + ".lines", step);
        if (!npc.getDisplay().isMob()) {
            if (step.getActivity() != Activity.PATROL && step.getActivity() != Activity.SLEEP) {
                pick(id + ".animation", Source.ANIMATION, () -> text(step.getAnimation()), value -> step.setAnimation(id(value)))
                        .label(FormText.of("day.animation")).whenEmpty(FormText.of("boss.usual"));
            }
            pick(id + ".hand", Source.ITEM, () -> {
                NpcItemStack held = look(step).getEquipment().get(ItemSlot.RIGHT_HAND);
                return held == null ? "" : held.itemId().toString();
            }, value -> {
                var item = id(value);
                change(step, item, (look, chosen) -> {
                    if (chosen == null) look.getEquipment().remove(ItemSlot.RIGHT_HAND);
                    else look.getEquipment().put(ItemSlot.RIGHT_HAND, NpcItemStack.single(chosen));
                });
            }).label(FormText.of("day.hand")).whenEmpty(FormText.of("boss.usual"));
            pick(id + ".skin", Source.TEXTURE, () -> look(step).getSkinTexture(),
                    value -> change(step, blankToNull(value), BossLook::setSkinTexture))
                    .label(FormText.of("look.skin")).whenEmpty(FormText.of("boss.usual"));
        }
        choice(id + ".weather", "weather", RoutineStep.Weather.values(),
                () -> step.getWeather() == null ? RoutineStep.Weather.ANY : step.getWeather(),
                value -> step.setWeather(value == RoutineStep.Weather.ANY ? null : value))
                .label(FormText.of("day.weather")).hint(FormText.of("day.weather.hint"));
        text(id + ".days", 16, () -> step.getDays().stream().map(String::valueOf).collect(Collectors.joining(" ")), value -> {
            String[] days = value.isBlank() ? new String[0] : value.trim().split("[\\s,;]+");
            if (!Arrays.stream(days).allMatch(day -> day.matches("[1-7]"))) throw new FormException(FormText.of("error.days"));
            step.setDays(Arrays.stream(days).map(Integer::valueOf).toList());
        }).label(FormText.of("day.days")).hint(FormText.of("day.days.hint")).whenEmpty(FormText.of("day.every_day"));
        decimal(id + ".speed", RoutineStep.MIN_SPEED, RoutineStep.MAX_SPEED, step::pace, value -> {
            if (value != step.pace()) step.setSpeed(value);
        }).label(FormText.of("day.speed")).hint(FormText.of("day.speed.hint"));
    }

    private int range(RoutineStep step) { return step.getRadius() == null ? npc.getAi().getWalkingRange() : step.getRadius(); }

    /** Empty for the NPC's own place. */
    private void place(String id, RoutineStep step) {
        FormField row = text(id, 64, () -> written(spot(step.getPlace())),
                value -> step.setPlace(value.isBlank() ? null : place(parsePlace(value, spot(step.getPlace())), step.getPlace())))
                .label(FormText.of("day.place")).hint(FormText.of("day.place.hint")).whenEmpty(FormText.of("day.own_place"));
        if (form.here() != null) {
            row.side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> {
                Spot here = form.here().now();
                step.setPlace(new RoutinePlace(here.x(), here.y(), here.z(), here.yaw()));
                form.forget(id);
            });
        }
    }

    private static Spot spot(RoutinePlace place) {
        return place == null ? null : new Spot("", place.x(), place.y(), place.z(), place.yaw() == null ? 0 : place.yaw());
    }

    private static RoutinePlace place(Spot spot, RoutinePlace before) {
        return new RoutinePlace(spot.x(), spot.y(), spot.z(), before == null ? null : before.yaw());
    }

    /** One row for each line, and an empty one for the next. */
    private void lines(String id, RoutineStep step) {
        List<String> said = step.getLines();
        for (int i = 0; i <= said.size() && i < NpcVoice.MAX_LINES_PER_MOMENT; i++) {
            int at = i;
            FormField row = text(id + "." + i, NpcVoice.MAX_LINE_LENGTH, () -> at < said.size() ? said.get(at) : "", value -> {
                List<String> changed = new ArrayList<>(said);
                if (at < changed.size()) changed.set(at, value);
                else if (!value.isBlank()) changed.add(value);
                step.setLines(changed);
            }).label(i == 0 ? FormText.of("day.lines") : FormText.literal(""));
            if (i == 0) row.hint(FormText.of("day.lines.hint")).whenEmpty(FormText.of("boss.usual"));
            if (i < said.size()) {
                row.remove(() -> {
                    List<String> fewer = new ArrayList<>(said);
                    fewer.remove(at);
                    step.setLines(fewer);
                    form.forget(id + ".");
                });
            }
        }
    }

    private static BossLook look(RoutineStep step) { return step.getLook() == null ? new BossLook() : step.getLook(); }

    /** A look that changes nothing is not kept. */
    private static <T> void change(RoutineStep step, T value, BiConsumer<BossLook, T> set) {
        BossLook look = look(step);
        set.accept(look, value);
        step.setLook(look.changesNothing() ? null : look);
    }

    private static FormText line(RoutineStep step) {
        FormText what = FormText.of("option.activity." + lower(step.getActivity()));
        RoutinePlace place = step.getActivity() == Activity.PATROL ? null : step.getPlace();
        return place == null ? FormText.of("day.line", step.getAt(), what)
                : FormText.of("day.line.at", step.getAt(), what, written(new Spot("", Math.floor(place.x()), Math.floor(place.y()),
                        Math.floor(place.z()), 0)));
    }

    private static String blankToNull(String text) { return text == null || text.isBlank() ? null : text.trim(); }
}
