package com.storynpcs.zone;

import com.storynpcs.StoryNpcs;
import com.storynpcs.creator.template.SpawnerRule;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicWriter;
import com.storynpcs.domain.transport.TransportLocation;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.orchestration.SpawnDefinitions;
import com.storynpcs.runtime.spawner.NpcSpawnerRuntime;
import com.storynpcs.service.FileRestorer;
import com.storynpcs.yaml.YamlDefinitionWriter;
import net.minecraft.SharedConstants;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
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
            "templates", "spawners", "worldtools", "recipes", "scenes", "transforms", "naturalspawns", "regions", "titles", "events", "boards", "guilayouts",
            "presets", "scripts", "animations");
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
        this.corner = BlockPos.min(one, other);
        this.end = BlockPos.max(one, other);
        this.feet = source.getPosition();
        this.yaw = source.getRotation().y;
        long width = end.getX() - corner.getX() + 1L, height = end.getY() - corner.getY() + 1L,
                length = end.getZ() - corner.getZ() + 1L;
        if (width > Schematic.MAX_DIMENSION || length > Schematic.MAX_DIMENSION
                || width * height * length > Schematic.MAX_BLOCKS) {
            throw new Refused(text("save.too_large", width, height, length, Schematic.MAX_DIMENSION, Schematic.MAX_BLOCKS));
        }
        if (corner.getY() < level.getMinY() || end.getY() > level.getMaxY()) {
            throw new Refused(text("save.outside_world"));
        }
        BlockPos standing = BlockPos.containing(feet);
        if (!isInside(standing) || standing.getY() == corner.getY()) throw new Refused(text("save.stand_inside"));
        this.hold = new ChunkHold(level);
        hold.add(new ZoneFrame(corner, 0, (int) width, (int) height, (int) length), 0);
    }

    @Override
    public String name() { return name; }

    private boolean isInside(BlockPos pos) {
        return pos.getX() >= corner.getX() && pos.getY() >= corner.getY() && pos.getZ() >= corner.getZ()
                && pos.getX() <= end.getX() && pos.getY() <= end.getY() && pos.getZ() <= end.getZ();
    }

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
        Schematic blocks = blocks();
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
            String moved = ZoneTexts.move(key.type(), one.getValue(), toCorner, level.dimension().identifier().toString());
            files.put(ZoneFile.DEFINITIONS + key.type() + "/" + YamlDefinitionWriter.fileNameFor(key.id()) + ".yaml",
                    moved.getBytes(StandardCharsets.UTF_8));
        }
        addSkins(texts.values(), files);
        byte[] entities = entities();
        String title = Character.toUpperCase(name.charAt(0)) + name.substring(1).replace('_', ' ');
        ZoneManifest manifest = new ZoneManifest(ZoneManifest.FORMAT_VERSION, title, "", source.getTextName(),
                BlockPos.containing(feet).getY() - 1 - corner.getY(), BLEND,
                new ZoneManifest.Spot(round(feet.x - corner.getX()), round(feet.y - corner.getY()),
                        round(feet.z - corner.getZ()), Math.round(yaw)), persons);
        int dataVersion = SharedConstants.getCurrentVersion().dataVersion().version();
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

    private Schematic blocks() {
        int width = end.getX() - corner.getX() + 1, height = end.getY() - corner.getY() + 1,
                length = end.getZ() - corner.getZ() + 1;
        int[] blocks = new int[width * height * length];
        List<String> palette = new ArrayList<>();
        Map<BlockState, Integer> indexOf = new IdentityHashMap<>();
        List<Schematic.BlockEntityRecord> contents = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int at = 0;
        for (int y = 0; y < height; y++) {
            for (int z = 0; z < length; z++) {
                for (int x = 0; x < width; x++) {
                    BlockState state = level.getBlockState(pos.setWithOffset(corner, x, y, z));
                    blocks[at++] = indexOf.computeIfAbsent(state, added -> {
                        palette.add(BlockStateParser.serialize(added));
                        return palette.size() - 1;
                    });
                    BlockEntity entity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
                    if (entity != null) {
                        contents.add(new Schematic.BlockEntityRecord(x, y, z,
                                String.valueOf(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType())),
                                entity.saveWithoutMetadata(level.registryAccess())));
                    }
                }
            }
        }
        return new Schematic(name, width, height, length, palette, blocks, contents, List.of());
    }

    /** NPCs that live here, wherever they are walking right now. Those that a spawner makes come back by themselves. */
    private List<ZoneManifest.Person> persons() {
        List<ZoneManifest.Person> persons = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (!(entity instanceof StoryNpcEntity npc) || npc.isHired() || !npc.shouldBeSaved()) continue;
            var marks = npc.getPersistentData();
            BlockPos home = npc.getStartPosition();
            if (home == null || !isInside(home) || marks.contains(NpcSpawnerRuntime.OWNER_KEY)
                    || marks.getBooleanOr(StoryNpcEntity.NATURAL_KEY, false)) continue;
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
        String here = level.dimension().identifier().toString();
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

    // ---- animals and things that hang or stand around ----

    private byte[] entities() throws IOException {
        ListTag list = new ListTag();
        AABB box = AABB.encapsulatingFullBlocks(corner, end);
        for (Entity entity : level.getEntities((Entity) null, box, ZoneSaving::belongsToThePlace)) {
            TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
            if (!entity.save(saved)) continue;
            CompoundTag data = saved.buildResult();
            BlockPos block = entity instanceof HangingEntity hanging ? hanging.getPos() : entity.blockPosition();
            if (!isInside(block)) continue;
            CompoundTag entry = new CompoundTag();
            ListTag pos = new ListTag();
            pos.add(DoubleTag.valueOf(entity.getX() - corner.getX()));
            pos.add(DoubleTag.valueOf(entity.getY() - corner.getY()));
            pos.add(DoubleTag.valueOf(entity.getZ() - corner.getZ()));
            ListTag blockPos = new ListTag();
            blockPos.add(IntTag.valueOf(block.getX() - corner.getX()));
            blockPos.add(IntTag.valueOf(block.getY() - corner.getY()));
            blockPos.add(IntTag.valueOf(block.getZ() - corner.getZ()));
            data.remove("UUID");
            entry.put("pos", pos);
            entry.put("blockPos", blockPos);
            entry.put("nbt", data);
            list.add(entry);
        }
        if (list.isEmpty()) return new byte[0];
        CompoundTag root = NbtUtils.addCurrentDataVersion(new CompoundTag());
        root.put("entities", list);
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(root, out);
        return out.toByteArray();
    }

    /** Not players, their pets, monsters of the night, dropped items or arrows. */
    private static boolean belongsToThePlace(Entity entity) {
        if (entity instanceof StoryNpcEntity || entity.isPassenger()
                || entity instanceof TamableAnimal pet && pet.isTame()) return false;
        return entity instanceof HangingEntity || entity instanceof ArmorStand || entity instanceof Display
                || entity instanceof Animal || entity instanceof AbstractMinecart || entity instanceof AbstractBoat
                || entity instanceof Mob mob && mob.isPersistenceRequired();
    }

    @Override
    public void failed(Component reason) { source.sendFailure(reason); }

    @Override
    public void close() { hold.close(); }
}
