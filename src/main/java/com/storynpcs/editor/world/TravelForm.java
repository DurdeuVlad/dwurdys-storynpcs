package com.storynpcs.editor.world;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.transport.TransportLocation;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;

import java.util.List;

/** A place that NPCs bring players to. */
public final class TravelForm extends DefinitionForm<TransportLocation> {

    private static final int MAX_FEE = 1_000_000;
    private static final int MAX_CONDITIONS = 16;

    private final Whereabouts here;

    public TravelForm(String json, EditorCatalog catalog, Whereabouts here) {
        super(TransportLocation.class, json, new TransportLocation(), catalog);
        this.here = here;
        if (json.isEmpty()) moveTo(here.now());
    }

    private void moveTo(Spot spot) {
        definition.setDimensionId(NamespacedId.of(spot.dimension()));
        definition.setX(spot.x());
        definition.setY(spot.y());
        definition.setZ(spot.z());
        definition.setYaw(spot.yaw());
    }

    @Override
    public String title() { return definition.getName() == null ? "" : definition.getName(); }

    @Override
    protected List<FormField> rows() { return new TravelRows().build(); }

    private final class TravelRows extends Rows {
        TravelRows() { super(TravelForm.this); }

        List<FormField> build() {
            text("world.travel.name", 64, definition::getName, value -> definition.setName(value.trim())).required();
            place("world.place", () -> new Spot(text(definition.getDimensionId()), definition.getX(), definition.getY(),
                    definition.getZ(), definition.getYaw()), TravelForm.this::moveTo, here);
            choice("world.travel.open", List.of("start", "found"), "travel_open",
                    () -> definition.isLockedUntilFound() ? "found" : "start",
                    value -> definition.setLockedUntilFound(value.equals("found")))
                    .hint(FormText.of("world.travel.open.hint"));
            hinted(whole("world.travel.fee", 0, MAX_FEE, definition::getFee, definition::setFee));
            item("world.travel.fee_item", definition::getFeeItem, definition::setFeeItem).required();
            advanced = true;
            pick("world.dimension", Source.DIMENSION, () -> text(definition.getDimensionId()),
                    value -> definition.setDimensionId(id(value))).required();
            hinted(whole("world.travel.yaw", -180, 180, () -> Math.round(wrapped(definition.getYaw())),
                    value -> definition.setYaw(value)));
            hinted(toggle("world.travel.visible", definition::isVisibleWhenLocked, definition::setVisibleWhenLocked));
            hinted(header("world.travel.header.conditions"));
            conditions("world.travel.condition", definition.getUnlockConditions(), MAX_CONDITIONS,
                    definition::setUnlockConditions);
            return rows();
        }

        private static float wrapped(float degrees) {
            float turned = degrees % 360;
            return turned > 180 ? turned - 360 : turned < -180 ? turned + 360 : turned;
        }
    }
}
