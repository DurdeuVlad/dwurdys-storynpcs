package com.storynpcs.dungeon;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonPerson;
import com.storynpcs.domain.dungeon.DungeonRoom;
import com.storynpcs.domain.dungeon.DungeonSerde;
import com.storynpcs.domain.dungeon.DungeonSpot;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.worldevent.EventForce;
import com.storynpcs.zone.ChunkHold;
import com.storynpcs.zone.WorldCopy;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Where owners build their dungeons: one copy of each, in which nothing moves and nobody dies. Saving it
 * is what the next parties get.
 */
public final class Workshop {

    private static final String KEY = RunScreen.KEY + "build.";
    /** As many blocks as one building may have. */
    public static final long MAX_BLOCKS = 1L << 20;
    /** A mob or NPC that stands still only because somebody builds here. */
    private static final String HELD = "storynpcs:held";
    /** Where the game saves what mods say about an entity. */
    private static final String PERSISTENT = "NeoForgeData";
    private static final int STARTER_SIZE = 17;
    private static final int STARTER_HEIGHT = 5;

    /** Writes the changed dungeon as whoever asked for it. */
    public interface Saver {
        /** @return why it was not saved */
        Optional<Component> save(Dungeon dungeon);
    }

    /** A building site that is on its way. */
    private static final class Opening {
        final Dungeon dungeon;
        final List<UUID> visitors = new ArrayList<>();
        final CompletableFuture<Building> building;
        @Nullable Copy copy;
        @Nullable ServerLevel level;
        @Nullable Copying copying;

        private Opening(Dungeon dungeon, CompletableFuture<Building> building) {
            this.dungeon = dungeon;
            this.building = building;
        }
    }

    /** @param closes whether the site goes away afterwards */
    private record Saving(Copy copy, ServerLevel level, ChunkHold hold, Saver saver, boolean closes, @Nullable UUID player) {}

    private final StoryNpcs mod;
    private final Dungeons dungeons;
    private final List<Opening> openings = new ArrayList<>();
    private final List<Saving> savings = new ArrayList<>();

    Workshop(StoryNpcs mod, Dungeons dungeons) {
        this.mod = mod;
        this.dungeons = dungeons;
    }

    void clear() {
        openings.clear();
        savings.clear();
    }

    /** While the server stops. Sites that were ready stay as they are. */
    void close() {
        for (Opening one : openings) {
            if (one.copying != null) one.copying.close();
            if (one.copy != null) one.copy.use = Copy.Use.FREE;
        }
        savings.forEach(one -> one.hold().close());
        clear();
    }

    // ---- which site ----

    private Optional<Copy> siteOf(NamespacedId dungeon) {
        return dungeons.copies().stream().filter(copy -> copy.use == Copy.Use.EDIT && dungeon.equals(copy.dungeon)).findFirst();
    }

    public boolean isOpen(NamespacedId dungeon) { return siteOf(dungeon).isPresent(); }

    @Nullable Copy siteAt(Level level, BlockPos at) {
        if (!(level instanceof ServerLevel here) || !DungeonLand.isDungeon(level)) return null;
        for (Copy copy : dungeons.copies()) {
            if (copy.isOnLand(at.getX(), at.getZ()) && here == DungeonLand.level(here.getServer(), copy.sky)
                    && (copy.use == Copy.Use.EDIT || isBeingBuilt(copy))) return copy;
        }
        return null;
    }

    private boolean isBeingBuilt(Copy copy) { return openings.stream().anyMatch(one -> one.copy == copy); }

    /** The dungeon that is built where somebody stands. */
    public Optional<NamespacedId> dungeonAt(Level level, BlockPos at) {
        return Optional.ofNullable(siteAt(level, at)).map(copy -> copy.dungeon);
    }

    // ---- a new dungeon ----

    /** A small room with a few enemies and a chest, which can be played at once and is meant to be changed. */
    public static Building startSmall(Dungeon dungeon) {
        int size = STARTER_SIZE, height = STARTER_HEIGHT;
        List<String> palette = List.of("minecraft:air", "minecraft:stone_bricks", "minecraft:mossy_stone_bricks",
                "minecraft:lantern", "minecraft:chiseled_stone_bricks");
        int[] cells = new int[size * height * size];
        for (int y = 0; y < height; y++) {
            for (int z = 0; z < size; z++) {
                for (int x = 0; x < size; x++) {
                    boolean wall = x == 0 || z == 0 || x == size - 1 || z == size - 1;
                    boolean corner = (x == 1 || x == size - 2) && (z == 1 || z == size - 2);
                    int block = y == 0 || wall ? (x * 7 + y * 5 + z * 3) % 11 == 0 ? 2 : 1 : corner && y == 1 ? 3 : 0;
                    if (y == 0 && x == size / 2 && z == size - 4) block = 4;
                    cells[(y * size + z) * size + x] = block;
                }
            }
        }
        int from = DungeonLand.SIZE / 2 - size / 2, floor = DungeonLand.FLOOR;
        double middle = from + size / 2.0;
        dungeon.setCorner(new EventPoint(from, floor, from));
        dungeon.setArrival(new DungeonSpot(middle, floor + 1, from + 2.5, 0));
        dungeon.setChest(new DungeonSpot(middle, floor + 1, from + size - 3.5, 180));
        DungeonRoom room = new DungeonRoom();
        room.setArea(new RegionArea(from, floor, from, from + size - 1, floor + height, from + size - 1));
        room.setEnemies(List.of(new EventSquad(NamespacedId.of("minecraft:zombie"), 5)));
        dungeon.setRooms(List.of(room));
        return new Building(new Schematic(dungeon.getName(), size, height, size, palette, cells, List.of(), List.of()), new byte[0]);
    }

    /** The small room for a dungeon that was made without a building, as in the editor. */
    public void buildFirst(NamespacedId id) {
        DungeonBuildings files = dungeons.buildings();
        Dungeon dungeon = mod.getRegistry().getDungeon(id).orElse(null);
        if (files == null || dungeon == null || files.has(id)) return;
        Dungeon small = DungeonSerde.copy(dungeon);
        Building building = startSmall(small);
        // Whoever wrote other places into the file has another building in mind.
        if (!small.getCorner().equals(dungeon.getCorner())) return;
        try {
            files.write(id, building);
        } catch (IOException e) {
            StoryNpcs.LOGGER.error("The building of the dungeon {} could not be written", id, e);
        }
    }

    /**
     * A copy of something that stands in the world already, with everybody in it.
     *
     * @param feet where players arrive if it is in the box, otherwise they arrive in its middle
     * @throws IllegalArgumentException when it is too big, in words for the author
     */
    public static Building startFrom(Dungeon dungeon, ServerLevel level, RegionArea box, Vec3 feet, float yaw) throws IOException {
        BlockPos corner = new BlockPos(box.x1(), Math.max(box.y1(), level.getMinBuildHeight()), box.z1());
        BlockPos end = new BlockPos(box.x2(), Math.min(box.y2(), level.getMaxBuildHeight() - 1), box.z2());
        checkSize(corner, end);
        int width = end.getX() - corner.getX() + 1, length = end.getZ() - corner.getZ() + 1;
        int height = end.getY() - corner.getY() + 1;
        int y = Math.min(DungeonLand.FLOOR, 576 - height);
        int x = (DungeonLand.SIZE - width) / 2, z = (DungeonLand.SIZE - length) / 2;
        Vec3 moves = new Vec3(x - corner.getX(), y - corner.getY(), z - corner.getZ());
        dungeon.setCorner(new EventPoint(x, y, z));
        Vec3 at = WorldCopy.isInside(BlockPos.containing(feet), corner, end) ? feet
                : new Vec3(corner.getX() + width / 2.0, corner.getY() + 1, corner.getZ() + length / 2.0);
        dungeon.setArrival(spot(at.add(moves), yaw));
        dungeon.setPeople(people(level, corner, end, moves, List.of()));
        return new Building(WorldCopy.blocks(level, dungeon.getName(), corner, end), entities(level, corner, end));
    }

    /** @throws IllegalArgumentException in words for the author */
    private static void checkSize(BlockPos corner, BlockPos end) {
        long width = end.getX() - corner.getX() + 1, height = end.getY() - corner.getY() + 1, length = end.getZ() - corner.getZ() + 1;
        if (width > DungeonLand.SIZE || length > DungeonLand.SIZE || width * height * length > MAX_BLOCKS) {
            throw new IllegalArgumentException("the building is " + width + " x " + height + " x " + length
                    + " blocks; at most " + DungeonLand.SIZE + " to each side and " + MAX_BLOCKS + " in all are possible");
        }
    }

    /** Writes a dungeon together with its building. @return why that was not possible */
    public Optional<Component> write(Dungeon dungeon, Building building, Saver saver) {
        DungeonBuildings files = dungeons.buildings();
        if (files == null) return Optional.of(text("no_world"));
        Dungeon before = mod.getRegistry().getDungeon(dungeon.getId()).orElse(null);
        Optional<Component> problem = saver.save(dungeon);
        if (problem.isPresent()) return problem;
        try {
            files.write(dungeon.getId(), building);
            return Optional.empty();
        } catch (IOException | RuntimeException e) {
            StoryNpcs.LOGGER.error("The building of the dungeon {} could not be written", dungeon.getId(), e);
            // The places in the file belong to the old building.
            if (before != null) saver.save(before);
            return Optional.of(text("not_written", String.valueOf(e.getMessage())));
        }
    }

    // ---- going there ----

    /** Brings a player to where a dungeon is built, and makes that place first if it has to. @return why not */
    public Optional<Component> visit(ServerPlayer player, Dungeon dungeon) {
        ServerLevel level = DungeonLand.level(player.server, dungeon.getSky());
        if (level == null) return Optional.of(PlayerText.of(RunScreen.KEY + "no_dimension"));
        Copy site = siteOf(dungeon.getId()).orElse(null);
        if (site != null) {
            enter(player, site, dungeon);
            return Optional.empty();
        }
        Opening opening = openings.stream().filter(one -> one.dungeon.getId().equals(dungeon.getId())).findFirst().orElse(null);
        if (opening == null) {
            DungeonBuildings files = dungeons.buildings();
            if (files == null) return Optional.of(text("no_world"));
            Dungeon file = DungeonSerde.copy(dungeon);
            Building small = files.has(dungeon.getId()) ? null : startSmall(DungeonSerde.copy(dungeon));
            opening = new Opening(file, small != null ? CompletableFuture.completedFuture(small)
                    : CompletableFuture.supplyAsync(() -> {
                        try {
                            return files.read(file.getId());
                        } catch (IOException e) {
                            throw new CompletionException(e);
                        }
                    }, Util.ioPool()));
            openings.add(opening);
        }
        if (!opening.visitors.contains(player.getUUID())) opening.visitors.add(player.getUUID());
        player.sendSystemMessage(text("opening", dungeon.getName()).withStyle(ChatFormatting.GRAY));
        return Optional.empty();
    }

    private void enter(ServerPlayer player, Copy site, Dungeon dungeon) {
        ServerLevel level = DungeonLand.level(player.server, site.sky);
        if (level == null) return;
        dungeons.rememberHome(player);
        DungeonSpot at = dungeon.getArrival();
        Vec3 place = at != null ? site.place(at.x(), at.y(), at.z())
                : site.place(DungeonLand.SIZE / 2.0, DungeonLand.FLOOR + 1, DungeonLand.SIZE / 2.0);
        Move.to(player, level, place, at == null ? 0 : at.yaw(), 0);
        String id = dungeon.getId().toString();
        player.sendSystemMessage(text("welcome", dungeon.getName()).withStyle(ChatFormatting.GOLD).append("\n")
                .append(button("save", "/storynpcs dungeon save " + id)).append(" ")
                .append(button("settings", "/storynpcs dungeon edit " + id)).append(" ")
                .append(button("leave", "/storynpcs dungeon leave")));
    }

    /** Something to click in the chat. */
    public static MutableComponent button(String key, String command) {
        return Component.literal("[").append(text("button." + key)).append("]").withStyle(style -> style
                .withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
    }

    // ---- time goes on ----

    void tick(MinecraftServer server, long nanos) {
        if (!openings.isEmpty() && goOn(server, openings.getFirst(), nanos)) openings.removeFirst();
        for (Saving one : List.copyOf(savings)) {
            if (!one.hold().isLoaded()) continue;
            savings.remove(one);
            Optional<Component> problem;
            try {
                problem = saveNow(one);
            } finally {
                one.hold().close();
            }
            ServerPlayer player = one.player() == null ? null : server.getPlayerList().getPlayer(one.player());
            if (problem.isPresent()) {
                if (player != null) player.sendSystemMessage(problem.get().copy().withStyle(ChatFormatting.RED));
                else StoryNpcs.LOGGER.warn("The dungeon {} was not saved: {}", one.copy().dungeon, problem.get().getString());
            } else if (one.closes()) {
                closeSite(one.copy(), one.level());
            }
        }
    }

    /** @return whether it is over, one way or the other */
    private boolean goOn(MinecraftServer server, Opening one, long nanos) {
        if (!one.building.isDone()) return false;
        try {
            if (one.copying == null) {
                Building building = one.building.join();
                one.level = DungeonLand.level(server, one.dungeon.getSky());
                if (one.level == null) throw new IllegalStateException("its dimension is missing");
                // Not a site before it is complete: if the server stops now, half a building is nothing to go on with.
                one.copy = dungeons.take(one.dungeon, Copy.Use.PLAY, one.visitors.isEmpty() ? null : one.visitors.getFirst());
                one.copying = new Copying(one.level, one.copy, one.dungeon, building);
            }
            if (!one.copying.go(nanos)) return false;
            fill(one, one.building.join());
        } catch (RuntimeException | IOException e) {
            StoryNpcs.LOGGER.error("The dungeon {} cannot be opened", one.dungeon.getId(), e);
            if (one.copying != null) one.copying.close();
            if (one.copy != null) one.copy.use = Copy.Use.FREE;
            for (UUID who : one.visitors) {
                ServerPlayer player = server.getPlayerList().getPlayer(who);
                if (player != null) Entrance.refuse(player, PlayerText.of(RunScreen.KEY + "damaged", one.dungeon.getName()));
            }
            return true;
        }
        one.copy.use = Copy.Use.EDIT;
        for (UUID who : one.visitors) {
            ServerPlayer player = server.getPlayerList().getPlayer(who);
            if (player != null) enter(player, one.copy, one.dungeon);
        }
        one.copying.close();
        dungeons.save();
        return true;
    }

    /** Everybody who belongs into the building, standing still. */
    private void fill(Opening one, Building building) throws IOException {
        Dungeon file = one.dungeon;
        ServerLevel level = one.level;
        EventPoint corner = file.getCorner();
        WorldCopy.placeEntities(level, one.copy.block(corner.x(), corner.y(), corner.z()), new Vec3i(building.blocks().width(),
                building.blocks().height(), building.blocks().length()), WorldCopy.readEntities(building.entities()), Rotation.NONE);
        for (DungeonPerson person : file.getPeople()) {
            if (!(EventForce.create(mod, level, person.getNpc()) instanceof StoryNpcEntity npc) || npc.getDefinition().isEmpty()) {
                StoryNpcs.LOGGER.warn("The dungeon {} has the NPC {}, which does not exist", file.getId(), person.getNpc());
                continue;
            }
            Vec3 at = one.copy.place(person.getAt().x(), person.getAt().y(), person.getAt().z());
            npc.moveTo(at.x, at.y, at.z, person.getAt().yaw(), 0);
            npc.setYHeadRot(person.getAt().yaw());
            npc.setYBodyRot(person.getAt().yaw());
            npc.setStartPosition(npc.blockPosition());
            level.addFreshEntity(npc);
        }
    }

    /** Nobody walks around while somebody builds. */
    static void hold(Mob mob) {
        mob.setPersistenceRequired();
        if (mob.isNoAi()) return;
        mob.setNoAi(true);
        mob.getPersistentData().putBoolean(HELD, true);
    }

    /** Whether somebody at a site is safe from what the world does. Whoever builds can still take them away. */
    boolean isSafe(LivingEntity victim, net.minecraft.world.damagesource.DamageSource source) {
        return !(victim instanceof Player) && !(source.getEntity() instanceof Player)
                && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)
                && siteAt(victim.level(), victim.blockPosition()) != null;
    }

    // ---- saving ----

    /** Writes what stands there now; the answer comes when the land is loaded. @return why not */
    public Optional<Component> save(MinecraftServer server, NamespacedId dungeon, Saver saver, boolean closes, @Nullable ServerPlayer player) {
        Copy copy = siteOf(dungeon).orElse(null);
        ServerLevel level = copy == null ? null : DungeonLand.level(server, copy.sky);
        if (level == null) return Optional.of(text("not_open"));
        if (savings.stream().anyMatch(one -> one.copy() == copy)) return Optional.of(text("being_saved"));
        lookAround(level, copy);
        if (copy.built == null) return Optional.of(text("empty"));
        ChunkHold hold = new ChunkHold(level);
        RegionArea box = copy.inWorld(copy.built);
        ChunkPos.rangeClosed(new ChunkPos(box.x1() >> 4, box.z1() >> 4), new ChunkPos(box.x2() >> 4, box.z2() >> 4)).forEach(hold::add);
        savings.add(new Saving(copy, level, hold, saver, closes, player == null ? null : player.getUUID()));
        return Optional.empty();
    }

    /** Commands and other mods build without telling anybody. */
    private static void lookAround(ServerLevel level, Copy copy) {
        ChunkPos first = new ChunkPos(copy.corner());
        for (int x = 0; x < DungeonLand.SIZE >> 4; x++) {
            for (int z = 0; z < DungeonLand.SIZE >> 4; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(first.x + x, first.z + z);
                if (chunk != null) grow(copy, chunk);
            }
        }
    }

    /** Before a chunk of a site is forgotten. */
    void onUnload(ServerLevel level, LevelChunk chunk) {
        Copy copy = siteAt(level, chunk.getPos().getWorldPosition());
        if (copy != null) grow(copy, chunk);
    }

    /** By whole parts of the chunk; saving looks closer. */
    private static void grow(Copy copy, LevelChunk chunk) {
        BlockPos at = chunk.getPos().getWorldPosition().subtract(copy.corner());
        if (at.getX() < 0 || at.getZ() < 0 || at.getX() >= DungeonLand.SIZE || at.getZ() >= DungeonLand.SIZE) return;
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            if (sections[i].hasOnlyAir()) continue;
            int y = chunk.getSectionYFromSectionIndex(i) << 4;
            copy.grow(new RegionArea(at.getX(), y, at.getZ(), at.getX() + 15, y + 15, at.getZ() + 15));
        }
    }

    /** The smallest box around every block that is not air, in the world; null when there is none. */
    private static @Nullable RegionArea closer(ServerLevel level, RegionArea box) {
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int cx = box.x1() >> 4; cx <= box.x2() >> 4; cx++) {
            for (int cz = box.z1() >> 4; cz <= box.z2() >> 4; cz++) {
                LevelChunk chunk = level.getChunk(cx, cz);
                for (int i = 0; i < chunk.getSectionsCount(); i++) {
                    LevelChunkSection section = chunk.getSection(i);
                    int bottom = chunk.getSectionYFromSectionIndex(i) << 4;
                    if (section.hasOnlyAir() || bottom > box.y2() || bottom + 15 < box.y1()) continue;
                    for (int cell = 0; cell < 4096; cell++) {
                        int x = cell & 15, z = cell >> 4 & 15, y = cell >> 8;
                        if (section.getBlockState(x, y, z).isAir()) continue;
                        pos.set((cx << 4) + x, bottom + y, (cz << 4) + z);
                        if (!box.contains(pos.getX(), pos.getY(), pos.getZ())) continue;
                        low[0] = Math.min(low[0], pos.getX());
                        low[1] = Math.min(low[1], pos.getY());
                        low[2] = Math.min(low[2], pos.getZ());
                        high[0] = Math.max(high[0], pos.getX());
                        high[1] = Math.max(high[1], pos.getY());
                        high[2] = Math.max(high[2], pos.getZ());
                    }
                }
            }
        }
        return low[0] > high[0] ? null : new RegionArea(low[0], low[1], low[2], high[0], high[1], high[2]);
    }

    private Optional<Component> saveNow(Saving one) {
        Copy copy = one.copy();
        ServerLevel level = one.level();
        Dungeon now = mod.getRegistry().getDungeon(copy.dungeon).orElse(null);
        if (now == null) return Optional.of(PlayerText.of(RunScreen.KEY + "gone"));
        RegionArea box = closer(level, copy.inWorld(copy.built));
        if (box == null) return Optional.of(text("empty"));
        BlockPos corner = new BlockPos(box.x1(), box.y1(), box.z1()), end = new BlockPos(box.x2(), box.y2(), box.z2());
        Dungeon changed = DungeonSerde.copy(now);
        Building building;
        try {
            checkSize(corner, end);
            Vec3 moves = Vec3.atLowerCornerOf(copy.corner()).reverse();
            changed.setCorner(new EventPoint(corner.getX() + moves.x, corner.getY(), corner.getZ() + moves.z));
            // Somebody may float a little above the highest block.
            changed.setPeople(people(level, corner.offset(-1, -1, -1), end.offset(1, 3, 1), moves, now.getPeople()));
            building = new Building(WorldCopy.blocks(level, now.getName(), corner, end), entities(level, corner, end.above(3)));
        } catch (IllegalArgumentException | IOException e) {
            return Optional.of(text("not_written", String.valueOf(e.getMessage())));
        }
        Optional<Component> problem = write(changed, building, one.saver());
        if (problem.isPresent()) return problem;
        copy.built = new RegionArea(box.x1() - copy.corner().getX(), box.y1(), box.z1() - copy.corner().getZ(),
                box.x2() - copy.corner().getX(), box.y2(), box.z2() - copy.corner().getZ());
        dungeons.save();
        ServerPlayer player = one.player() == null ? null : level.getServer().getPlayerList().getPlayer(one.player());
        if (player != null) {
            player.sendSystemMessage(text("saved", now.getName(), building.blocks().width(), building.blocks().height(),
                    building.blocks().length(), changed.getPeople().size()).withStyle(ChatFormatting.GREEN));
            for (Component hint : hints(changed)) player.sendSystemMessage(hint.copy().withStyle(ChatFormatting.YELLOW));
        }
        return Optional.empty();
    }

    /** What an owner may have forgotten. */
    public List<Component> hints(Dungeon dungeon) {
        List<Component> hints = new ArrayList<>();
        dungeons.entrance().problem(dungeon).ifPresent(hints::add);
        if (dungeon.getRooms().isEmpty()) hints.add(text("hint.no_rooms", dungeon.getId().toString()));
        if (dungeon.getRewards().isEmpty() && dungeon.getDifficulties().stream().allMatch(one -> one.getRewards().isEmpty())) {
            hints.add(text("hint.no_rewards", dungeon.getId().toString()));
        }
        return hints;
    }

    private static byte[] entities(ServerLevel level, BlockPos corner, BlockPos end) throws IOException {
        return WorldCopy.entities(level, corner, end, one -> !(one instanceof StoryNpcEntity) && WorldCopy.belongsToThePlace(one),
                Workshop::release);
    }

    /** What was held only while somebody built moves again in the dungeon. */
    private static CompoundTag release(CompoundTag entity) {
        CompoundTag own = entity.getCompound(PERSISTENT);
        if (own.getBoolean(HELD)) {
            entity.remove("NoAI");
            own.remove(HELD);
        }
        return entity;
    }

    /** The NPCs in a box; what was said about those who stood there before stays. */
    private static List<DungeonPerson> people(ServerLevel level, BlockPos corner, BlockPos end, Vec3 moves, List<DungeonPerson> before) {
        List<DungeonPerson> known = new ArrayList<>(before), people = new ArrayList<>();
        for (StoryNpcEntity npc : level.getEntitiesOfClass(StoryNpcEntity.class, AABB.encapsulatingFullBlocks(corner, end))) {
            var definition = npc.getDefinition();
            if (!npc.isAlive() || definition.isEmpty()) continue;
            NamespacedId id = definition.get().getId();
            DungeonSpot at = spot(npc.position().add(moves), npc.getYRot());
            DungeonPerson old = known.stream().filter(one -> id.equals(one.getNpc()))
                    .min(Comparator.comparingDouble(one -> distance(one.getAt(), at))).orElse(null);
            known.remove(old);
            people.add(old == null ? new DungeonPerson(id, at) : old.movedTo(at));
        }
        people.sort(Comparator.comparing((DungeonPerson one) -> one.getNpc().toString())
                .thenComparingDouble(one -> one.getAt().x()).thenComparingDouble(one -> one.getAt().z()));
        return people;
    }

    private static double distance(DungeonSpot one, DungeonSpot other) {
        return new Vec3(one.x(), one.y(), one.z()).distanceToSqr(other.x(), other.y(), other.z());
    }

    /** With numbers that are readable in the file. */
    public static DungeonSpot spot(Vec3 at, float yaw) {
        return new DungeonSpot(Math.round(at.x * 100) / 100.0, Math.round(at.y * 100) / 100.0, Math.round(at.z * 100) / 100.0, Math.round(yaw));
    }

    // ---- closing ----

    /** Takes the site away; what was not saved is lost. @return false when there is none */
    public boolean discard(MinecraftServer server, NamespacedId dungeon) {
        Copy copy = siteOf(dungeon).orElse(null);
        ServerLevel level = copy == null ? null : DungeonLand.level(server, copy.sky);
        if (level == null || savings.stream().anyMatch(one -> one.copy() == copy)) return false;
        closeSite(copy, level);
        return true;
    }

    private void closeSite(Copy copy, ServerLevel level) {
        for (ServerPlayer player : List.copyOf(level.players())) {
            if (copy.isOnLand(player.getX(), player.getZ())) dungeons.bringHome(player);
        }
        lookAround(level, copy);
        if (copy.built != null) Copying.clear(level, copy.inWorld(copy.built));
        copy.use = Copy.Use.FREE;
        dungeons.save();
    }

    private static MutableComponent text(String key, Object... args) { return PlayerText.of(KEY + key, args); }
}
