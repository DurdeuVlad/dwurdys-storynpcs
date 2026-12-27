package com.storynpcs.editor.world;

import com.storynpcs.domain.title.Title;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;

import java.util.List;

/** Something that players can earn and wear above their name. */
public final class TitleForm extends DefinitionForm<Title> {

    public TitleForm(String json, EditorCatalog catalog) {
        super(Title.class, json, new Title(), catalog);
    }

    @Override
    public String title() { return definition.getName(); }

    @Override
    protected List<FormField> rows() { return new TitleRows().build(); }

    private final class TitleRows extends Rows {
        TitleRows() { super(TitleForm.this); }

        List<FormField> build() {
            text("world.title.name", Title.MAX_NAME, definition::getName,
                    value -> definition.setName(value.trim())).required();
            color("world.title.color", definition::getColor, definition::setColor);
            hinted(text("world.title.about", Title.MAX_ABOUT, definition::getAbout, definition::setAbout));
            hinted(toggle("world.title.hidden", definition::isHidden, definition::setHidden));

            hinted(header("world.title.header.earned"));
            conditions("world.title.condition", definition.getConditions(), Title.MAX_CONDITIONS,
                    definition::setConditions);
            if (!definition.getConditions().isEmpty()) {
                hinted(toggle("world.title.keep", definition::isKeep, definition::setKeep));
            }

            advanced = true;
            header("world.title.header.more");
            hinted(toggle("world.title.enabled", definition::isEnabled, definition::setEnabled));
            return rows();
        }
    }
}
