package com.storynpcs.lite.editor;

import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Rows for the editors that have a screen of their own in the mod instead of a form. */
final class Fields {
    /** Only keeps what was typed; the rows know where it goes. */
    static final class Input extends FormInput {
        /** Its rows look into the lists by themselves, see {@link Lists}. */
        @Override public EditorCatalog catalog() { return EditorCatalog.EMPTY; }

        /** Whether every row can be saved as it is. */
        boolean isClean(List<FormField> rows) { return rows.stream().allMatch(row -> problemOf(row) == null); }
    }

    private final List<FormField> rows = new ArrayList<>();
    private final String texts;

    /** @param texts what the text keys of the labels begin with */
    Fields(String texts) { this.texts = texts; }

    List<FormField> rows() { return rows; }

    static FormText key(String key, Object... args) { return new FormText(key, null, List.of(args)); }

    private FormField add(String name, Kind kind) {
        FormField row = new FormField(name, kind, key(texts + name));
        rows.add(row);
        return row;
    }

    FormField text(String name, int longest, Supplier<String> read, Consumer<String> write) {
        return add(name, Kind.TEXT).maxLength(longest).bind(orEmpty(read), write);
    }

    FormField paragraph(String name, int longest, Supplier<String> read, Consumer<String> write) {
        return add(name, Kind.PARAGRAPH).maxLength(longest).bind(orEmpty(read), write);
    }

    private static Supplier<String> orEmpty(Supplier<String> read) {
        return () -> read.get() == null ? "" : read.get();
    }

    FormField whole(String name, int min, int max, IntSupplier read, IntConsumer write) {
        return add(name, Kind.NUMBER).maxLength(9).bind(() -> String.valueOf(read.getAsInt()), typed -> {
            if (!typed.trim().matches("-?\\d{1,8}")) throw new FormField.FormException(FormText.of("error.whole_number"));
            int value = Integer.parseInt(typed.trim());
            if (value < min || value > max) throw new FormField.FormException(FormText.of("error.range", min, max));
            write.accept(value);
        });
    }

    FormField toggle(String name, Supplier<Boolean> read, Consumer<Boolean> write) {
        return add(name, Kind.TOGGLE).bind(() -> String.valueOf(read.get()), value -> write.accept(Boolean.parseBoolean(value)));
    }

    FormField choice(String name, List<String> values, Function<String, FormText> label, Supplier<String> read, Consumer<String> write) {
        return add(name, Kind.CHOICE).options(values.stream().map(value -> new FormField.Option(value, label.apply(value))).toList())
                .bind(read, write);
    }

    static <E extends Enum<E>> List<String> names(E[] values) { return Arrays.stream(values).map(Enum::name).toList(); }

    FormField pick(String name, FormField.Source source, Supplier<String> read, Consumer<String> write) {
        return add(name, Kind.PICK).source(source).bind(orEmpty(read), write);
    }

    FormField button(String name, FormText label, Runnable run) {
        FormField row = new FormField(name, Kind.ACTION, label).run(run);
        rows.add(row);
        return row;
    }

    void note(FormText text) { rows.add(new FormField("note" + rows.size(), Kind.NOTE, text)); }
}
