package com.storynpcs.migration.cnpc;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BlockSettings;
import com.storynpcs.domain.block.BorderSettings;
import com.storynpcs.domain.block.CopySettings;
import com.storynpcs.domain.block.LocationSettings;
import com.storynpcs.domain.block.RedstoneSettings;
import net.minecraft.nbt.CompoundTag;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The placed blocks of CustomNPCs and the StoryNPCs blocks that take their places. */
final class CnpcBlocks {

    private static final ObjectMapper JSON = new ObjectMapper();
    /** They look away from the player who placed them, whose direction was saved: south, west, north, east. */
    private static final List<String> FACING = List.of("north", "east", "south", "west");
    private static final String USUAL_MESSAGE = "availability.areaNotAvailble";
    private static final int BUILDER_RANGE = 10;

    private final CnpcExport export;
    private final CompoundTag state;
    private final CompoundTag data;
    private final CnpcNotes notes = new CnpcNotes();
    private final Map<String, Object> settings = new LinkedHashMap<>();
    private BlockKind kind;

    private CnpcBlocks(CnpcExport export, CnpcBlock block) {
        this.export = export;
        this.state = block.state();
        this.data = block.data();
    }

    static Map<String, CnpcTranslator.PlacedBlock> translate(CnpcExport export) {
        Map<String, CnpcTranslator.PlacedBlock> placed = new LinkedHashMap<>();
        export.blocks.forEach((place, block) ->
                placed.put(place, new CnpcBlocks(export, block).translate(block.block())));
        return placed;
    }

    private CnpcTranslator.PlacedBlock translate(String block) {
        String made = switch (block) {
            case "npcmailbox", "npcmailbox2", "npcmailbox3" -> "mailbox" + facing();
            case "npccarpentybench" -> of(BlockKind.CARPENTRY_BENCH, facing());
            case "npcborder" -> border();
            case "npcredstoneblock" -> redstone();
            case "npcwaypoint" -> location();
            case "npccopyblock" -> copier();
            case "npcbuilderblock" -> builder();
            case "npcscripted" -> scripted();
            case "npcscripteddoor" -> door();
            default -> {
                notes.lost("block", "the block " + block + ", which StoryNPCs does not have");
                yield "";
            }
        };
        String text = "";
        if (kind != null) {
            try {
                text = BlockKind.write(kind.read(JSON.writeValueAsString(settings)));
            } catch (IllegalArgumentException | JsonProcessingException refused) {
                notes.lost("block", "its settings: " + refused.getMessage());
                text = BlockKind.write(kind.fresh());
            }
        }
        String key = data.contains("NeoForgeData") ? "NeoForgeData" : "ForgeData";
        return new CnpcTranslator.PlacedBlock(title(block), made.isEmpty() ? "" : "storynpcs:" + made, text,
                CnpcNbt.scriptData(data.getCompoundOrEmpty(key).getCompoundOrEmpty("CustomNPCsData")), notes.list());
    }

    /** "Border at 12 64 -30": where a player finds it. */
    private String title(String block) {
        String what = switch (block) {
            case "npcmailbox", "npcmailbox2", "npcmailbox3" -> "Mailbox";
            case "npccarpentybench" -> "Carpentry bench";
            case "npcborder" -> "Border";
            case "npcredstoneblock" -> "Redstone block";
            case "npcwaypoint" -> "Location block";
            case "npccopyblock" -> "Schematic copier";
            case "npcbuilderblock" -> "Builder block";
            case "npcscripted" -> "Scripted block";
            case "npcscripteddoor" -> "Scripted door";
            default -> block;
        };
        return what + " at " + data.getIntOr("x", 0) + " " + data.getIntOr("y", 0) + " " + data.getIntOr("z", 0);
    }

    private String of(BlockKind which, String properties) {
        kind = which;
        return which.path() + properties;
    }

    private String facing() {
        String rotation = state.getStringOr("rotation", "");
        return "[facing=" + FACING.get(rotation.matches("[0-3]") ? Integer.parseInt(rotation) : 0) + "]";
    }

    private int bounded(String key, int absent, int min, int max) {
        int value = CnpcNbt.number(data, key, absent);
        int kept = Math.max(min, Math.min(max, value));
        if (kept != value) notes.lost(key, value + " is too much for " + key + ": it is now " + kept);
        return kept;
    }

    private void conditions(CompoundTag from) {
        List<Map<String, Object>> conditions = CnpcConditions.read(from, export, notes);
        if (conditions.size() > BlockSettings.MAX_CONDITIONS) {
            notes.lost("Availability", "all conditions after the first " + BlockSettings.MAX_CONDITIONS);
            conditions = conditions.subList(0, BlockSettings.MAX_CONDITIONS);
        }
        settings.put("conditions", conditions);
    }

    private String border() {
        settings.put("height", bounded("BorderHeight", 10, 1, BorderSettings.MAX_HEIGHT));
        String message = data.getStringOr("BorderMessage", "").trim();
        if (!message.equals(USUAL_MESSAGE)) settings.put("message", shortened(message, BlockSettings.MAX_MESSAGE));
        conditions(data.getCompoundOrEmpty("BorderAvailability"));
        if (((List<?>) settings.get("conditions")).isEmpty()) {
            // There it lets everybody pass, here nobody.
            settings.put("conditions", List.of(CnpcConditions.condition("PLAYER_LEVEL", "LEVEL", ">=", "0")));
        }
        return of(BlockKind.BORDER, "");
    }

    private String redstone() {
        int most = RedstoneSettings.MAX_DISTANCE;
        settings.put("onDistance", bounded("BlockOnRange", 12, 1, most));
        settings.put("offDistance", bounded("BlockOffRange", 20, 1, most));
        if (data.getBooleanOr("BlockIsDetailed", false)) {
            settings.put("box", true);
            for (String axis : List.of("X", "Y", "Z")) {
                settings.put("on" + axis, bounded("BlockOnRange" + axis, 12, 0, most));
                settings.put("off" + axis, bounded("BlockOffRange" + axis, 20, 0, most));
            }
        }
        conditions(data);
        return of(BlockKind.REDSTONE_BLOCK, "");
    }

    private String location() {
        settings.put("name", shortened(data.getStringOr("LocationName", "").trim(), BlockSettings.MAX_NAME));
        settings.put("range", bounded("LocationRange", 4, 1, LocationSettings.MAX_RANGE));
        return of(BlockKind.QUEST_LOCATION, "");
    }

    private String copier() {
        settings.put("name", shortened(building(data.getStringOr("Name", "")), BlockSettings.MAX_NAME));
        settings.put("width", bounded("Width", 10, 1, CopySettings.MAX_SIZE));
        settings.put("height", bounded("Height", 10, 1, CopySettings.MAX_SIZE));
        settings.put("length", bounded("Length", 10, 1, CopySettings.MAX_SIZE));
        return of(BlockKind.COPY_BLOCK, "");
    }

    /** NPCs with the builder job put it up once somebody who may set it off comes near. */
    private String builder() {
        String building = building(data.getStringOr("SchematicName", ""));
        if (!building.isEmpty()) settings.put("building", "storynpcs:" + building);
        settings.put("turns", Math.floorMod(data.getIntOr("Rotation", 0), 4));
        settings.put("offsetY", bounded("YOffset", 0, -64, 64));
        settings.put("builder", "NPCS");
        boolean waits = data.getBooleanOr("Enabled", false) && !data.getBooleanOr("Finished", false);
        settings.put("start", waits ? "PLAYER_NEAR" : "BUTTON");
        settings.put("range", BUILDER_RANGE);
        conditions(data.getCompoundOrEmpty("Availability"));
        return of(BlockKind.BUILDER_BLOCK, "");
    }

    /** The name of a building without what file names cannot have here. */
    static String building(String file) {
        return file.trim().toLowerCase(Locale.ROOT).replaceFirst("\\.(schematic|schem|blueprint)$", "")
                .replaceAll("[^a-z0-9_-]+", "_");
    }

    private String scripted() {
        String look = data.getStringOr("ScriptBlockModelBlock", "");
        if (look.isEmpty()) look = data.getCompoundOrEmpty("ScriptBlockModel").getStringOr("id", "");
        look(look);
        settings.put("light", bounded("LightValue", 0, 0, 15));
        settings.put("power", bounded("BlockPowering", 0, 0, 15));
        settings.put("solid", !data.getBooleanOr("IsPassible", false));
        settings.put("scripts", export.scripts.ofBlock(data, notes));
        if (data.getBooleanOr("IsLadder", false)) notes.lost("IsLadder", "that players climb on it");
        for (int n = 1; n <= 6; n++) {
            String text = data.getCompoundOrEmpty("Text" + n).getStringOr("Text", "").trim();
            if (!text.isEmpty()) notes.lost("Text" + n, "the text \"" + shortened(text, 40) + "\" on it");
        }
        for (String axis : List.of("X", "Y", "Z")) {
            if (data.getIntOr("Rotation" + axis, 0) != 0) notes.lost("Rotation" + axis, "that it is turned");
            if (data.get("Scale" + axis) instanceof net.minecraft.nbt.NumericTag && data.getFloatOr("Scale" + axis, 0.0F) != 1) {
                notes.lost("Scale" + axis, "its size");
            }
        }
        return of(BlockKind.SCRIPTED_BLOCK, "");
    }

    private void look(String look) {
        if (look.isEmpty() || look.startsWith("customnpcs:")) return;
        if (export.items.hasBlock(look)) settings.put("look", look);
        else notes.lost("ScriptBlockModel", "that it looks like " + look + ": here it can only look like a block");
    }

    private String door() {
        look(data.getStringOr("ScriptDoorBlockModel", ""));
        settings.put("redstone", true);
        settings.put("scripts", export.scripts.ofBlock(data, notes));
        StringBuilder properties = new StringBuilder("[half=lower");
        for (String property : List.of("facing", "hinge", "open")) {
            String value = state.getStringOr(property, "");
            if (value.matches("[a-z]+")) properties.append(',').append(property).append('=').append(value);
        }
        return of(BlockKind.SCRIPTED_DOOR, properties.append(']').toString());
    }

    private static String shortened(String text, int most) {
        return text.length() > most ? text.substring(0, most) : text;
    }
}
