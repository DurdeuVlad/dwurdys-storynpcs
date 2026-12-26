package com.storynpcs.zone;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

import java.util.List;

/**
 * What {@code zone.yaml} says about a zone. Positions count from the corner of the zone with the
 * lowest coordinates.
 *
 * @param ground  the layer of the blocks file that is level with the land around the zone
 * @param blend   blocks around the zone in which the land is made to meet it; 0 leaves the land alone
 * @param arrival where people come in, and which way they look
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ZoneManifest(
        @JsonProperty int formatVersion,
        @JsonProperty String title,
        @JsonProperty String description,
        @JsonProperty String author,
        @JsonProperty int ground,
        @JsonProperty int blend,
        @JsonProperty Spot arrival,
        @JsonProperty List<Person> people) {

    public static final int FORMAT_VERSION = 1;
    public static final int MAX_BLEND = 32;
    public static final int MAX_PEOPLE = 512;

    /** A place to stand and a direction to look in, as the game counts it: 0 is south, 90 is west. */
    public record Spot(@JsonProperty double x, @JsonProperty double y, @JsonProperty double z,
                       @JsonProperty float yaw) {}

    /** One NPC of the zone. The same NPC can stand in several places. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Person(@JsonProperty(required = true) NamespacedId npc, @JsonProperty double x,
                         @JsonProperty double y, @JsonProperty double z, @JsonProperty float yaw) {}

    public ZoneManifest {
        title = title == null ? "" : title.trim();
        description = description == null ? "" : description.trim();
        author = author == null ? "" : author.trim();
        people = people == null ? List.of() : List.copyOf(people);
        if (formatVersion < 1) throw new IllegalArgumentException("formatVersion is missing");
        if (formatVersion > FORMAT_VERSION) {
            throw new IllegalArgumentException("the zone was made with a newer version of StoryNPCs");
        }
        if (arrival == null) throw new IllegalArgumentException("arrival is missing");
        if (ground < 0) throw new IllegalArgumentException("ground cannot be negative");
        if (blend < 0 || blend > MAX_BLEND) {
            throw new IllegalArgumentException("blend must be from 0 to " + MAX_BLEND);
        }
        if (people.size() > MAX_PEOPLE) {
            throw new IllegalArgumentException("a zone can hold at most " + MAX_PEOPLE + " NPCs");
        }
    }
}
