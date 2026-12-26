package com.storynpcs.zone;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * A zone that stands in this world, as it is written down in {@code storynpcs/zones/<name>.json}.
 *
 * @param name     what it is called in this world
 * @param zone     the name of the file it came from
 * @param phase    BUILDING and LEAVING are left over when the server stops in the middle of it
 * @param x        the corner with the lowest coordinates, also {@code y} and {@code z}
 * @param width    from west to east before turning, {@code length} from north to south
 * @param arrival  where people come in, in the world
 * @param files    the definitions and skins it brought along, below {@code storynpcs/definitions}
 * @param npcs     the NPCs it brought along
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PlacedZone(
        @JsonProperty int formatVersion,
        @JsonProperty(required = true) String name,
        @JsonProperty String zone,
        @JsonProperty String title,
        @JsonProperty(required = true) Phase phase,
        @JsonProperty(required = true) String dimension,
        @JsonProperty int x, @JsonProperty int y, @JsonProperty int z,
        @JsonProperty int turns,
        @JsonProperty int width, @JsonProperty int height, @JsonProperty int length,
        @JsonProperty int blend,
        @JsonProperty ZoneManifest.Spot arrival,
        @JsonProperty List<String> files,
        @JsonProperty List<NamespacedId> npcs) {

    public static final int FORMAT_VERSION = 1;

    public enum Phase { BUILDING, STANDING, LEAVING }

    public PlacedZone {
        files = files == null ? List.of() : List.copyOf(files);
        npcs = npcs == null ? List.of() : List.copyOf(npcs);
    }

    public ZoneFrame frame() { return new ZoneFrame(new BlockPos(x, y, z), turns, width, height, length); }

    PlacedZone in(Phase next) {
        return new PlacedZone(formatVersion, name, zone, title, next, dimension, x, y, z, turns, width, height, length,
                blend, arrival, files, npcs);
    }

    /** NPCs, animals and pictures of the zone have this tag. */
    public String tag() { return "storynpcs_zone." + name; }

    public String shownName() { return title == null || title.isEmpty() ? name : title; }
}
