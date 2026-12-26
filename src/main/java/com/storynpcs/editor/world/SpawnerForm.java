package com.storynpcs.editor.world;

import com.storynpcs.creator.template.SpawnerRule;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Source;

import java.util.List;

/** A spot where the same NPC keeps coming back. */
public final class SpawnerForm extends DefinitionForm<SpawnerRule> {

    private final Whereabouts here;

    public SpawnerForm(String json, EditorCatalog catalog, Whereabouts here) {
        super(SpawnerRule.class, json, new SpawnerRule(), catalog);
        this.here = here;
        if (json.isEmpty()) moveTo(here.now());
    }

    private void moveTo(Spot spot) {
        definition.setDimension(spot.dimension());
        definition.setAnchorX((int) Math.floor(spot.x()));
        definition.setAnchorY((int) Math.floor(spot.y()));
        definition.setAnchorZ((int) Math.floor(spot.z()));
    }

    @Override
    public String title() {
        return definition.getTemplateId() == null ? "" : nameOf(this, Source.SPAWNABLE, definition.getTemplateId());
    }

    @Override
    protected List<FormField> rows() { return new SpawnerRows().build(); }

    private final class SpawnerRows extends Rows {
        SpawnerRows() { super(SpawnerForm.this); }

        List<FormField> build() {
            pick("world.spawner.npc", Source.SPAWNABLE, () -> text(definition.getTemplateId()),
                    value -> definition.setTemplateId(id(value))).required();
            place("world.place", () -> !definition.isAnchored() ? null : new Spot(definition.getDimension(),
                    definition.getAnchorX(), definition.getAnchorY(), definition.getAnchorZ(), 0),
                    SpawnerForm.this::moveTo, here);
            hinted(whole("world.spawner.quota", 1, 64, definition::getQuota, definition::setQuota));
            hinted(seconds("world.spawner.every", 20, 1_200_000,
                    definition::getSpawnIntervalTicks, definition::setSpawnIntervalTicks));
            hinted(decimal("world.spawner.radius", 1, 64,
                    definition::getPlacementRadiusBlocks, definition::setPlacementRadiusBlocks)).unit("blocks");
            hinted(toggle("world.enabled", definition::isEnabled, definition::setEnabled));
            advanced = true;
            pick("world.dimension", Source.DIMENSION, definition::getDimension,
                    value -> definition.setDimension(id(value) == null ? null : id(value).toString())).required();
            hinted(toggle("world.spawner.respawn", definition::isRespawnOnDeath, definition::setRespawnOnDeath));
            hinted(toggle("world.spawner.cleanup",
                    definition::isCleanupOnChunkUnload, definition::setCleanupOnChunkUnload));
            return rows();
        }
    }
}
