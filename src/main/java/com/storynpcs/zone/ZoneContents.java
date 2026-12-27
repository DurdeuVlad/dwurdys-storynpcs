package com.storynpcs.zone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicParseException;
import com.storynpcs.domain.schematic.SchematicReader;
import com.storynpcs.domain.schematic.SchematicWriter;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.domain.schematic.BuildPlan;
import com.storynpcs.dungeon.DungeonBuildings;
import com.storynpcs.runtime.site.SiteFiles;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * What a zone brings along besides its plain blocks, ready to be renamed and moved.
 *
 * @param buildings those of its dungeons
 * @param looks     the blocks of its sites
 */
public record ZoneContents(List<Definition> definitions, Map<NamespacedId, byte[]> skins, Map<BuildingFile, byte[]> buildings,
                           Map<LookFile, byte[]> looks,
                           List<ZoneManifest.Person> people, List<Schematic.BlockEntityRecord> blockEntities) {

    /** @param ending which of its two files, see {@link DungeonBuildings} */
    public record BuildingFile(NamespacedId dungeon, String ending) {}

    public record LookFile(NamespacedId site, String look) {}

    /** @param type the folder it belongs to, such as npcs */
    public record Definition(String type, NamespacedId id, String text) {}

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SETTINGS = "Settings";
    private static final String PLACE = "place:";

    static ZoneContents of(ZoneFile zone) throws IOException {
        List<Definition> definitions = new ArrayList<>();
        Map<NamespacedId, byte[]> skins = new TreeMap<>();
        Map<BuildingFile, byte[]> buildings = new LinkedHashMap<>();
        Map<LookFile, byte[]> looks = new LinkedHashMap<>();
        for (var file : zone.files().entrySet()) {
            String path = file.getKey();
            try {
                if (path.startsWith(ZoneFile.SKINS)) {
                    skins.put(idOf(path.substring(ZoneFile.SKINS.length(), path.length() - ".png".length())), file.getValue());
                    continue;
                }
                if (ZoneFile.Parts.isBuilding(path)) {
                    String ending = path.substring(path.lastIndexOf('.'));
                    if (ending.equals(DungeonBuildings.BLOCKS)) SchematicReader.read(path, file.getValue());
                    buildings.put(new BuildingFile(idOf(path.substring(ZoneFile.DUNGEONS.length(),
                            path.length() - ending.length())), ending), file.getValue());
                    continue;
                }
                if (ZoneFile.Parts.isLook(path)) {
                    SchematicReader.read(path, file.getValue());
                    int name = path.lastIndexOf('/');
                    looks.put(new LookFile(idOf(path.substring(ZoneFile.SITES.length(), name)),
                            path.substring(name + 1, path.length() - SiteFiles.ENDING.length())), file.getValue());
                    continue;
                }
                int slash = path.indexOf('/', ZoneFile.DEFINITIONS.length());
                if (slash < 0) throw new IOException("it has to be in a folder such as definitions/npcs");
                String text = new String(file.getValue(), StandardCharsets.UTF_8);
                JsonNode id = YAML.readTree(text).path("id");
                if (!id.isTextual()) throw new IOException("it has no id");
                definitions.add(new Definition(path.substring(ZoneFile.DEFINITIONS.length(), slash),
                        NamespacedId.of(id.asText()), text));
            } catch (IOException | IllegalArgumentException | SchematicParseException e) {
                throw new IOException(path + ": " + ZoneFile.firstLine(e), e);
            }
        }
        return new ZoneContents(List.copyOf(definitions), skins, buildings, looks, zone.manifest().people(), zone.blocks().blockEntities());
    }

    /** What the dungeons are built of. */
    Stream<Schematic> buildingBlocks() {
        return buildings.entrySet().stream().filter(file -> file.getKey().ending().equals(DungeonBuildings.BLOCKS)).map(file -> {
            try {
                return SchematicReader.read(file.getKey().dungeon().toString(), file.getValue());
            } catch (SchematicParseException e) {
                throw new IllegalStateException(e); // it was read once before
            }
        });
    }

    /** A file is in the folder of its namespace. */
    private static NamespacedId idOf(String name) {
        int slash = name.indexOf('/');
        return slash < 0 ? NamespacedId.of(NamespacedId.DEFAULT_NAMESPACE, name)
                : NamespacedId.of(name.substring(0, slash), name.substring(slash + 1));
    }

    /**
     * A copy of its own, so that changing its NPCs and quests leaves those of the first one alone.
     *
     * @param namespace what everything that the zone brings along belongs to from now on
     */
    ZoneContents renamed(String namespace) throws IOException {
        Map<String, String> names = new HashMap<>();
        Set<String> taken = new HashSet<>();
        definitions.forEach(one -> names.computeIfAbsent(one.id().toString(), id -> newName(namespace, one.id(), taken)));
        skins.keySet().forEach(one -> names.computeIfAbsent(one.toString(), id -> newName(namespace, one, taken)));
        for (var entity : blockEntities) {
            String place = placeName(entity);
            if (place != null) names.put(PLACE + place, PLACE + namespace + "_" + place);
        }
        List<Definition> newDefinitions = definitions.stream().map(one -> new Definition(one.type(),
                NamespacedId.of(names.get(one.id().toString())), ZoneTexts.rename(one.text(), names))).toList();
        Map<NamespacedId, byte[]> newSkins = new TreeMap<>();
        skins.forEach((id, picture) -> newSkins.put(NamespacedId.of(names.get(id.toString())), picture));
        List<ZoneManifest.Person> newPeople = people.stream().map(one -> new ZoneManifest.Person(
                NamespacedId.of(names.getOrDefault(one.npc().toString(), one.npc().toString())),
                one.x(), one.y(), one.z(), one.yaw())).toList();
        List<Schematic.BlockEntityRecord> newEntities = blockEntities.stream().map(one -> {
            CompoundTag data = (CompoundTag) renamed(one.data(), names);
            String place = placeName(one);
            if (place != null) {
                changeSettings(data, settings -> settings.put("name",
                        names.get(PLACE + place).substring(PLACE.length())));
            }
            return new Schematic.BlockEntityRecord(one.x(), one.y(), one.z(), one.id(), data);
        }).toList();
        Map<BuildingFile, byte[]> newBuildings = new LinkedHashMap<>();
        for (var file : buildings.entrySet()) {
            BuildingFile old = file.getKey();
            NamespacedId dungeon = NamespacedId.of(names.getOrDefault(old.dungeon().toString(), newName(namespace, old.dungeon(), taken)));
            newBuildings.put(new BuildingFile(dungeon, old.ending()),
                    old.ending().equals(DungeonBuildings.BLOCKS) ? renamedBlocks(file.getValue(), names)
                            : WorldCopy.currentEntities(file.getValue(), versionOf(old.dungeon())));
        }
        Map<LookFile, byte[]> newLooks = new LinkedHashMap<>();
        for (var file : looks.entrySet()) {
            LookFile old = file.getKey();
            newLooks.put(new LookFile(NamespacedId.of(names.getOrDefault(old.site().toString(), newName(namespace, old.site(), taken))),
                    old.look()), renamedBlocks(file.getValue(), names));
        }
        return new ZoneContents(newDefinitions, newSkins, newBuildings, newLooks, newPeople, newEntities);
    }

    private int versionOf(NamespacedId dungeon) throws IOException {
        byte[] blocks = buildings.get(new BuildingFile(dungeon, DungeonBuildings.BLOCKS));
        try {
            return blocks == null ? 0 : SchematicReader.read(dungeon.toString(), blocks).dataVersion();
        } catch (SchematicParseException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /** The building of a dungeon, whose blocks can name an NPC or a quest as those of the zone do. */
    private static byte[] renamedBlocks(byte[] file, Map<String, String> names) throws IOException {
        try {
            Schematic blocks = SchematicReader.read("dungeon", file);
            if (blocks.blockEntities().isEmpty()) return file;
            return SchematicWriter.toBytes(new Schematic(blocks.name(), blocks.width(), blocks.height(), blocks.length(),
                    blocks.palette(), blocks.blocks(), blocks.blockEntities().stream().map(one ->
                            new Schematic.BlockEntityRecord(one.x(), one.y(), one.z(), one.id(),
                                    (CompoundTag) renamed(one.data(), names))).toList(), blocks.diagnostics()),
                    SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        } catch (SchematicParseException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private static String newName(String namespace, NamespacedId old, Set<String> taken) {
        String name = namespace + ":" + old.getPath();
        if (!taken.add(name)) {
            name = namespace + ":" + old.getNamespace() + "_" + old.getPath();
            taken.add(name);
        }
        return name;
    }

    private static Tag renamed(Tag tag, Map<String, String> names) {
        if (tag instanceof CompoundTag compound) {
            CompoundTag copy = new CompoundTag();
            for (String key : compound.getAllKeys()) copy.put(key, renamed(compound.get(key), names));
            return copy;
        }
        if (tag instanceof ListTag list) {
            ListTag copy = new ListTag();
            for (Tag one : list) copy.add(renamed(one, names));
            return copy;
        }
        return tag instanceof StringTag text ? StringTag.valueOf(ZoneTexts.rename(text.getAsString(), names)) : tag.copy();
    }

    /** The name of a Quest Location block that a quest can ask for in one word; null for anything else. */
    private static String placeName(Schematic.BlockEntityRecord entity) {
        if (!isStoryBlock(entity, BlockKind.QUEST_LOCATION)) return null;
        String name = readSettings(entity.data()).path("name").asText();
        return name.matches("[a-z0-9_.-]+") ? name : null;
    }

    private static boolean isStoryBlock(Schematic.BlockEntityRecord entity, BlockKind kind) {
        return entity.id().equals("storynpcs:" + kind.path());
    }

    private static JsonNode readSettings(CompoundTag data) {
        try {
            return JSON.readTree(data.getString(SETTINGS));
        } catch (IOException unreadable) {
            return com.fasterxml.jackson.databind.node.MissingNode.getInstance();
        }
    }

    private static void changeSettings(CompoundTag data, java.util.function.Consumer<ObjectNode> change) {
        if (!(readSettings(data) instanceof ObjectNode settings)) return;
        change.accept(settings);
        data.putString(SETTINGS, settings.toString());
    }

    /** Positions of the world instead of positions of the zone, except for people and blocks, which go by the frame. */
    ZoneContents moved(ZoneFrame frame, String dimension, SizeOfBuilding sizes) throws IOException {
        List<Definition> newDefinitions = new ArrayList<>();
        for (Definition one : definitions) {
            try {
                newDefinitions.add(new Definition(one.type(), one.id(),
                        ZoneTexts.move(one.type(), one.text(), frame, dimension)));
            } catch (IOException | NumberFormatException e) {
                throw new IOException(one.type() + "/" + one.id() + ": " + ZoneFile.firstLine(e), e);
            }
        }
        List<Schematic.BlockEntityRecord> turned = blockEntities.stream()
                .map(one -> turned(one, frame.turns(), sizes)).toList();
        Map<LookFile, byte[]> newLooks = new LinkedHashMap<>();
        for (var file : looks.entrySet()) newLooks.put(file.getKey(), turnedBlocks(file.getValue(), frame.turns()));
        return new ZoneContents(List.copyOf(newDefinitions), skins, buildings, newLooks, people, turned);
    }

    /** What the building does with the blocks of the zone when it puts them into the world has to be done here. */
    private static byte[] turnedBlocks(byte[] file, int turns) throws IOException {
        if (turns == 0) return file;
        try {
            Schematic blocks = SchematicReader.read("look", file);
            int width = turns % 2 == 0 ? blocks.width() : blocks.length(), length = turns % 2 == 0 ? blocks.length() : blocks.width();
            int[] cells = turnedCells(blocks, turns);
            Rotation rotation = Rotation.values()[turns];
            List<String> palette = blocks.palette().stream().map(name -> turned(name, rotation)).toList();
            List<Schematic.BlockEntityRecord> contents = blocks.blockEntities().stream().map(one -> {
                int[] there = BuildPlan.rotateOffset(one.x(), one.z(), blocks.width(), blocks.length(), turns);
                return new Schematic.BlockEntityRecord(there[0], one.y(), there[1], one.id(), one.data());
            }).toList();
            return SchematicWriter.toBytes(new Schematic(blocks.name(), width, blocks.height(), length, palette, cells, contents,
                    blocks.diagnostics()), SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        } catch (SchematicParseException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    static int[] turnedCells(Schematic blocks, int turns) {
        int width = turns % 2 == 0 ? blocks.width() : blocks.length(), length = turns % 2 == 0 ? blocks.length() : blocks.width();
        int[] before = blocks.blocks(), cells = new int[before.length]; // blocks() copies all of them, so ask only once
        int at = 0;
        for (int y = 0; y < blocks.height(); y++) {
            for (int z = 0; z < blocks.length(); z++) {
                for (int x = 0; x < blocks.width(); x++, at++) {
                    int[] there = BuildPlan.rotateOffset(x, z, blocks.width(), blocks.length(), turns);
                    cells[(y * length + there[1]) * width + there[0]] = before[at];
                }
            }
        }
        return cells;
    }

    private static String turned(String block, Rotation rotation) {
        try {
            return BlockStateParser.serialize(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), block, false)
                    .blockState().rotate(rotation));
        } catch (CommandSyntaxException unknown) {
            return block;
        }
    }

    /** Knows how large the buildings are that Building Sites put up: from west to east, from north to south; null if unknown. */
    interface SizeOfBuilding {
        int[] of(String building);
    }

    /** Blocks that say which way or how far have to say it differently once they are turned. */
    private static Schematic.BlockEntityRecord turned(Schematic.BlockEntityRecord entity, int turns, SizeOfBuilding sizes) {
        if (turns == 0) return entity;
        CompoundTag data = entity.data().copy();
        if (isStoryBlock(entity, BlockKind.REDSTONE_BLOCK) && turns % 2 == 1) {
            changeSettings(data, settings -> {
                swap(settings, "onX", "onZ", 12);
                swap(settings, "offX", "offZ", 20);
            });
        } else if (isStoryBlock(entity, BlockKind.BUILDER_BLOCK)) {
            changeSettings(data, settings -> {
                int[] size = sizes.of(settings.path("building").asText(""));
                int before = settings.path("turns").asInt(0);
                settings.put("turns", (before + turns) % 4);
                if (size == null) return;
                turnBox(settings, turns, before % 2 == 0 ? size[0] : size[1], before % 2 == 0 ? size[1] : size[0]);
            });
        } else if (isStoryBlock(entity, BlockKind.COPY_BLOCK)) {
            changeSettings(data, settings -> {
                turnBox(settings, turns, settings.path("width").asInt(10), settings.path("length").asInt(10));
                if (turns % 2 == 1) swap(settings, "width", "length", 10);
            });
        } else {
            return entity;
        }
        return new Schematic.BlockEntityRecord(entity.x(), entity.y(), entity.z(), entity.id(), data);
    }

    private static void swap(ObjectNode settings, String one, String other, int normally) {
        int first = settings.path(one).asInt(normally), second = settings.path(other).asInt(normally);
        settings.put(one, second).put(other, first);
    }

    /** The offset to the lowest corner of a box, after the box went around the block with it. */
    private static void turnBox(ObjectNode settings, int turns, int sizeX, int sizeZ) {
        int x = settings.path("offsetX").asInt(1), z = settings.path("offsetZ").asInt(1);
        for (int turn = 0; turn < turns; turn++) {
            int newX = -(z + sizeZ - 1);
            z = x;
            x = newX;
            int size = sizeX;
            sizeX = sizeZ;
            sizeZ = size;
        }
        settings.put("offsetX", x).put("offsetZ", z);
    }
}
