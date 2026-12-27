package com.storynpcs.editor.world;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.level.LevelRange;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.region.RegionRule;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/** A named part of the world. */
public final class RegionForm extends DefinitionForm<Region> {

    /** The choice for a rule that the region says nothing about. */
    private static final String AS_ELSEWHERE = "DEFAULT";
    /** What a new one reaches to each side of the author, when nothing was marked with the wand. */
    private static final int REACH = 16;
    private static final double EDGE = 29_999_984;

    private final Whereabouts here;

    public RegionForm(String json, EditorCatalog catalog, Whereabouts here) {
        super(Region.class, json, new Region(), catalog);
        this.here = here;
        if (json.isEmpty()) {
            definition.setDimension(NamespacedId.of(here.now().dimension()));
            definition.setAreas(List.of(around(here.now())));
        }
    }

    private static RegionArea around(Spot spot) {
        int x = (int) Math.floor(spot.x());
        int z = (int) Math.floor(spot.z());
        return new RegionArea(x - REACH, RegionArea.LOWEST, z - REACH, x + REACH, RegionArea.HIGHEST, z + REACH);
    }

    @Override
    public String title() { return definition.getName(); }

    @Override
    protected FormText missing() {
        return definition.isWholeDimension() || !definition.getAreas().isEmpty() ? null
                : FormText.of("world.region.error.no_area");
    }

    @Override
    protected List<FormField> rows() { return new RegionRows().build(); }

    private final class RegionRows extends Rows {
        RegionRows() { super(RegionForm.this); }

        List<FormField> build() {
            text("world.region.name", Region.MAX_NAME, definition::getName,
                    value -> definition.setName(value.trim())).required();
            hinted(text("world.region.subtitle", Region.MAX_NAME, definition::getSubtitle,
                    value -> definition.setSubtitle(value.trim())));
            color("world.region.color", definition::getColor, definition::setColor);

            hinted(header("world.region.header.where"));
            hinted(toggle("world.region.whole_dimension", definition::isWholeDimension, definition::setWholeDimension));
            pick("world.dimension", Source.DIMENSION, () -> text(definition.getDimension()),
                    value -> definition.setDimension(id(value))).required();
            if (!definition.isWholeDimension()) areas();

            hinted(header("world.region.header.levels"));
            hinted(whole("world.region.min_level", 0, LevelRange.HIGHEST, definition::getMinLevel, definition::setMinLevel));
            hinted(whole("world.region.max_level", 0, LevelRange.HIGHEST, definition::getMaxLevel, definition::setMaxLevel));

            header("world.region.header.entering");
            hinted(toggle("world.region.show_name", definition::isShowName, definition::setShowName));
            hinted(pick("world.region.music", Source.SOUND, definition::getMusic, definition::setMusic));
            hinted(toggle("world.region.discoverable", definition::isDiscoverable, definition::setDiscoverable));
            if (definition.isDiscoverable()) {
                whole("world.region.found_xp", 0, Region.MAX_FOUND_XP, definition::getFoundXp, definition::setFoundXp);
            }
            text("world.region.enter_message", Region.MAX_MESSAGE, definition::getEnterMessage, definition::setEnterMessage);
            text("world.region.leave_message", Region.MAX_MESSAGE, definition::getLeaveMessage, definition::setLeaveMessage);
            pick("world.region.enter_sound", Source.SOUND, definition::getEnterSound, definition::setEnterSound);

            hinted(header("world.region.header.closed"));
            hinted(whole("world.region.enter_level", 0, LevelRange.HIGHEST,
                    definition::getEnterLevel, definition::setEnterLevel));
            conditions("world.region.condition", definition.getEnterConditions(), Region.MAX_CONDITIONS,
                    definition::setEnterConditions);
            if (definition.isRestricted()) {
                hinted(text("world.region.closed_message", Region.MAX_MESSAGE, definition::getClosedMessage,
                        definition::setClosedMessage));
            }

            hinted(header("world.region.header.rules"));
            for (RegionRule rule : RegionRule.values()) rule(rule);

            advanced = true;
            header("world.region.header.more");
            hinted(toggle("world.region.enabled", definition::isEnabled, definition::setEnabled));
            hinted(whole("world.region.priority", -Region.MAX_PRIORITY, Region.MAX_PRIORITY,
                    definition::getPriority, definition::setPriority));
            return rows();
        }

        private void rule(RegionRule rule) {
            hinted(choice("world.region.rule." + rule.key(), List.of(AS_ELSEWHERE, "ALLOW", "DENY"), "region_rule",
                    () -> definition.decision(rule).map(Enum::name).orElse(AS_ELSEWHERE),
                    value -> definition.setRule(rule,
                            value.equals(AS_ELSEWHERE) ? null : RegionRule.Decision.valueOf(value))));
        }

        // ---- areas ----

        private void areas() {
            List<RegionArea> areas = definition.getAreas();
            for (int i = 0; i < areas.size(); i++) {
                int at = i;
                String id = "world.region.area." + i;
                RegionArea area = areas.get(i);
                corner(id + ".from", area, "world.region.from", () -> change(fewer(at)),
                        corner -> set(at, area(definition.getAreas().get(at), corner, true)), true);
                corner(id + ".to", area, "world.region.to", null,
                        corner -> set(at, area(definition.getAreas().get(at), corner, false)), false);
                toggle(id + ".whole_height", area::isWholeHeight, on -> {
                    int ground = (int) Math.floor(here.now().y());
                    RegionArea now = definition.getAreas().get(at);
                    set(at, new RegionArea(now.x1(), on ? RegionArea.LOWEST : ground - 1, now.z1(),
                            now.x2(), on ? RegionArea.HIGHEST : ground + REACH, now.z2()));
                    forget(id + ".");
                }).label(FormText.of("world.region.whole_height")).hint(FormText.of("world.region.whole_height.hint"));
            }
            if (areas.size() < Region.MAX_AREAS) {
                add("world.region.area.add", Kind.ACTION).run(() -> {
                    List<RegionArea> more = new ArrayList<>(definition.getAreas());
                    more.add(around(here.now()));
                    change(more);
                }).hint(FormText.of("world.region.area.add.hint"));
            }
        }

        private void corner(String id, RegionArea area, String label, Runnable remove, Consumer<int[]> write, boolean first) {
            FormField row = text(id, 64, () -> {
                int number = Integer.parseInt(id.substring("world.region.area.".length()).split("\\.")[0]);
                return written(definition.getAreas().get(number), first);
            }, value -> write.accept(read(value, area.isWholeHeight())));
            row.required().label(FormText.of(label)).hint(FormText.of("world.region.corner.hint"))
                    .side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> {
                        Spot spot = here.now();
                        write.accept(new int[] {(int) Math.floor(spot.x()), (int) Math.floor(spot.y()),
                                (int) Math.floor(spot.z())});
                        forget(id);
                    });
            if (remove != null) row.remove(remove);
        }

        private void set(int at, RegionArea area) {
            List<RegionArea> changed = new ArrayList<>(definition.getAreas());
            changed.set(at, area);
            definition.setAreas(changed);
        }

        private List<RegionArea> fewer(int without) {
            List<RegionArea> fewer = new ArrayList<>(definition.getAreas());
            fewer.remove(without);
            return fewer;
        }

        private void change(List<RegionArea> areas) {
            definition.setAreas(areas);
            forget("world.region.area.");
        }
    }

    /** Without a height for an area from bottom to top. */
    private static String written(RegionArea area, boolean first) {
        int x = first ? area.x1() : area.x2();
        int y = first ? area.y1() : area.y2();
        int z = first ? area.z1() : area.z2();
        return area.isWholeHeight() ? x + " " + z : x + " " + y + " " + z;
    }

    private static int[] read(String value, boolean wholeHeight) {
        String[] parts = value.trim().split("[\\s,;]+");
        boolean right = parts.length == 3 || wholeHeight && parts.length == 2;
        for (String part : parts) right &= part.matches("-?\\d{1,8}");
        if (!right) throw new FormException(FormText.of(wholeHeight ? "world.region.error.corner_flat" : "world.error.place"));
        IntFunction<Integer> number = at -> (int) Math.max(-EDGE, Math.min(EDGE, Long.parseLong(parts[at])));
        return parts.length == 2 ? new int[] {number.apply(0), 0, number.apply(1)}
                : new int[] {number.apply(0), Math.max(RegionArea.LOWEST, Math.min(RegionArea.HIGHEST, number.apply(1))), number.apply(2)};
    }

    private static RegionArea area(RegionArea before, int[] corner, boolean first) {
        boolean whole = before.isWholeHeight();
        return first ? new RegionArea(corner[0], whole ? before.y1() : corner[1], corner[2],
                before.x2(), before.y2(), before.z2())
                : new RegionArea(before.x1(), before.y1(), before.z1(),
                corner[0], whole ? before.y2() : corner[1], corner[2]);
    }
}
