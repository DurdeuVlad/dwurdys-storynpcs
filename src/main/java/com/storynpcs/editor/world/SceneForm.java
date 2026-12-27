package com.storynpcs.editor.world;

import com.storynpcs.creator.scene.SceneDefinition;
import com.storynpcs.creator.scene.SceneStep;
import com.storynpcs.creator.scene.SceneStep.Action;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcAi.AnimationStance;
import com.storynpcs.domain.npc.NpcInventory.ItemSlot;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.RowBuilder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A scene, read like a script: one line for each thing that somebody does, in
 * the order of time. A click on a line opens it for editing below.
 */
public final class SceneForm extends DefinitionForm<SceneDefinition> {

    private static final String STEP = "world.scene.step";
    private static final int CLOSED = -1;
    private static final int MAX_ACTORS = 32;
    private static final double PAUSE_BEFORE_NEXT = 3;
    /** How much longer than its last step a scene may run, for somebody who is still walking or following. */
    private static final int TICKS_AFTER_LAST_STEP = 1200;

    private final Whereabouts here;
    private final boolean isNew;
    private final List<SceneStep> steps;
    private final SceneCameraRows camera;
    private int open = CLOSED;

    public SceneForm(String json, EditorCatalog catalog, Whereabouts here) {
        super(SceneDefinition.class, json, new SceneDefinition(), catalog);
        this.here = here;
        this.isNew = json.isEmpty();
        this.camera = new SceneCameraRows(this, definition.getCamera(), here);
        this.steps = new ArrayList<>(definition.getSteps());
        sort();
    }

    @Override
    public String title() { return definition.getName(); }

    /** The line that is open for editing; -1 when none is. */
    public int openStep() { return open; }

    private void sort() {
        SceneStep edited = open == CLOSED ? null : steps.get(open);
        steps.sort(Comparator.comparingDouble(SceneStep::atSeconds));
        for (int i = 0; i < steps.size(); i++) if (steps.get(i) == edited) open = i;
        keep();
    }

    /** Takes the steps over into the scene and makes sure that it is long enough for them. */
    private void keep() {
        definition.setSteps(steps);
        long last = steps.stream().mapToLong(SceneStep::tick).max().orElse(0);
        if (last >= definition.getMaxDurationTicks()) {
            definition.setMaxDurationTicks((int) last + TICKS_AFTER_LAST_STEP);
        }
    }

    private void openOrClose(int at) {
        open = open == at ? CLOSED : at;
        sort();
        forget(STEP);
    }

    /** The next thing is usually said or done by the same NPC, a moment later. */
    private void addStep() {
        SceneStep before = steps.isEmpty() ? null : steps.get(open == CLOSED ? steps.size() - 1 : open);
        steps.add(new SceneStep(before == null ? 0 : Math.min(before.atSeconds() + PAUSE_BEFORE_NEXT, SceneStep.MAX_SECONDS),
                before == null ? null : before.npc(), Action.SAY, "", null, null));
        open = steps.size() - 1;
        sort();
        forget(STEP);
    }

    private void removeStep(int at) {
        steps.remove(at);
        if (open == at) open = CLOSED;
        else if (open > at) open--;
        keep();
        forget(STEP);
    }

    @Override
    protected FormText missing() {
        for (int i = 0; i < steps.size(); i++) {
            if (i != open && steps.get(i).problem() != null) {
                return FormText.of("world.scene.error.step", time(steps.get(i)));
            }
        }
        return camera.problem();
    }

    @Override
    protected List<FormField> rows() { return new SceneRows().build(); }

    /** A scene goes on for an hour at most. */
    private static final int LONGEST_SECONDS = 3600;

    private static String time(SceneStep step) { return RowBuilder.plain(step.atSeconds()); }

    // ---- a line of the script ----

    private FormText line(SceneStep step) {
        String value = step.text();
        Object what = switch (step.action()) {
            case FACTION -> name(Source.FACTION, value);
            case LOOK, FOLLOW, ATTACK -> somebody(value);
            case POSE -> step.pose() == null ? value : FormText.of("option.pose." + RowBuilder.lower(step.pose()));
            case ANIMATE -> name(Source.ANIMATION, animation(step));
            case EQUIP -> value.isEmpty() || value.equalsIgnoreCase(SceneStep.NOTHING)
                    ? FormText.of("world.scene.nothing") : readable(value);
            default -> value;
        };
        boolean stops = value.equalsIgnoreCase(SceneStep.NOTHING)
                && (step.action() == Action.FOLLOW || step.action() == Action.ATTACK);
        return FormText.of("world.scene.line." + RowBuilder.lower(step.action()) + (stops ? ".stop" : ""), time(step),
                step.npc() == null ? FormText.of("world.scene.nobody_yet") : name(Source.SPAWNABLE, step.npc().toString()),
                what);
    }

    private Object name(Source source, String id) {
        return FormText.literal(catalog().labelOf(source, id).orElse(readable(id)));
    }

    private Object somebody(String who) {
        return who.equalsIgnoreCase(SceneStep.PLAYER) ? FormText.of("world.scene.player")
                : who.contains(":") ? name(Source.SPAWNABLE, who) : who;
    }

    private static String readable(String id) { return id.substring(id.indexOf(':') + 1).replace('_', ' '); }

    /** The id of the animation; "wave" is short for "storynpcs:wave". */
    private static String animation(SceneStep step) {
        String name = step.text().split("\\s+")[0];
        return name.isEmpty() || name.contains(":") ? name : "storynpcs:" + name;
    }

    /** What an action starts out with, so that most of them work at once. */
    private String usual(Action action) {
        return switch (action) {
            case SAY, COMMAND, FACTION, EQUIP, RESET -> "";
            case WALK, TELEPORT -> written(here.now());
            case LOOK, FOLLOW, ATTACK -> SceneStep.PLAYER;
            case ANIMATE -> "wave";
            case POSE -> AnimationStance.SITTING.name();
            case SPEED -> "0.25";
            case SIZE -> "5";
        };
    }

    private static String written(Spot spot) {
        return RowBuilder.plain(spot.x()) + " " + RowBuilder.plain(spot.y()) + " " + RowBuilder.plain(spot.z());
    }

    private final class SceneRows extends Rows {
        SceneRows() { super(SceneForm.this); }

        List<FormField> build() {
            FormField name = text("world.scene.name", 64, definition::getName, value -> definition.setName(value.trim()));
            if (isNew) name.required();
            for (int i = 0; i < steps.size(); i++) {
                int at = i;
                add(STEP + "." + i, Kind.ENTRY).label(line(steps.get(i)))
                        .bind(() -> String.valueOf(open == at), value -> {}).run(() -> openOrClose(at))
                        .remove(() -> removeStep(at));
                if (i == open) step(STEP + "." + i, i);
            }
            if (steps.size() < SceneDefinition.MAX_STEPS) {
                hinted(add("world.scene.add", Kind.ACTION)).run(SceneForm.this::addStep);
            }
            include(camera.build());
            advanced = true;
            actors();
            hinted(choice("world.scene.stopped", "scene_stopped", SceneDefinition.CancelRecovery.values(),
                    definition::getCancelRecovery, definition::setCancelRecovery));
            if (!definition.getStages().isEmpty()) note("world.scene.stages", definition.getStages().size());
            return rows();
        }

        /** NPCs that come just for the scene. The same one can come several times. */
        private void actors() {
            List<NamespacedId> actors = definition.getParticipantTemplateIds();
            for (int i = 0; i <= actors.size() && i < MAX_ACTORS; i++) {
                int at = i;
                boolean isNext = i == actors.size();
                FormField row = pick("world.scene.actors." + i, Source.SPAWNABLE,
                        () -> isNext ? "" : text(actors.get(at)), value -> changeActor(actors, at, id(value)))
                        .label(i == 0 ? FormText.of("world.scene.actors") : FormText.literal(""))
                        .hint(FormText.of("world.scene.actors.hint"));
                if (!isNext) {
                    row.remove(() -> {
                        changeActor(actors, at, null);
                        forget("world.scene.actors.");
                    });
                }
            }
        }

        private void changeActor(List<NamespacedId> actors, int at, NamespacedId actor) {
            List<NamespacedId> changed = new ArrayList<>(actors);
            if (at < changed.size()) changed.remove(at);
            if (actor != null) changed.add(at, actor);
            definition.setParticipantTemplateIds(changed);
            definition.setMaxEntities(Math.max(definition.getMaxEntities(), Math.max(1, changed.size())));
        }

        // ---- the open step ----

        private void step(String id, int at) {
            decimal(id + ".time", 0, SceneStep.MAX_SECONDS, () -> steps.get(at).atSeconds(), value -> {
                SceneStep step = steps.get(at);
                replace(at, new SceneStep(value, step.npc(), step.action(), step.value(), step.slot(), step.itemData()));
            }).label(FormText.of("world.scene.time")).hint(FormText.of("world.scene.time.hint")).unit("seconds");
            pick(id + ".npc", Source.SPAWNABLE, () -> text(steps.get(at).npc()), value -> {
                SceneStep step = steps.get(at);
                replace(at, new SceneStep(step.atSeconds(), id(value), step.action(), step.value(), step.slot(),
                        step.itemData()));
            }).required().label(FormText.of("world.scene.npc")).hint(FormText.of("world.scene.npc.hint"));
            choice(id + ".does", "scene", Action.values(), () -> steps.get(at).action(), action -> {
                if (action == steps.get(at).action()) return;
                SceneStep step = steps.get(at);
                replace(at, new SceneStep(step.atSeconds(), step.npc(), action, usual(action),
                        action == Action.EQUIP ? ItemSlot.RIGHT_HAND : null, null));
                forget(id + ".value");
            }).listed().label(FormText.of("world.scene.does"));
            value(id + ".value", at);
        }

        private void replace(int at, SceneStep step) {
            steps.set(at, step);
            keep();
        }

        private String get(int at) { return steps.get(at).text(); }

        /** Refuses what the scene could not play. */
        private void set(int at, String value) {
            SceneStep old = steps.get(at);
            SceneStep step = new SceneStep(old.atSeconds(), old.npc(), old.action(), value.trim(), old.slot(),
                    old.value() != null && old.value().equals(value) ? old.itemData() : null);
            NamespacedId anybody = old.npc() == null ? NamespacedId.of("storynpcs:anybody") : old.npc();
            if (!value.isBlank() && new SceneStep(old.atSeconds(), anybody, old.action(), value.trim(), old.slot(), null)
                    .problem() != null) {
                throw new FormField.FormException(FormText.of("world.scene.error." + (old.action() == Action.LOOK
                        ? "look" : "place")));
            }
            replace(at, step);
        }

        private void value(String id, int at) {
            Action action = steps.get(at).action();
            String key = "world.scene.value." + lower(action);
            FormField row = switch (action) {
                case SAY, COMMAND -> text(id, SceneStep.MAX_VALUE, () -> get(at), value -> set(at, value)).required();
                case WALK, TELEPORT -> text(id, 64, () -> get(at), value -> set(at, value)).required()
                        .side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> hereFor(id, at));
                case LOOK -> pick(id, Source.SOMEBODY, () -> get(at), value -> set(at, value)).required()
                        .side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> hereFor(id, at));
                case FOLLOW, ATTACK -> pick(id, Source.SOMEBODY, () -> get(at), value -> set(at, value)).required();
                case FACTION -> pick(id, Source.FACTION, () -> get(at), value -> set(at, value)).required();
                case POSE -> choice(id, "pose", AnimationStance.values(), () -> steps.get(at).pose(),
                        pose -> set(at, pose.name()));
                case SPEED -> decimal(id, 0, 5, () -> amount(at), value -> set(at, plain(value)));
                case SIZE -> whole(id, 1, 30, () -> (int) amount(at), value -> set(at, String.valueOf(value)));
                case ANIMATE -> animation(id, at);
                case EQUIP -> equipment(id, at);
                case RESET -> null;
            };
            if (row != null) row.label(FormText.of(key)).hint(FormText.of(key + ".hint"));
        }

        private double amount(int at) {
            Double number = steps.get(at).number(0, 30);
            return number == null ? 0 : number;
        }

        private void hereFor(String id, int at) {
            set(at, written(here.now()));
            forget(id);
        }

        private FormField animation(String id, int at) {
            FormField row = pick(id, Source.ANIMATION, () -> SceneForm.animation(steps.get(at)),
                    chosen -> set(at, chosen + lasting(at))).required();
            add(id + ".seconds", Kind.NUMBER).label(FormText.of("world.scene.lasts"))
                    .hint(FormText.of("world.scene.lasts.hint"))
                    .whenEmpty(FormText.of("world.scene.lasts.empty"))
                    .bind(() -> lasting(at).trim(), value -> set(at, SceneForm.animation(steps.get(at))
                            + (value.isBlank() ? "" : " " + plain(number(value, 0.5, LONGEST_SECONDS, false).doubleValue()))));
            return row;
        }

        /** The seconds behind the name of an animation, with a space in front; empty to play it as it was made. */
        private String lasting(int at) {
            String[] parts = get(at).split("\\s+", 2);
            try {
                return parts.length < 2 ? "" : " " + plain(Double.parseDouble(parts[1]));
            } catch (NumberFormatException unreadable) {
                return "";
            }
        }

        private FormField equipment(String id, int at) {
            choice(id + ".slot", "scene_slot", ItemSlot.values(), () -> steps.get(at).slot(), slot -> {
                SceneStep step = steps.get(at);
                replace(at, new SceneStep(step.atSeconds(), step.npc(), step.action(), step.value(), slot, step.itemData()));
            }).listed().label(FormText.of("world.scene.slot"));
            return pick(id, Source.ITEM, () -> get(at).equalsIgnoreCase(SceneStep.NOTHING) ? "" : get(at),
                    value -> set(at, value)).whenEmpty(FormText.of("world.scene.nothing"));
        }
    }
}
