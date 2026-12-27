package com.storynpcs.dungeon;

import com.storynpcs.domain.schematic.Schematic;

/**
 * What a dungeon is built of.
 *
 * @param entities animals, monsters, pictures and whatever else stands around, as {@code WorldCopy} writes it
 */
public record Building(Schematic blocks, byte[] entities) {}
