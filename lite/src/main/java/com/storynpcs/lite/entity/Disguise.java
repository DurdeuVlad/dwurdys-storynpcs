package com.storynpcs.lite.entity;

import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.world.entity.EntityType;

import java.util.List;

/**
 * What a client is told about an entity it could not know. The data of an entity is numbered:
 * below {@code own} both sides mean the same by a number. {@code data} comes in place of the rest,
 * and in place of whatever has one of its numbers.
 *
 * @param scale how big it is drawn; 0 when it has no such attribute
 */
public record Disguise(EntityType<?> type, int own, List<DataValue<?>> data, double scale) {
    /** Everything that is alive shares the numbers below this one. */
    public static final int ALIVE = 15;

    public boolean keeps(int number) {
        return number < own && data.stream().noneMatch(value -> value.id() == number);
    }

    /** An entity of the mod. Network threads ask too, so what they get is never changed. */
    public interface Wearer {
        Disguise disguise();
    }
}
