package com.storynpcs.zone;

import com.storynpcs.StoryNpcs;
import com.storynpcs.creator.template.SpawnerRule;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicWriter;
import com.storynpcs.domain.transport.TransportLocation;
import com.storynpcs.dungeon.DungeonBuildings;
import com.storynpcs.runtime.site.SiteFiles;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.orchestration.SpawnDefinitions;
import com.storynpcs.runtime.spawner.NpcSpawnerRuntime;
import com.storynpcs.service.FileRestorer;
import com.storynpcs.yaml.YamlDefinitionWriter;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;

import static com.storynpcs.zone.Zones.text;

/** Saves a part of the world as a zone: its blocks, its NPCs, and whatever these need. */
final class ZoneSaving implements ZoneJob {

    /** Every kind of definition, by its folder. */
    private static final List<String> TYPES = List.of("npcs", "dialogues", "quests", "factions", "transports",
            "templates", "spawners", "worldtools", "recipes", "scenes", "transforms", "naturalspawns", "regions", "titles", "events", "boards",
            "dungeons", "sites", "checks", "guilayouts", "presets", "scripts", "animations");
    /** Kinds that no NPC names, but that make NPCs do something. */
    private static final List<String> ABOUT_NPCS = List.of("scenes", "transforms");
    private static final int BLEND = 12;

    private record Key(String type, NamespacedId id) {}

    private final StoryNpcs mod;
    private final ZoneStore store;
    private final CommandSourceStack source;
    private final ServerLevel level;
    private final String name;
    private final BlockPos corner;
    private final BlockPos end;
    private final Vec3 feet;
    private final float yaw;
    private final ChunkHold hold;
    private CompletableFuture<Path> writing;
    private int people;
    private int definitions;

    ZoneSaving(StoryNpcs mod, ZoneStore store, CommandSourceStack source, String name, BlockPos one, BlockPos other)
            throws Refused {
        this.mod = mod;
        this.store = store;
        this.source = source;
        this.level = source.getLevel();
        this.name = name;
        this.corner = new BlockPos(Math.min(one.getX(), other.getX()), Math.min(one.getY(), other.getY()),
                Math.min(one.getZ(), other.getZ()));
        this.end = new BlockPos(Math.max(one.getX(), other.getX()), Math.max(one.getY(), other.getY()),
                Math.max(one.getZ(), other.getZ()));
        this.feet = source.getPosition();
        this.yaw = source.getRotation().y;
        long width = end.getX() - corner.getX() + 1L, height = end.getY() - corner.getY() + 1L,
                length = end.getZ() - corner.getZ() + 1L;
        if (width > Schematic.MAX_DIMENSION || length > Schematic.MAX_DIMENSION
                || width * height * length > Schematic.MAX_BLOCKS) {
            throw new Refused(text("save.too_large", width, height, length, Schematic.MAX_DIMENSION, Schematic.MAX_BLOCKS));
        }
        if (corner.getY() < level.getMinBuildHeight() || end.getY() >= level.getMaxBuildHeight()) {
            throw new Refused(text("save.outside_world"));
        }
        BlockPos standing = BlockPos.containing(feet);
        if (!isInside(standing) || standing.getY() == corner.getY()) throw new Refused(text("save.stand_inside"));
        this.hold = new ChunkHold(level);
        hold.add(new ZoneFrame(corner, 0, (int) width, (int) height, (int) length), 0);
    }

    @Override
    public String name() { return name; }

    private boolean isInside(BlockPos pos) { return WorldCopy.isInside(pos, corner, end); }

    @Override
    public boolean tick() throws Exception {
        if (writing == null) {
            if (hold.isLoaded()) read();
            return false;
        }
        if (!writing.isDone()) return false;
        Path file = writing.join();
        source.sendSuccess(() -> ZoneCommands.saved(name, file, people, definitions), true);
        return true;
    }

    // ---- reading the world ----

    private void read() throws IOException {
        Schematic blocks = WorldCopy.blocks(level, name, corner, end);
        List<ZoneManifest.Person> persons = persons();
        Map<Key, String> texts = definitionsFor(persons, blocks);
        people = persons.size();
        definitions = texts.size();
        Map<String, byte[]> files = new TreeMap<>();
        ZoneTexts.Move toCorner = new ZoneTexts.Move() {
            @Override
            public Vec3 point(double x, double y, double z) {
                return new Vec3(x - corner.getX(), y - corner.getY(), z - corner.getZ());
            }

            @Override
            public float yaw(float yaw) { return yaw; }
        };
        for (var one : texts.entrySet()) {
            Key key = one.getKey();
            String moved = ZoneTexts.move(key.type(), one.getValue(), toCorner, level.dimension().location().toString());
            files.put(ZoneFile.DEFINITIONS + key.type() + "/" + YamlDefinitionWriter.fileNameFor(key.id()) + ".yaml",
                    moved.getBytes(StandardCharsets.UTF_8));
        }
        addSkins(texts.values(), files);
        addBuildings(texts.keySet(), files);
        addLooks(texts.keySet(), files);
        byte[] entities = WorldCopy.entities(level, corner, end, WorldCopy::belongsToThePlace, data -> data);
        String title = Character.toUpperCase(name.charAt(0)) + name.substring(1).replace('_', ' ');
        ZoneManifest manifest = new ZoneManifest(ZoneManifest.FORMAT_VERSION, title, "", source.getTextName(),
                BlockPos.containing(feet).getY() - 1 - corner.getY(), BLEND,
                new ZoneManifest.Spot(round(feet.x - corner.getX()), round(feet.y - corner.getY()),
                        round(feet.z - corner.getZ()), Math.round(yaw)), persons);
        int dataVersion = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        writing = CompletableFuture.supplyAsync(() -> {
            try {
                byte[] zip = ZoneFile.toZip(manifest, SchematicWriter.toBytes(blocks, dataVersion), entities, files);
                ZoneContents.of(ZoneFile.fromZip(name, zip)); // a file that cannot be read back is worth nothing
                return store.write(name, zip);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e.getMessage(), e);
            }
        }, Util.ioPool());
    }

    private static double round(double number) { return Math.round(number * 1000.0) / 1000.0; }

    /** NPCs that live here, wherever they are walking right now. Those that a spawner makes come back by themselves. */
    private List<ZoneManifest.Person> persons() {
        List<ZoneManifest.Person> persons = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (!(entity instanceof StoryNpcEntity npc) || npc.isHired() || !npc.shouldBeSaved()) continue;
            var marks = npc.getPersistentData();
            BlockPos home = npc.homePosition();
            if (home == null || !isInside(home) || marks.contains(NpcSpawnerRuntime.OWNER_KEY)
                    || marks.getBoolean(StoryNpcEntity.NATURAL_KEY)) continue;
            NamespacedId id = NamespacedId.parse(npc.getDefinitionId()).orElse(null);
            if (id == null || SpawnDefinitions.isCopy(id) || mod.getRegistry().getNpc(id).isEmpty()) continue;
            Vec3 at = npc.blockPosition().equals(home) ? npc.position() : Vec3.atBottomCenterOf(home);
            persons.add(new ZoneManifest.Person(id, round(at.x - corner.getX()), round(at.y - corner.getY()),
                    round(at.z - corner.getZ()), Math.round(npc.yBodyRot)));
        }
        persons.sort(Comparator.comparing((ZoneManifest.Person one) -> one.npc().toString())
                .thenComparingDouble(ZoneManifest.Person::x).thenComparingDouble(ZoneManifest.Person::z));
        return persons;
    }

    // ---- what they need ----

    /** Follows every id from the NPCs, blocks, spawners and travel places here to the last definition. */
    private Map<Key, String> definitionsFor(List<ZoneManifest.Person> persons, Schematic blocks) throws IOException {
        Map<Key, String> found = new LinkedHashMap<>();
        ArrayDeque<String> next = new ArrayDeque<>();
        persons.forEach(one -> next.add(one.npc().toString()));
        blocks.blockEntities().forEach(one -> next.addAll(ZoneTexts.idsIn(one.data().toString())));
        String here = level.dimension().location().toString();
        for (SpawnerRule rule : mod.getRegistry().getAllSpawnerRules()) {
            if (rule.getAnchorX() != null && rule.getAnchorY() != null && rule.getAnchorZ() != null
                    && here.equals(rule.getDimension())
                    && isInside(new BlockPos(rule.getAnchorX(), rule.getAnchorY(), rule.getAnchorZ()))) {
                next.add(rule.getId().toString());
            }
        }
        for (TransportLocation place : mod.getRegistry().getAllTransportLocations()) {
            if (place.getDimensionId() != null && here.equals(place.getDimensionId().toString())
                    && isInside(BlockPos.containing(place.getX(), place.getY(), place.getZ()))) {
                next.add(place.getId().toString());
            }
        }
        mod.getRegistry().getAllRegions().stream().filter(region -> isInside(region, here))
                .forEach(region -> next.add(region.getId().toString()));
        mod.getRegistry().getAllSites().stream().filter(site -> here.equals(site.getDimension().toString())
                        && isInside(new BlockPos(site.getArea().x1(), site.getArea().y1(), site.getArea().z1()))
                        && isInside(new BlockPos(site.getArea().x2(), site.getArea().y2(), site.getArea().z2())))
                .forEach(site -> next.add(site.getId().toString()));
        for (var event : mod.getRegistry().getAllEvents()) {
            var place = event.getPlace();
            if (place.getRegion() != null
                    ? mod.getRegistry().getRegion(place.getRegion()).filter(region -> isInside(region, here)).isPresent()
                    : !place.isNearPlayer() && place.getAt() != null && here.equals(place.getDimension().toString())
                            && isInside(BlockPos.containing(place.getAt().x(), place.getAt().y(), place.getAt().z()))) {
                next.add(event.getId().toString());
            }
        }
        do {
            follow(next, found);
            addWhatIsAbout(found, next);
        } while (!next.isEmpty());
        return found;
    }

    private boolean isInside(com.storynpcs.domain.region.Region region, String here) {
        return !region.isWholeDimension() && here.equals(region.getDimension().toString())
                && region.getAreas().stream().allMatch(area ->
                        isInside(new BlockPos(area.x1(), area.isWholeHeight() ? corner.getY() : area.y1(), area.z1()))
                                && isInside(new BlockPos(area.x2(), area.isWholeHeight() ? end.getY() : area.y2(), area.z2())));
    }

    private void follow(ArrayDeque<String> next, Map<Key, String> found) throws IOException {
        while (!next.isEmpty()) {
            NamespacedId id = NamespacedId.parse(next.poll()).orElse(null);
            if (id == null || SpawnDefinitions.isCopy(id)) continue;
            for (String type : TYPES) {
                Key key = new Key(type, id);
                var definition = FileRestorer.find(mod.getRegistry(), type, id);
                if (definition.isEmpty() || found.containsKey(key)) continue;
                String text = textOf(key, definition.get());
                found.put(key, text);
                next.addAll(ZoneTexts.idsIn(text));
                if (type.equals("dungeons") && mod.getDungeons().hasBuilding(id)) {
                    mod.getDungeons().buildings().read(id).blocks().blockEntities()
                            .forEach(one -> next.addAll(ZoneTexts.idsIn(one.data().toString())));
                }
            }
        }
    }

    /** Scenes between NPCs who are all here. */
    private void addWhatIsAbout(Map<Key, String> found, ArrayDeque<String> next) throws IOException {
        for (Map.Entry<String, List<NamespacedId>> kind : Map.of(
                ABOUT_NPCS.get(0), mod.getRegistry().getAllScenes().stream().map(one -> one.getId()).toList(),
                ABOUT_NPCS.get(1), mod.getRegistry().getAllTransforms().stream().map(one -> one.getId()).toList()).entrySet()) {
            for (NamespacedId id : kind.getValue()) {
                Key key = new Key(kind.getKey(), id);
                if (found.containsKey(key)) continue;
                List<Key> npcs = ZoneTexts.idsIn(textOf(key, FileRestorer.find(mod.getRegistry(), key.type(), id).orElseThrow()))
                        .stream().map(one -> NamespacedId.parse(one).orElse(null))
                        .filter(one -> one != null && mod.getRegistry().getNpc(one).isPresent())
                        .map(one -> new Key("npcs", one)).toList();
                if (!npcs.isEmpty() && found.keySet().containsAll(npcs)) next.add(id.toString());
            }
        }
    }

    /** The file as its author wrote it, unless ids in it were written in short: those would mean nothing elsewhere. */
    private String textOf(Key key, Object definition) throws IOException {
        String complete = new YamlDefinitionWriter().asText(key.type(), definition);
        List<Path> files = mod.getLoader().getDefinitionFiles(key.type(), key.id());
        if (files.isEmpty()) return complete;
        String written = Files.readString(files.get(0));
        var ids = ZoneTexts.idsIn(written);
        boolean isComplete = ZoneTexts.idsIn(complete).stream().filter(this::isDefined).allMatch(ids::contains);
        return isComplete ? written : complete;
    }

    private boolean isDefined(String text) {
        NamespacedId id = NamespacedId.parse(text).orElse(null);
        return id != null && TYPES.stream().anyMatch(type -> FileRestorer.find(mod.getRegistry(), type, id).isPresent());
    }

    /** A dungeon is worth nothing without the building that the copies are made of. */
    private void addBuildings(Iterable<Key> keys, Map<String, byte[]> files) throws IOException {
        DungeonBuildings buildings = mod.getDungeons().buildings();
        if (buildings == null) return;
        for (Key key : keys) {
            if (!key.type().equals("dungeons")) continue;
            for (String ending : List.of(DungeonBuildings.BLOCKS, DungeonBuildings.ENTITIES)) {
                Path file = buildings.file(key.id(), ending);
                if (Files.isRegularFile(file)) {
                    files.put(ZoneFile.DUNGEONS + key.id().getNamespace() + "/" + key.id().getPath() + ending, Files.readAllBytes(file));
                }
            }
        }
    }

    private void addLooks(Iterable<Key> keys, Map<String, byte[]> files) throws IOException {
        var looks = mod.getSites().files();
        if (looks == null) return;
        for (Key key : keys) {
            var site = key.type().equals("sites") ? mod.getRegistry().getSite(key.id()) : java.util.Optional.<com.storynpcs.domain.site.Site>empty();
            if (site.isEmpty()) continue;
            for (var look : site.get().getLooks()) {
                if (!looks.has(key.id(), look.getKey())) continue;
                files.put(ZoneFile.SITES + key.id().getNamespace() + "/" + key.id().getPath() + "/" + look.getKey() + SiteFiles.ENDING,
                        Files.readAllBytes(looks.file(key.id(), look.getKey())));
            }
        }
    }

    private void addSkins(Iterable<String> texts, Map<String, byte[]> files) {
        var skins = mod.getSkinSync().store();
        Map<NamespacedId, Boolean> done = new HashMap<>();
        for (String text : texts) {
            for (String one : ZoneTexts.idsIn(text)) {
                NamespacedId id = NamespacedId.parse(one).orElse(null);
                if (id == null || skins.fileOf(id).isEmpty() || done.put(id, true) != null) continue;
                skins.read(id).ifPresent(picture ->
                        files.put(ZoneFile.SKINS + id.getNamespace() + "/" + id.getPath() + ".png", picture));
            }
        }
    }

    @Override
    public void failed(Component reason) { source.sendFailure(reason); }

    @Override
    public void close() { hold.close(); }
}
