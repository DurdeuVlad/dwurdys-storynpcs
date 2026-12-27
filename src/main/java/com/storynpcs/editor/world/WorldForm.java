package com.storynpcs.editor.world;

import com.storynpcs.creator.scene.CameraPath;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.RowBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The editor of one entry of the StoryNPCs screen, without its screen: one page of rows. */
public abstract class WorldForm extends FormInput {

    /** Where the author stands right now. */
    public interface Whereabouts {
        double EYES = 1.62;

        Spot now();

        /** Where the eyes of the author are, and where they look. */
        default CameraPath.Pose view() {
            Spot spot = now();
            return new CameraPath.Pose(spot.x(), spot.y() + EYES, spot.z(), spot.yaw(), 0);
        }

        /** The block that the author looks at, as {@code dimension@x,y,z}; empty when there is none. */
        default String block() { return ""; }
    }

    /** What keeps the form from being saved; without a field it is not about one row. */
    public record Problem(FormField field, FormText text) {}

    private final EditorCatalog catalog;

    protected WorldForm(EditorCatalog catalog) { this.catalog = catalog == null ? EditorCatalog.EMPTY : catalog; }

    public EditorCatalog catalog() { return catalog; }

    /** What the window is called; empty while there is no name yet. */
    public abstract String title();

    /** All of it, to tell whether something changed. Never holds the id, which the server gives. */
    public abstract String toJson();

    /** What to send for saving when the server has {@code saved}. */
    public String submission(String saved) { return toJson(); }

    protected abstract List<FormField> rows();

    /** The rows for the entry as it is now. */
    public final List<FormField> fields(boolean all) {
        return all ? rows() : rows().stream().filter(row -> !row.isAdvanced()).toList();
    }

    /** What is missing beside the rows, or null. */
    protected FormText missing() { return null; }

    public final List<Problem> problems() {
        List<Problem> found = new ArrayList<>();
        if (missing() != null) found.add(new Problem(null, missing()));
        for (FormField field : rows()) {
            FormText error = problemOf(field);
            if (error != null) found.add(new Problem(field, error));
        }
        return found;
    }

    /** The name of something the world knows, or the readable end of its id. */
    protected static String nameOf(WorldForm form, FormField.Source source, NamespacedId id) {
        return form.catalog().labelOf(source, id.toString()).orElse(id.getPath());
    }

    /** Rows that several of these forms share. */
    protected abstract static class Rows extends RowBuilder {

        private static final double WORLD_EDGE = 29_999_984;
        private final WorldForm form;

        protected Rows(WorldForm form) {
            super(form);
            this.form = form;
        }

        /** Three numbers in one row, and a button that takes the place where the author stands. */
        protected void place(String id, Supplier<Spot> read, Consumer<Spot> write, Whereabouts here) {
            text(id, 64, () -> written(read.get()), value -> write.accept(parsePlace(value, read.get())))
                    .required().hint(FormText.of("world.place.hint"))
                    .side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> {
                        write.accept(here.now());
                        form.forget(id);
                    });
        }

        private static String written(Spot spot) {
            return spot == null ? "" : plain(spot.x()) + " " + plain(spot.y()) + " " + plain(spot.z());
        }

        protected static Spot parsePlace(String value, Spot before) {
            String[] parts = value.trim().split("[\\s,;]+");
            if (parts.length != 3) throw new FormField.FormException(FormText.of("world.error.place"));
            for (String part : parts) {
                if (!part.matches("-?\\d+(\\.\\d*)?")) throw new FormField.FormException(FormText.of("world.error.place"));
            }
            return new Spot(before == null ? "minecraft:overworld" : before.dimension(),
                    number(parts[0], -WORLD_EDGE, WORLD_EDGE, false).doubleValue(),
                    number(parts[1], -2032, 2031, false).doubleValue(),
                    number(parts[2], -WORLD_EDGE, WORLD_EDGE, false).doubleValue(),
                    before == null ? 0 : before.yaw());
        }

    }
}
