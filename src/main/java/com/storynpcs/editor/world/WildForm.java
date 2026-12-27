package com.storynpcs.editor.world;

import com.storynpcs.creator.spawn.NaturalSpawnRule;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.FormField.Source;

import java.util.List;

/** An NPC that turns up around players by itself, like an animal or a monster. */
public final class WildForm extends DefinitionForm<NaturalSpawnRule> {

    public WildForm(String json, EditorCatalog catalog, Whereabouts here) {
        super(NaturalSpawnRule.class, json, new NaturalSpawnRule(), catalog);
        if (json.isEmpty()) definition.setDimensionId(NamespacedId.of(here.now().dimension()));
    }

    @Override
    public String title() {
        return definition.getTemplateId() == null ? "" : nameOf(this, Source.SPAWNABLE, definition.getTemplateId());
    }

    @Override
    protected List<FormField> rows() { return new WildRows().build(); }

    private final class WildRows extends Rows {
        WildRows() { super(WildForm.this); }

        List<FormField> build() {
            pick("world.wild.npc", Source.SPAWNABLE, () -> text(definition.getTemplateId()),
                    value -> definition.setTemplateId(id(value))).required();
            hinted(pick("world.wild.dimension", Source.DIMENSION, () -> text(definition.getDimensionId()),
                    value -> definition.setDimensionId(id(value))))
                    .whenEmpty(FormText.of("world.wild.dimension.empty"));
            hinted(pick("world.wild.biome", Source.BIOME, () -> text(definition.getBiomeId()),
                    value -> definition.setBiomeId(id(value))))
                    .whenEmpty(FormText.of("world.wild.biome.empty"));
            hinted(pick("world.wild.region", Source.REGION, () -> text(definition.getRegionId()),
                    value -> definition.setRegionId(id(value))))
                    .whenEmpty(FormText.of("world.wild.region.empty"));
            hinted(whole("world.wild.weight", 0, 1000, definition::getWeight, definition::setWeight));
            hinted(whole("world.wild.max", 1, 128, definition::getMaxPerDimension, definition::setMaxPerDimension));
            hinted(toggle("world.enabled", definition::isEnabled, definition::setEnabled));
            advanced = true;
            hinted(decimal("world.wild.distance", 0, 256, definition::getMinPlayerDistanceBlocks,
                    definition::setMinPlayerDistanceBlocks)).unit("blocks");
            return rows();
        }
    }
}
