package com.storynpcs.zone;

import com.storynpcs.StoryNpcs;
import com.storynpcs.admin.RuntimeTunables;
import com.storynpcs.command.StoryNpcsCommands;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicStore;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.zip.GZIPInputStream;

import static com.storynpcs.zone.Zones.text;

/** Puts a zone into the world: looks at the land, plans, writes down what was there, then builds. */
final class ZoneBuilding implements ZoneJob {

    /** More than this between low and high land looks like a village in a quarry. */
    private static final int MAX_SPREAD = 12;
    private static final int MAX_WET = 10;
    private static final long PLAN_NANOS_PER_TICK = 8_000_000L;
    private static final int PROGRESS_PERIOD = 20;

    /**
     * What somebody asked for.
     *
     * @param as       a name for this copy, or null for the name of the zone
     * @param feet     where people are to arrive
     * @param level    whether the land may choose the height, because nobody has said one
     * @param turns    quarter turns clockwise
     * @param anyway   whether doubts about the place are to be ignored
     */
    record Order(ZoneFile zone, String as, BlockPos feet, boolean level, int turns, boolean anyway) {}

    private enum Step { LOAD, LOOK, PLAN, WRITE, BUILD, FINISH }

    private final StoryNpcs mod;
    private final PlacedZones placed;
    private final CommandSourceStack source;
    private final ServerLevel level;
    private final Order order;
    private final ZoneFile zone;
    private final Schematic blocks;
    private final int[] cells;
    private final ChunkHold hold;
    private final String name;

    private Step step = Step.LOAD;
    private ZoneFrame frame;
    private ZoneLand land;
    private ZoneContents contents;
    private final Set<String> unknownBlocks = new LinkedHashSet<>();
    private BlockState[] palette;
    private BlockChanges changes;
    private int column;
    private PlacedZone record;
    private CompletableFuture<byte[]> writing;
    private BlockChanges.Work work;
    private int ticks;

    ZoneBuilding(StoryNpcs mod, PlacedZones placed, CommandSourceStack source, Order order, String name) {
        this.mod = mod;
        this.placed = placed;
        this.source = source;
        this.level = source.getLevel();
        this.order = order;
        this.zone = order.zone();
        this.blocks = zone.blocks();
        this.cells = blocks.blocks();
        this.name = name;
        this.frame = ZoneFrame.arrivingAt(order.feet(), order.turns(), zone.manifest().arrival(),
                blocks.width(), blocks.height(), blocks.length());
        this.hold = new ChunkHold(level);
        hold.add(frame, zone.manifest().blend() + ZoneLand.TREE_REACH + 1);
    }

    @Override
    public String name() { return name; }

    @Override
    public boolean tick() throws Exception {
        ticks++;
        switch (step) {
            case LOAD -> {
                if (!hold.isLoaded()) return false;
                step = Step.LOOK;
            }
            case LOOK -> {
                look();
                step = Step.PLAN;
            }
            case PLAN -> {
                if (plan()) {
                    write();
                    step = Step.WRITE;
                }
            }
            case WRITE -> {
                if (!writing.isDone()) return false;
                install(writing.join());
                step = Step.BUILD;
                source.sendSuccess(() -> text("building", zone.shownName(), changes.size(),
                        1 + changes.size() / blocksPerTick() / 20), true);
            }
            case BUILD -> {
                if (!ServerSettings.BUILD_ENABLED.get()) return false;
                boolean done = work.go(blocksPerTick());
                if (ticks % PROGRESS_PERIOD == 0 && source.getEntity() instanceof ServerPlayer player) {
                    player.displayClientMessage(text("progress", zone.shownName(), work.percent()), true);
                }
                if (done || ticks % 10 == 0) freeTheStuck();
                if (done) step = Step.FINISH;
            }
            case FINISH -> {
                finish();
                return true;
            }
        }
        return false;
    }

    private int blocksPerTick() {
        return (int) mod.getRuntimeTunables().longValue(RuntimeTunables.SCHEMATIC_BUILD_BLOCKS_PER_TICK);
    }

    // ---- looking and planning ----

    private void look() throws Refused, IOException {
        land = new ZoneLand(level, frame, zone.manifest().blend());
        ZoneLand.Survey survey = land.survey();
        if (order.level()) {
            frame = frame.onGround(level, survey.ground(), zone.manifest().ground());
            land = new ZoneLand(level, frame, zone.manifest().blend());
            survey = land.survey();
        }
        if (frame.corner().getY() < level.getMinBuildHeight() || frame.end().getY() >= level.getMaxBuildHeight()) {
            throw new Refused(text("no_room", zone.shownName(), level.getMinBuildHeight(), level.getMaxBuildHeight() - 1));
        }
        String dimension = level.dimension().location().toString();
        for (PlacedZone other : placed.all()) {
            if (other.dimension().equals(dimension) && other.frame().overlaps(frame)) {
                throw new Refused(text("overlaps", other.shownName(), other.name()));
            }
        }
        if (!order.anyway()) {
            List<Component> doubts = new ArrayList<>();
            if (survey.spread() > MAX_SPREAD) doubts.add(text("doubt.hilly", survey.spread()));
            if (survey.wet() > MAX_WET) doubts.add(text("doubt.wet", survey.wet()));
            if (survey.containers() > 0) doubts.add(text("doubt.containers", survey.containers()));
            if (!doubts.isEmpty()) {
                mod.getZones().markUnsuitable(dimension, frame);
                throw new Refused(doubtful(doubts));
            }
        }
        contents = ZoneContents.of(zone);
        ZoneDefinitions.checkSkins(contents);
        if (order.as() != null) contents = contents.renamed(name);
        ZoneContents here = moved(contents);
        if (order.as() == null && Zones.definitions(mod).clashes(here)) here = moved(contents.renamed(name));
        if (Zones.definitions(mod).clashes(here)) throw new Refused(text("name_used", name));
        contents = here;
        palette = palette();
        changes = new BlockChanges();
    }

    private Component doubtful(List<Component> doubts) {
        BlockPos feet = BlockPos.containing(frame.point(zone.manifest().arrival().x(), zone.manifest().arrival().y(),
                zone.manifest().arrival().z()));
        String place = ZoneCommands.placeCommand(zone.name(), feet, facing(), order.as());
        var message = text("doubtful", zone.shownName());
        doubts.forEach(doubt -> message.append("\n - ").append(doubt));
        return message.append("\n")
                .append(ZoneCommands.button("find", "/storynpcs zone find " + zone.name())).append(" ")
                .append(ZoneCommands.button("anyway", place + " anyway"));
    }

    private String facing() {
        return net.minecraft.core.Direction.fromYRot(frame.yaw(zone.manifest().arrival().yaw())).getName();
    }

    private ZoneContents moved(ZoneContents from) throws IOException {
        return from.moved(frame, level.dimension().location().toString(), building -> {
            int colon = building.indexOf(':');
            var loaded = SchematicStore.load(level.getServer(), building.substring(colon + 1)).schematic();
            return loaded.map(one -> new int[]{one.width(), one.length()}).orElse(null);
        });
    }

    /** The blocks of the zone, turned; null for what stays as it is in the world. */
    private BlockState[] palette() {
        Rotation rotation = rotation();
        List<String> names = blocks.palette();
        BlockState[] states = new BlockState[names.size()];
        for (int i = 0; i < states.length; i++) {
            if (names.get(i).startsWith("minecraft:structure_void")) continue;
            try {
                states[i] = BlockStateParser.parseForBlock(level.registryAccess().lookupOrThrow(Registries.BLOCK),
                        names.get(i), false).blockState().rotate(rotation);
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException unknown) {
                unknownBlocks.add(names.get(i).replaceFirst("\\[.*", ""));
                states[i] = Blocks.AIR.defaultBlockState();
            }
        }
        return states;
    }

    private Rotation rotation() { return Rotation.values()[frame.turns()]; }

    /** One column after the other, for as long as a tick can spare. */
    private boolean plan() {
        int blend = zone.manifest().blend();
        int sizeX = frame.sizeX() + 2 * blend, total = sizeX * (frame.sizeZ() + 2 * blend);
        int ground = frame.corner().getY() + zone.manifest().ground();
        String dimension = level.dimension().location().toString();
        List<ZoneFrame> others = placed.all().stream().filter(one -> one.dimension().equals(dimension))
                .map(PlacedZone::frame).toList();
        long until = System.nanoTime() + PLAN_NANOS_PER_TICK;
        for (; column < blocks.width() * blocks.length(); column++) {
            if (System.nanoTime() > until) return false;
            planColumn(column % blocks.width(), column / blocks.width(), ground);
        }
        for (int inside = blocks.width() * blocks.length(); column - inside < total; column++) {
            if (System.nanoTime() > until) return false;
            int x = frame.corner().getX() - blend + (column - inside) % sizeX;
            int z = frame.corner().getZ() - blend + (column - inside) / sizeX;
            if (frame.contains(x, z) || others.stream().anyMatch(one -> one.contains(x, z))) continue;
            land.fit(changes, x, z, ground, false);
        }
        land.fellTrees(changes);
        return true;
    }

    private void planColumn(int x, int z, int ground) {
        for (int y = 0; y < blocks.height(); y++) {
            BlockState state = palette[cells[(y * blocks.length() + z) * blocks.width() + x]];
            if (state == null) continue;
            BlockPos pos = frame.block(x, y, z);
            BlockState old = level.getBlockState(pos);
            if (state != old || state.hasBlockEntity()) changes.put(pos, state);
        }
        BlockPos bottom = frame.block(x, 0, z);
        BlockState lowest = palette[cells[z * blocks.width() + x]];
        land.fit(changes, bottom.getX(), bottom.getZ(), ground, lowest != null && !lowest.isAir());
    }

    // ---- writing ----

    /** What was there goes to the disk before the first block changes, so that it can always come back. */
    private void write() {
        BlockChanges before = changes.before(level);
        writing = CompletableFuture.supplyAsync(() -> {
            try {
                return before.toBytes();
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }, Util.ioPool());
    }

    private void install(byte[] before) throws IOException, Refused {
        ValidationResult result = ValidationResult.valid();
        ZoneDefinitions definitions = Zones.definitions(mod);
        List<String> files = definitions.install(definitions.missing(contents), source.getTextName(), result);
        if (!result.isValid()) throw new Refused(text("broken", zone.shownName(), result.formatReport(5)));
        Vec3 arrival = frame.point(zone.manifest().arrival().x(), zone.manifest().arrival().y(),
                zone.manifest().arrival().z());
        BlockPos corner = frame.corner();
        List<NamespacedId> npcs = contents.definitions().stream().filter(one -> one.type().equals("npcs"))
                .filter(one -> files.contains(fileName(one))).map(ZoneContents.Definition::id).toList();
        record = new PlacedZone(PlacedZone.FORMAT_VERSION, name, zone.name(), zone.manifest().title(),
                PlacedZone.Phase.BUILDING, level.dimension().location().toString(),
                corner.getX(), corner.getY(), corner.getZ(), frame.turns(), blocks.width(), blocks.height(),
                blocks.length(), zone.manifest().blend(), new ZoneManifest.Spot(arrival.x, arrival.y, arrival.z,
                frame.yaw(zone.manifest().arrival().yaw())), files, npcs);
        placed.save(record);
        PlacedZones.replace(placed.beforeOf(name), before);
        for (Schematic.BlockEntityRecord one : contents.blockEntities()) {
            BlockPos pos = frame.block(one.x(), one.y(), one.z());
            if (changes.get(pos) != null) changes.putContents(pos, one.data());
        }
        work = changes.new Work(level);
    }

    private static String fileName(ZoneContents.Definition one) {
        return one.type() + "/" + com.storynpcs.yaml.YamlDefinitionWriter.fileNameFor(one.id()) + ".yaml";
    }

    // ---- filling it with life ----

    /** So many blocks up is on top of a wall or a bush, more is a roof or a tower. */
    private static final int MAX_LIFT = 3;

    /**
     * Whoever stands where a wall is now stands on top of it. Below a roof they come to the arrival place:
     * a sheep on the watchtower pushes the lookout down.
     */
    private void freeTheStuck() {
        ZoneManifest.Spot arrival = record.arrival();
        AABB box = new AABB(frame.corner(), frame.end().offset(1, 1, 1));
        for (Entity entity : level.getEntities((Entity) null, box, one -> one instanceof net.minecraft.world.entity.LivingEntity
                && !one.isPassenger() && !one.isSpectator() && !level.noCollision(one))) {
            double y = Math.floor(entity.getY());
            while (y < level.getMaxBuildHeight() && !level.noCollision(entity,
                    entity.getBoundingBox().move(0, y - entity.getY(), 0))) y++;
            if (y - entity.getY() > MAX_LIFT && level.isLoaded(BlockPos.containing(arrival.x(), arrival.y(), arrival.z()))) {
                entity.teleportTo(arrival.x(), arrival.y(), arrival.z());
            } else {
                entity.teleportTo(entity.getX(), y, entity.getZ());
            }
            entity.resetFallDistance();
        }
    }

    private void finish() throws Exception {
        placeEntities();
        ValidationResult result = StoryNpcsCommands.reloadDefinitions(level.getServer(), mod);
        if (!result.isValid()) StoryNpcs.LOGGER.warn("The definitions have errors:\n{}", result.formatReport(10));
        Set<NamespacedId> unknown = new LinkedHashSet<>();
        int people = 0;
        for (ZoneManifest.Person person : contents.people()) {
            if (mod.getRegistry().getNpc(person.npc()).isEmpty()) unknown.add(person.npc());
            else if (spawn(person)) people++;
        }
        record = record.in(PlacedZone.Phase.STANDING);
        placed.save(record);
        int shown = people;
        source.sendSuccess(() -> ZoneCommands.finished(record, shown), true);
        if (!unknown.isEmpty()) source.sendFailure(text("unknown_npcs", join(unknown)));
        if (!unknownBlocks.isEmpty()) source.sendFailure(text("unknown_blocks", join(unknownBlocks)));
    }

    private static String join(java.util.Collection<?> names) {
        return String.join(", ", names.stream().limit(10).map(String::valueOf).toList());
    }

    private boolean spawn(ZoneManifest.Person person) {
        StoryNpcEntity npc = StoryNpcRegistry.STORY_NPC.get().create(level);
        if (npc == null) return false;
        Vec3 pos = frame.point(person.x(), person.y(), person.z());
        float yaw = frame.yaw(person.yaw());
        npc.setPos(pos);
        npc.setYRot(yaw);
        npc.setYHeadRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setDefinitionId(person.npc().toString());
        npc.setStartPosition(npc.blockPosition());
        npc.addTag(record.tag());
        return level.addFreshEntity(npc);
    }

    /** The game knows best how to turn pictures and item frames, so it does it as for its own structures. */
    private void placeEntities() throws IOException {
        if (zone.entities().length == 0) return;
        CompoundTag file;
        try (var in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(zone.entities())))) {
            file = NbtIo.read(in, new NbtAccounter(64L * 1024 * 1024));
        }
        ListTag entities = new ListTag();
        for (Tag one : file.getList("entities", Tag.TAG_COMPOUND)) {
            CompoundTag entity = (CompoundTag) one.copy();
            CompoundTag data = entity.getCompound("nbt");
            data.remove("UUID");
            ListTag tags = data.getList("Tags", Tag.TAG_STRING).copy();
            tags.removeIf(tag -> tag.getAsString().startsWith("storynpcs_zone."));
            tags.add(StringTag.valueOf(record.tag()));
            data.put("Tags", tags);
            entities.add(entity);
        }
        CompoundTag structure = new CompoundTag();
        ListTag size = new ListTag();
        for (int side : new int[]{blocks.width(), blocks.height(), blocks.length()}) {
            size.add(net.minecraft.nbt.IntTag.valueOf(side));
        }
        structure.put("size", size);
        structure.put("palette", new ListTag());
        structure.put("blocks", new ListTag());
        structure.put("entities", entities);
        StructureTemplate template = new StructureTemplate();
        template.load(BuiltInRegistries.BLOCK.asLookup(), structure);
        BlockPos origin = frame.block(0, 0, 0);
        template.placeInWorld(level, origin, origin, new StructurePlaceSettings().setRotation(rotation()),
                level.getRandom(), 2);
    }

    @Override
    public void failed(Component reason) { source.sendFailure(reason); }

    @Override
    public void close() { hold.close(); }
}
