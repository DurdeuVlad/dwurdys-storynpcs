package com.storynpcs.editor.form;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dungeon.DungeonAim;
import com.storynpcs.domain.faction.FactionStanding;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.site.Look;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Option;
import com.storynpcs.editor.form.FormField.Source;

import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.domain.routine.GameClock;
import com.storynpcs.editor.world.Spot;
import com.storynpcs.editor.world.WorldForm;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** The kinds of rows that the editor forms are made of. */
public abstract class RowBuilder {

    private static final double TICKS = 20.0;

    private final FormInput input;
    private final List<FormField> rows = new ArrayList<>();
    /** While set, new rows only show in "All" mode. */
    protected boolean advanced;

    protected RowBuilder(FormInput input) { this.input = input; }

    protected List<FormField> rows() { return List.copyOf(rows); }

    /** Takes over rows that were made elsewhere; while {@link #advanced} is set, they only show in "All" mode too. */
    protected void include(List<FormField> made) {
        made.forEach(row -> rows.add(advanced ? row.advanced(true) : row));
    }

    // ---- row kinds ----

    protected FormField add(String id, Kind kind) {
        FormField row = new FormField(id, kind, FormText.of(id)).advanced(advanced);
        rows.add(row);
        return row;
    }

    /** Adds the tooltip that explains the row. */
    protected static FormField hinted(FormField row) {
        return row.hint(FormText.of(row.id() + ".hint"));
    }

    protected FormField header(String id) { return add(id, Kind.HEADER); }

    protected void note(String id, Object... args) { add(id, Kind.NOTE).label(FormText.of(id, args)); }

    protected FormField text(String id, int maxLength, Supplier<String> read, Consumer<String> write) {
        return add(id, Kind.TEXT).maxLength(maxLength).bind(() -> read.get() == null ? "" : read.get(), write);
    }

    protected FormField pick(String id, Source source, Supplier<String> read, Consumer<String> write) {
        return add(id, Kind.PICK).source(source).maxLength(512)
                .bind(() -> read.get() == null ? "" : read.get(), write);
    }

    /** An item, with its data when it was taken from the player's hand. */
    protected FormField item(String id, Supplier<ItemKind> read, Consumer<ItemKind> write) {
        return pick(id, Source.ITEM, () -> read.get() == null ? "" : read.get().toString(), value -> {
            try {
                write.accept(value.isBlank() ? null : ItemKind.of(value));
            } catch (IllegalArgumentException e) {
                throw new FormException(FormText.of("error.id"));
            }
        }).maxLength(ItemKind.MAX_LENGTH).itemData();
    }

    protected FormField toggle(String id, BooleanSupplier read, Consumer<Boolean> write) {
        return add(id, Kind.TOGGLE).bind(() -> String.valueOf(read.getAsBoolean()),
                value -> write.accept(Boolean.parseBoolean(value)));
    }

    protected FormField whole(String id, int min, int max, IntSupplier read, IntConsumer write) {
        return add(id, Kind.NUMBER).required().bind(() -> String.valueOf(read.getAsInt()),
                value -> write.accept(number(value, min, max, true).intValue()));
    }

    protected FormField decimal(String id, double min, double max, DoubleSupplier read, DoubleConsumer write) {
        return add(id, Kind.NUMBER).required().bind(() -> plain(read.getAsDouble()),
                value -> write.accept(number(value, min, max, false).doubleValue()));
    }

    /** Ticks in the definition, seconds on screen. */
    protected FormField seconds(String id, int minTicks, int maxTicks, IntSupplier read, IntConsumer write) {
        return add(id, Kind.NUMBER).required().bind(() -> plain(read.getAsInt() / TICKS),
                value -> write.accept((int) Math.round(
                        number(value, minTicks / TICKS, maxTicks / TICKS, false).doubleValue() * TICKS))).unit("seconds");
    }

    /** Resistances run from 0 (double damage) over 1 (normal) to 2 (immune); shown as -100 to 100 percent. */
    protected void percent(String id, DoubleSupplier read, DoubleConsumer write) {
        whole(id, -100, 100, () -> (int) Math.round((read.getAsDouble() - 1) * 100),
                value -> write.accept(1 + value / 100.0)).unit("percent");
    }

    private static final double WORLD_EDGE = 29_999_984;

    /** Three numbers in one row, and a button that takes the place where the author stands, if that is known. */
    protected FormField place(String id, Supplier<Spot> read, Consumer<Spot> write, WorldForm.Whereabouts here) {
        FormField row = text(id, 64, () -> written(read.get()), value -> write.accept(parsePlace(value, read.get())))
                .required().hint(FormText.of("world.place.hint"));
        return here == null ? row : row.side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> {
            write.accept(here.now());
            input.forget(id);
        });
    }

    protected static String written(Spot spot) {
        return spot == null ? "" : plain(spot.x()) + " " + plain(spot.y()) + " " + plain(spot.z());
    }

    protected static Spot parsePlace(String value, Spot before) {
        String[] parts = value.trim().split("[\\s,;]+");
        if (parts.length != 3) throw new FormException(FormText.of("world.error.place"));
        for (String part : parts) {
            if (!part.matches("-?\\d+(\\.\\d*)?")) throw new FormException(FormText.of("world.error.place"));
        }
        return new Spot(before == null ? "minecraft:overworld" : before.dimension(),
                number(parts[0], -WORLD_EDGE, WORLD_EDGE, false).doubleValue(),
                number(parts[1], -2032, 2031, false).doubleValue(),
                number(parts[2], -WORLD_EDGE, WORLD_EDGE, false).doubleValue(),
                before == null ? 0 : before.yaw());
    }

    protected FormField color(String id, IntSupplier read, IntConsumer write) {
        return add(id, Kind.COLOR).required().maxLength(7)
                .bind(() -> String.format(Locale.ROOT, "#%06X", read.getAsInt()), value -> {
                    String hex = value.trim().startsWith("#") ? value.trim().substring(1) : value.trim();
                    if (!hex.matches("[0-9a-fA-F]{6}")) throw new FormException(FormText.of("error.color"));
                    write.accept(Integer.parseInt(hex, 16));
                });
    }

    protected <E extends Enum<E>> FormField choice(String id, String group, E[] values,
                                                Supplier<E> read, Consumer<E> write) {
        return add(id, Kind.CHOICE).options(Arrays.stream(values).map(value -> option(group, value)).toList())
                .bind(() -> read.get() == null ? "" : read.get().name(), value -> write.accept(
                        Arrays.stream(values).filter(v -> v.name().equals(value)).findFirst().orElseThrow()));
    }

    protected FormField choice(String id, List<String> values, String group,
                             Supplier<String> read, Consumer<String> write) {
        return add(id, Kind.CHOICE).options(values.stream().map(value -> new Option(value,
                FormText.of("option." + group + "." + value.toLowerCase(Locale.ROOT)))).toList()).bind(read, write);
    }

    protected static Option option(String group, Enum<?> value) {
        return new Option(value.name(), FormText.of("option." + group + "." + lower(value)));
    }

    /**
     * A set of ids: one row each, and one empty row to add the next.
     *
     * @return the first row
     */
    protected FormField idList(String id, Source source, int max, Collection<NamespacedId> ids,
                        Consumer<Set<NamespacedId>> write) {
        return idList(id, max, ids, write, (row, read, set) -> pick(row, source, read, set));
    }

    /** Makes the row of one entry. */
    protected interface EntryRow {
        FormField make(String id, Supplier<String> read, Consumer<String> write);
    }

    protected FormField idList(String id, int max, Collection<NamespacedId> ids,
                        Consumer<Set<NamespacedId>> write, EntryRow entry) {
        List<NamespacedId> all = new ArrayList<>(ids);
        int first = rows.size();
        for (int i = 0; i <= all.size() && i < max; i++) {
            int at = i;
            boolean isNew = i == all.size();
            FormField row = entry.make(id + "." + i, () -> isNew ? "" : text(all.get(at)), value -> {
                NamespacedId chosen = id(value);
                List<NamespacedId> changed = new ArrayList<>(all);
                if (!isNew) changed.remove(at);
                if (chosen != null) changed.add(Math.min(at, changed.size()), chosen);
                write.accept(new LinkedHashSet<>(changed));
            }).label(i == 0 ? FormText.of(id) : FormText.literal(""));
            if (!isNew) {
                row.remove(() -> {
                    List<NamespacedId> fewer = new ArrayList<>(all);
                    fewer.remove(at);
                    write.accept(new LinkedHashSet<>(fewer));
                    input.forget(id + ".");
                });
            }
        }
        return rows.get(first);
    }

    // ---- conditions ----

    /** A condition as it starts out: complete except for what only the author can choose. */
    private static DialogueCondition fresh(DialogueCondition.Type type) {
        return switch (type) {
            case QUEST_STATUS -> new DialogueCondition(type, "", "==", "COMPLETED");
            case FACTION_STANDING -> new DialogueCondition(type, "", "==", "FRIENDLY");
            case FACTION_POINTS -> new DialogueCondition(type, "", ">=", "0");
            case HAS_ITEM -> new DialogueCondition(type, "", ">=", "1");
            case HAS_PERMISSION -> new DialogueCondition(type, "2", "==", "");
            case DIALOGUE_SEEN -> new DialogueCondition(type, "", "==", "true");
            case TIME_OF_DAY -> new DialogueCondition(type, "DAY", "==", "");
            case PLAYER_LEVEL -> new DialogueCondition(type, "LEVEL", ">=", "10");
            case LEVEL -> new DialogueCondition(type, "PLAYER", ">=", "10");
            case REGION, REGION_FOUND, TITLE -> new DialogueCondition(type, "", "==", "");
            case WORLD_EVENT -> new DialogueCondition(type, "", "==", "RUNNING");
            case SITE_LOOK -> new DialogueCondition(type, "", "==", Look.WORLD);
            case DATE -> new DialogueCondition(type, "12-20..01-06", "==", "");
            case DUNGEON -> new DialogueCondition(type, DungeonAim.ANY, ">=", "1");
            case SCOREBOARD, NPC_DEFEATS, BOSS_DROPS -> new DialogueCondition(type, "", ">=", "1");
            case GEAR_LEVEL -> new DialogueCondition(type, QuestTargets.ANY, ">=", "1");
            case CHECK -> new DialogueCondition(type, "", ">=", "5");
            case CUSTOM -> DialogueCondition.outside("", "", "==", "");
        };
    }

    private static DialogueCondition fresh(OutsideKind kind) {
        return kind.measure() == OutsideKind.Measure.NUMBER
                ? DialogueCondition.outside(kind.id(), "", ">=", "10")
                : DialogueCondition.outside(kind.id(), "", "==", "");
    }

    /**
     * The conditions of a list, all of which must hold, and a row to add another.
     * {@code set} gets the whole new list when one is added, removed or changes its type.
     */
    protected void conditions(String id, List<DialogueCondition> conditions, int max,
                              Consumer<List<DialogueCondition>> set) {
        Consumer<List<DialogueCondition>> change = changed -> {
            set.accept(changed);
            input.forget(id + ".");
        };
        for (int i = 0; i < conditions.size(); i++) condition(id + "." + i, conditions, i, change);
        if (conditions.size() < max) {
            add(id + ".add", Kind.ACTION).label(FormText.of("seen.add")).run(() -> {
                List<DialogueCondition> more = new ArrayList<>(conditions);
                more.add(fresh(DialogueCondition.Type.QUEST_STATUS));
                change.accept(more);
            });
        }
    }

    private void condition(String id, List<DialogueCondition> conditions, int at,
                           Consumer<List<DialogueCondition>> setConditions) {
        DialogueCondition condition = conditions.get(at);
        DialogueCondition.Type[] own = Arrays.stream(DialogueCondition.Type.values())
                .filter(type -> type != DialogueCondition.Type.CUSTOM).toArray(DialogueCondition.Type[]::new);
        withOutside(choice(id + ".type", "condition", own, condition::getType, type -> { }),
                OutsideKind.Use.CONDITION, condition.getCustomType()).bind(
                () -> condition.getType() == DialogueCondition.Type.CUSTOM ? condition.getCustomType()
                        : condition.getType().name(), value -> {
            List<DialogueCondition> changed = new ArrayList<>(conditions);
            changed.set(at, OutsideMod.kind(value).map(RowBuilder::fresh)
                    .orElseGet(() -> fresh(DialogueCondition.Type.valueOf(value))));
            setConditions.accept(changed);
        }).label(FormText.of("seen.condition", at + 1)).remove(() -> {
            List<DialogueCondition> fewer = new ArrayList<>(conditions);
            fewer.remove(at);
            setConditions.accept(fewer);
        });
        Supplier<String> target = condition::getTarget;
        Consumer<String> setTarget = condition::setTarget;
        switch (condition.getType()) {
            case QUEST_STATUS -> {
                pick(id + ".target", Source.QUEST, target, setTarget).required().label(FormText.of("seen.quest"));
                operator(id, condition, "==", "!=");
                choice(id + ".value", "quest_status", QuestProgressState.Status.values(),
                        () -> parsed(QuestProgressState.Status.class, condition.getValue(),
                                QuestProgressState.Status.COMPLETED),
                        value -> condition.setValue(value.name())).label(FormText.of("seen.quest_status"));
            }
            case FACTION_STANDING -> {
                pick(id + ".target", Source.FACTION, target, setTarget).required().label(FormText.of("seen.faction"));
                choice(id + ".value", "standing", FactionStanding.values(),
                        () -> parsed(FactionStanding.class, condition.getValue(), FactionStanding.FRIENDLY),
                        value -> condition.setValue(value.name())).label(FormText.of("seen.standing"));
            }
            case FACTION_POINTS -> {
                pick(id + ".target", Source.FACTION, target, setTarget).required().label(FormText.of("seen.faction"));
                operator(id, condition, ">=", "<=", ">", "<", "==");
                amount(id, condition, -1_000_000, 1_000_000).label(FormText.of("seen.points"));
            }
            case HAS_ITEM -> {
                pick(id + ".target", Source.ITEM, target, setTarget).required().label(FormText.of("seen.item"));
                amount(id, condition, 1, 10_000).label(FormText.of("seen.amount"));
            }
            case HAS_PERMISSION -> text(id + ".target", 128, target, value -> setTarget.accept(value.trim()))
                    .required().label(FormText.of("seen.permission")).hint(FormText.of("seen.permission.hint"));
            case DIALOGUE_SEEN -> {
                pick(id + ".target", Source.DIALOGUE, target, setTarget).required().label(FormText.of("seen.dialogue"));
                choice(id + ".value", List.of("true", "false"), "dialogue_seen",
                        () -> "false".equalsIgnoreCase(condition.getValue()) ? "false" : "true",
                        condition::setValue).label(FormText.of("seen.dialogue_state"));
            }
            case TIME_OF_DAY -> {
                boolean isSpan = GameClock.Span.parse(target.get()).isPresent();
                choice(id + ".target", List.of("DAY", "NIGHT", "SPAN"), "time",
                        () -> isSpan ? "SPAN" : target.get().trim().toUpperCase(Locale.ROOT), value -> {
                            if (!value.equals("SPAN")) setTarget.accept(value);
                            else if (!isSpan) setTarget.accept("18:00..22:00");
                        }).label(FormText.of("seen.time"));
                if (isSpan) {
                    text(id + ".span", 16, target, value -> {
                        if (GameClock.Span.parse(value).isEmpty()) throw new FormException(FormText.of("error.span"));
                        setTarget.accept(value.trim());
                    }).required().label(FormText.of("seen.span")).hint(FormText.of("seen.span.hint"));
                }
            }
            case CUSTOM -> {
                OutsideKind kind = OutsideMod.kind(condition.getCustomType()).orElse(null);
                if (kind == null) return;
                outsideTarget(id + ".target", kind, target, setTarget);
                if (kind.measure() == OutsideKind.Measure.NUMBER) {
                    operator(id, condition, ">=", "<=", ">", "<", "==");
                    amount(id, condition, 0, 1_000_000).label(FormText.of(kind.formText() + ".value"));
                } else {
                    operator(id, condition, "==", "!=");
                }
            }
            case REGION, REGION_FOUND -> {
                pick(id + ".target", Source.REGION, target, setTarget).required().label(FormText.of("seen.region"));
                operator(id, condition, "==", "!=");
            }
            case WORLD_EVENT -> {
                pick(id + ".target", Source.EVENT, target, setTarget).required().label(FormText.of("seen.event"));
                operator(id, condition, "==", "!=");
                choice(id + ".value", List.of("RUNNING", "OCCUPIED", "WON", "LOST"), "event_state",
                        () -> condition.getValue().trim().toUpperCase(Locale.ROOT), condition::setValue)
                        .label(FormText.of("seen.event_state"));
            }
            case DATE -> {
                text(id + ".target", 16, target, value -> setTarget.accept(value.trim()))
                        .required().label(FormText.of("seen.days")).hint(FormText.of("seen.days.hint"));
                operator(id, condition, "==", "!=");
            }
            case TITLE -> {
                pick(id + ".target", Source.TITLE, target, setTarget).required().label(FormText.of("seen.title"));
                operator(id, condition, "==", "!=");
            }
            case SITE_LOOK -> {
                pick(id + ".target", Source.SITE, target, setTarget).required().label(FormText.of("seen.site"));
                operator(id, condition, "==", "!=");
                text(id + ".value", 32, condition::getValue, value -> condition.setValue(value.trim())).required()
                        .label(FormText.of("seen.look")).hint(FormText.of("seen.look.hint"));
            }
            case DUNGEON -> {
                pick(id + ".target", Source.DUNGEON, () -> target.get().equals(DungeonAim.ANY) ? "" : target.get(),
                        value -> setTarget.accept(value.isBlank() ? DungeonAim.ANY : value))
                        .label(FormText.of("seen.dungeon")).whenEmpty(FormText.of("step.any_dungeon"))
                        .hint(FormText.of("step.dungeon.hint")).accepts(typed -> DungeonAim.parse(typed).isPresent());
                operator(id, condition, ">=", "<=", ">", "<", "==");
                amount(id, condition, 0, 1_000_000).label(FormText.of("seen.dungeon_times"));
            }
            case GEAR_LEVEL -> {
                pick(id + ".target", Source.ITEM, () -> target.get().equals(QuestTargets.ANY) ? "" : target.get(),
                        value -> setTarget.accept(value.isBlank() ? QuestTargets.ANY : value))
                        .label(FormText.of("seen.item")).hint(FormText.of("step.tag.hint"))
                        .whenEmpty(FormText.of("step.any_item"))
                        .accepts(typed -> typed.startsWith("#") && QuestTargets.isThing(typed));
                operator(id, condition, ">=", "<=", ">", "<", "==");
                amount(id, condition, 0, com.storynpcs.domain.role.smith.BlacksmithRole.MAX_LEVEL)
                        .label(FormText.of("seen.level"));
            }
            case NPC_DEFEATS, BOSS_DROPS -> {
                pick(id + ".target", Source.NPC, target, setTarget).required().label(FormText.of("seen.npc"));
                operator(id, condition, ">=", "<=", ">", "<", "==");
                amount(id, condition, 0, 1_000_000).label(FormText.of(
                        condition.getType() == DialogueCondition.Type.NPC_DEFEATS ? "seen.defeats" : "seen.drops"));
            }
            case CHECK -> {
                pick(id + ".target", Source.CHECK, target, setTarget).required().label(FormText.of("seen.check"));
                operator(id, condition, ">=", "<=", ">", "<", "==");
                amount(id, condition, -100_000, 100_000).label(FormText.of("seen.bonus"));
            }
            case LEVEL -> {
                operator(id, condition, ">=", "<=", ">", "<", "==");
                amount(id, condition, 1, com.storynpcs.domain.level.LevelRange.HIGHEST).label(FormText.of("seen.level"));
            }
            case PLAYER_LEVEL -> {
                operator(id, condition, ">=", "<=", ">", "<", "==");
                amount(id, condition, 0, 1_000_000).label(FormText.of("seen.level"));
            }
            case SCOREBOARD -> {
                text(id + ".target", 128, target, value -> setTarget.accept(value.trim()))
                        .required().label(FormText.of("seen.objective"));
                operator(id, condition, ">=", "<=", ">", "<", "==");
                amount(id, condition, Integer.MIN_VALUE, Integer.MAX_VALUE).label(FormText.of("seen.score"));
            }
        }
    }

    // ---- other mods ----

    /**
     * Adds what other mods bring to the types of a list. A kind that does not work on this server is
     * offered only where it is {@code chosen} already, with a word about it.
     */
    protected FormField withOutside(FormField types, OutsideKind.Use use, String chosen) {
        List<Option> options = new ArrayList<>(types.options());
        OutsideMod.allKinds().filter(kind -> kind.canBe(use)).forEach(kind -> {
            if (input.catalog().outside().containsKey(kind.id())) {
                options.add(new Option(kind.id(), FormText.of(kind.formText())));
            } else if (kind.id().equals(chosen)) {
                options.add(new Option(kind.id(), FormText.of("outside.missing", FormText.of(kind.formText()))));
            }
        });
        return options.size() == types.options().size() ? types : types.options(options).listed();
    }

    /** A kind of this use that works on this server. */
    protected Optional<OutsideKind> anyOutside(OutsideKind.Use use) {
        return OutsideMod.allKinds().filter(kind -> kind.canBe(use) && input.catalog().outside().containsKey(kind.id()))
                .findFirst();
    }

    /** Chosen from what the mod has; typed when it is not there to ask. */
    protected FormField outsideTarget(String id, OutsideKind kind, Supplier<String> read, Consumer<String> write) {
        FormText label = FormText.of(kind.formText() + ".target");
        List<EditorCatalog.Entry> known = input.catalog().outside(kind.id());
        if (known.isEmpty()) {
            return text(id, 128, read, value -> write.accept(value.trim())).required().label(label);
        }
        return add(id, Kind.CHOICE).listed().required().label(label).options(known.stream()
                .map(entry -> new Option(entry.id(), FormText.literal(entry.label()))).toList()).bind(read, write);
    }

    private void operator(String id, DialogueCondition condition, String... operators) {
        List<Option> options = Arrays.stream(operators)
                .map(op -> new Option(op, FormText.of("option.compare." + switch (op) {
                    case "==" -> "is";
                    case "!=" -> "is_not";
                    case ">=" -> "at_least";
                    case "<=" -> "at_most";
                    case ">" -> "more_than";
                    default -> "less_than";
                }))).toList();
        add(id + ".operator", Kind.CHOICE).label(FormText.of("seen.compare")).options(options)
                .bind(() -> condition.getOperator() == null || condition.getOperator().isBlank()
                        ? "==" : condition.getOperator().trim(), condition::setOperator);
    }

    private FormField amount(String id, DialogueCondition condition, int min, int max) {
        return amount(id + ".value", min, max, "1", condition::getValue, condition::setValue);
    }

    /** A whole number that the definition keeps as text; {@code blank} is what an empty one counts as. */
    protected FormField amount(String id, int min, int max, String blank,
                               Supplier<String> read, Consumer<String> write) {
        return add(id, Kind.NUMBER).required()
                .bind(() -> read.get() == null || read.get().isBlank() ? blank : read.get().trim(),
                        value -> write.accept(String.valueOf(number(value, min, max, true).intValue())));
    }

    // ---- values ----

    protected static BigDecimal number(String value, double min, double max, boolean whole) {
        BigDecimal number;
        try {
            // A comma is what half the world types for a decimal point.
            number = new BigDecimal(value.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new FormException(FormText.of("error.number"));
        }
        if (whole && number.stripTrailingZeros().scale() > 0) {
            throw new FormException(FormText.of("error.whole_number"));
        }
        if (number.compareTo(BigDecimal.valueOf(min)) < 0 || number.compareTo(BigDecimal.valueOf(max)) > 0) {
            throw new FormException(FormText.of("error.range", plain(min), plain(max)));
        }
        return number;
    }

    public static String plain(double value) {
        String text = BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        return text.equals("-0") ? "0" : text;
    }

    protected static NamespacedId id(String value) {
        if (value.isBlank()) return null;
        try {
            return NamespacedId.of(value.trim());
        } catch (IllegalArgumentException e) {
            throw new FormException(FormText.of("error.id"));
        }
    }

    protected static String text(NamespacedId id) { return id == null ? "" : id.toString(); }

    protected static <E extends Enum<E>> E parsed(Class<E> type, String value, E fallback) {
        for (E constant : type.getEnumConstants()) {
            if (constant.name().equalsIgnoreCase(value == null ? "" : value.trim())) return constant;
        }
        return fallback;
    }

    public static String lower(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }
}
