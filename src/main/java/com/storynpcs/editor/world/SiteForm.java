package com.storynpcs.editor.world;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.site.Look;
import com.storynpcs.domain.site.Site;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** A place that looks different to different players. */
public final class SiteForm extends LinesForm<Site> {

    private static final String LOOK = "world.site.look";
    /** What a new one reaches to each side of the author, when nothing was marked with the wand. */
    private static final int REACH = 12;
    private static final int DEPTH = 4;
    private static final int HEIGHT = 20;

    private final Whereabouts here;
    /** Looks without blocks and without conditions elsewhere: their word can still follow their name. */
    private final Set<Look> fresh = Collections.newSetFromMap(new IdentityHashMap<>());

    public SiteForm(String json, EditorCatalog catalog, Whereabouts here) {
        super(Site.class, json, new Site(), catalog);
        this.here = here;
        if (json.isEmpty()) {
            Spot spot = here.now();
            int x = (int) Math.floor(spot.x()), y = (int) Math.floor(spot.y()), z = (int) Math.floor(spot.z());
            definition.setDimension(NamespacedId.of(spot.dimension()));
            definition.setArea(new RegionArea(x - REACH, y - DEPTH, z - REACH, x + REACH, y + HEIGHT, z + REACH));
        }
    }

    @Override
    public String title() { return definition.getName(); }

    @Override
    protected FormText missing() {
        for (Look look : definition.getLooks()) {
            if (!Look.isKey(look.getKey())) return FormText.of("world.site.error.key");
            if (definition.getLooks().stream().filter(one -> one.getKey().equals(look.getKey())).count() > 1) {
                return FormText.of("world.site.error.twice", look.getKey());
            }
        }
        if (definition.getArea() == null) return FormText.of("world.region.error.no_area");
        RegionArea area = definition.getArea();
        boolean isLong = Math.max(area.x2() - area.x1(), Math.max(area.y2() - area.y1(), area.z2() - area.z1())) >= Site.MAX_SIDE;
        return isLong || definition.blocks() > Site.MAX_BLOCKS
                ? FormText.of("world.site.error.large", definition.blocks(), Site.MAX_BLOCKS, Site.MAX_SIDE) : null;
    }

    @Override
    protected List<FormField> rows() { return new SiteRows().build(); }

    /** A word for conditions and commands, made of a name. */
    static String keyOf(String name) {
        String key = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).toLowerCase(Locale.ROOT)
                .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        return key.length() > 32 ? key.substring(0, 32) : key;
    }

    private final class SiteRows extends LineRows {

        List<FormField> build() {
            text("world.site.name", Site.MAX_NAME, definition::getName, value -> definition.setName(value.trim())).required();

            hinted(header("world.site.header.looks"));
            note("world.site.world_note");
            List<Look> looks = definition.getLooks();
            for (int i = 0; i < looks.size(); i++) {
                int at = i;
                Look look = looks.get(i);
                entry(LOOK + "." + i, look, line(look), () -> {
                    definition.setLooks(without(definition.getLooks(), at));
                    forget(LOOK + ".");
                });
                if (isOpen(look)) look(LOOK + "." + i, look, at);
            }
            if (looks.size() < Site.MAX_LOOKS) {
                hinted(add(LOOK + ".add", Kind.ACTION)).run(() -> {
                    int number = 1;
                    while (definition.look("look_" + number).isPresent()) number++;
                    Look added = new Look("look_" + number, "");
                    fresh.add(added);
                    definition.setLooks(with(definition.getLooks(), added));
                    openOnly(added);
                });
            }

            hinted(header("world.site.header.where"));
            pick("world.dimension", Source.DIMENSION, () -> text(definition.getDimension()),
                    value -> definition.setDimension(id(value))).required();
            corner("world.site.from", true);
            corner("world.site.to", false);

            header("world.site.header.change");
            hinted(toggle("world.site.follow_leader", definition::isFollowLeader, definition::setFollowLeader));
            hinted(toggle("world.site.fade", definition::isFade, definition::setFade));
            advanced = true;
            hinted(toggle("world.site.enabled", definition::isEnabled, definition::setEnabled));
            return rows();
        }

        private FormText line(Look look) {
            return FormText.of(LOOK + (look.getConditions().isEmpty() ? ".line.given" : ".line"),
                    FormText.literal(look.getShownName()), look.getConditions().size());
        }

        private void look(String id, Look look, int at) {
            named(text(id + ".name", Look.MAX_NAME, look::getName, value -> {
                look.setName(value.trim());
                String key = keyOf(value);
                if (!fresh.contains(look) || !Look.isKey(key)) return;
                if (definition.getLooks().stream().anyMatch(one -> one != look && one.getKey().equals(key))) return;
                look.setKey(key);
                forget(id + ".key");
            }), LOOK + ".name");
            named(text(id + ".key", 32, look::getKey, value -> {
                if (!Look.isKey(value.trim())) throw new FormException(FormText.of("world.site.error.key"));
                look.setKey(value);
                fresh.remove(look);
            }).required(), LOOK + ".key");
            titled(header(id + ".who"), LOOK + ".who").hint(FormText.of(LOOK + ".who.hint"));
            conditions(id + ".condition", look.getConditions(), Look.MAX_CONDITIONS, look::setConditions);
            named(text(id + ".message", Look.MAX_MESSAGE, look::getMessage, look::setMessage), LOOK + ".message");
            named(pick(id + ".sound", Source.SOUND, look::getSound, look::setSound), LOOK + ".sound");
            if (at > 0) {
                named(add(id + ".earlier", Kind.ACTION), LOOK + ".earlier").run(() -> {
                    List<Look> order = new java.util.ArrayList<>(definition.getLooks());
                    Collections.swap(order, at, at - 1);
                    definition.setLooks(order);
                    forget(LOOK + ".");
                });
            }
        }

        private void corner(String id, boolean first) {
            text(id, 64, () -> AreaCorners.written(definition.getArea(), first),
                    value -> move(AreaCorners.read(value, false), first)).required().hint(FormText.of("world.site.corner.hint"))
                    .side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> {
                        Spot spot = here.now();
                        move(new int[] {(int) Math.floor(spot.x()), (int) Math.floor(spot.y()), (int) Math.floor(spot.z())}, first);
                        forget(id);
                    });
        }

        private void move(int[] corner, boolean first) {
            definition.setArea(AreaCorners.moved(definition.getArea(), corner, first));
        }
    }
}
