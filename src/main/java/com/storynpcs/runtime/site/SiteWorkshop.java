package com.storynpcs.runtime.site;

import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.site.Site;
import com.storynpcs.dungeon.Move;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.zone.ChunkHold;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Where owners build the looks of a site: a dimension of its own, in which the place stands at the same
 * coordinates as in the world, with a little of the land around it. Nothing they do there touches the world.
 */
public final class SiteWorkshop {

    /** Apart from the rest, because the registries of this version only load inside the game, see DungeonLand. */
    public static final class Keys {
        public static final ResourceKey<Level> SITES =
                ResourceKey.create(Registries.DIMENSION, new ResourceLocation(StoryNpcs.MOD_ID, "sites"));

        private Keys() {}
    }

    private static final String KEY = "command.storynpcs.site.build.";
    /** How much of the world around stands there too, so that a street can be built on to the next. */
    private static final int SCENERY = 16;
    private static final String HOME = "storynpcs:site_home";
    private static final String DATA = "storynpcs_sites";
    /** Below the lowest block of the place. */
    private static final int DEEP = 24;

    /** A look that is being built. */
    static final class Place {
        final NamespacedId site;
        final String look;
        /** As it was when the place was opened: what is saved. */
        final RegionArea area;
        /** With the land around. */
        final RegionArea box;
        /** Whether everything is there; what is not gets emptied after a restart. */
        boolean ready;

        Place(NamespacedId site, String look, RegionArea area, RegionArea box) {
            this.site = site;
            this.look = look;
            this.area = area;
            this.box = box;
        }
    }

    /** What must be known after a restart. */
    private static final class Places extends SavedData {
        final List<Place> all = new ArrayList<>();

        static Places read(CompoundTag tag) {
            Places places = new Places();
            for (Tag one : tag.getList("places", Tag.TAG_COMPOUND)) {
                CompoundTag entry = (CompoundTag) one;
                NamespacedId site = NamespacedId.parse(entry.getString("site")).orElse(null);
                if (site == null || entry.getIntArray("area").length != 6 || entry.getIntArray("box").length != 6) continue;
                Place place = new Place(site, entry.getString("look"), area(entry.getIntArray("area")), area(entry.getIntArray("box")));
                place.ready = entry.getBoolean("ready");
                places.all.add(place);
            }
            return places;
        }

        private static RegionArea area(int[] at) { return new RegionArea(at[0], at[1], at[2], at[3], at[4], at[5]); }

        private static int[] numbers(RegionArea area) {
            return new int[] {area.x1(), area.y1(), area.z1(), area.x2(), area.y2(), area.z2()};
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            for (Place place : all) {
                CompoundTag entry = new CompoundTag();
                entry.putString("site", place.site.toString());
                entry.putString("look", place.look);
                entry.putIntArray("area", numbers(place.area));
                entry.putIntArray("box", numbers(place.box));
                entry.putBoolean("ready", place.ready);
                list.add(entry);
            }
            tag.put("places", list);
            return tag;
        }
    }

    private static final class Job {
        final Place place;
        final SiteJob work;
        final boolean opens;
        final List<UUID> visitors = new ArrayList<>();

        Job(Place place, SiteJob work, boolean opens) {
            this.place = place;
            this.work = work;
            this.opens = opens;
        }
    }

    /**
     * Blocks that are on their way into a file, as soon as the land is loaded.
     *
     * @param place  the building place they come from; null when they come from the world
     * @param from   where the lowest corner of the area lies in {@code level}
     * @param same   whether blocks that are the same in the world are left to the world
     */
    private record Saving(NamespacedId site, String look, RegionArea area, ServerLevel level, BlockPos from, ServerLevel world,
                          boolean same, @Nullable Place place, boolean closes, List<ChunkHold> holds, @Nullable UUID player) {}

    private final StoryNpcs mod;
    private final Sites sites;
    private final List<Job> jobs = new ArrayList<>();
    private final List<Saving> savings = new ArrayList<>();
    private @Nullable Places places;

    SiteWorkshop(StoryNpcs mod, Sites sites) {
        this.mod = mod;
        this.sites = sites;
    }

    public static boolean isWorkshop(Level level) { return level.dimension() == Keys.SITES; }

    void clear() {
        jobs.clear();
        savings.clear();
        places = null;
    }

    /** While the server stops. What is only half there is emptied after the next start. */
    public void close() {
        jobs.forEach(job -> job.work.close());
        savings.forEach(one -> one.holds().forEach(ChunkHold::close));
        clear();
    }

    private @Nullable Places places(MinecraftServer server) {
        if (places != null) return places;
        ServerLevel level = server.getLevel(Keys.SITES);
        if (level == null) return null;
        places = level.getDataStorage().computeIfAbsent(Places::read, Places::new, DATA);
        for (Place place : List.copyOf(places.all)) {
            if (!place.ready) jobs.add(new Job(place, new SiteJob(level, place.box, null, null), false));
        }
        return places;
    }

    // ---- going there ----

    /** The place that is open for a look, or for anything else that is in its way. */
    private Optional<Place> find(MinecraftServer server, NamespacedId site, String look) {
        Places all = places(server);
        return all == null ? Optional.empty() : all.all.stream().filter(one -> one.site.equals(site) && one.look.equals(look)).findFirst();
    }

    /** The building place where somebody stands. */
    private @Nullable Place at(Level level, BlockPos pos) {
        Places all = level.getServer() == null || !isWorkshop(level) ? null : places(level.getServer());
        if (all == null) return null;
        return all.all.stream().filter(one -> pos.getX() >= one.box.x1() - SCENERY && pos.getX() <= one.box.x2() + SCENERY
                && pos.getZ() >= one.box.z1() - SCENERY && pos.getZ() <= one.box.z2() + SCENERY).findFirst().orElse(null);
    }

    /** What a player builds right now, for commands that name nothing. */
    public record Building(NamespacedId site, String look) {}

    public Optional<Building> buildingOf(ServerPlayer player) {
        return Optional.ofNullable(at(player.level(), player.blockPosition())).map(place -> new Building(place.site, place.look));
    }

    /** Every look that is being built, as "site look". */
    public List<Building> open(MinecraftServer server) {
        Places all = places(server);
        return all == null ? List.of() : all.all.stream().filter(place -> place.ready).map(place -> new Building(place.site, place.look)).toList();
    }

    /**
     * Brings a player to where a look is built, and makes that place first if it has to.
     *
     * @param start the look it begins with when it is new; null for its own blocks, or the world when it has none
     * @return why not
     */
    public Optional<Component> visit(ServerPlayer player, Site site, String look, @Nullable String start) {
        MinecraftServer server = player.server;
        ServerLevel level = server.getLevel(Keys.SITES);
        ServerLevel world = levelOf(server, site);
        Places all = places(server);
        if (level == null || all == null) return Optional.of(text("no_dimension"));
        if (world == null) return Optional.of(text("no_world", site.getDimension().toString()));
        Place place = find(server, site.getId(), look).orElse(null);
        if (place != null) {
            Job job = jobs.stream().filter(one -> one.place == place).findFirst().orElse(null);
            if (job != null && !job.opens) return Optional.of(text("closing"));
            if (job != null) {
                if (!job.visitors.contains(player.getUUID())) job.visitors.add(player.getUUID());
                return Optional.empty();
            }
            enter(player, level, place);
            return Optional.empty();
        }
        RegionArea area = site.getArea();
        if (area.y1() < level.getMinBuildHeight() || area.y2() >= level.getMaxBuildHeight()) {
            return Optional.of(text("too_high", level.getMinBuildHeight(), level.getMaxBuildHeight() - 1));
        }
        RegionArea box = new RegionArea(area.x1() - SCENERY, Math.max(level.getMinBuildHeight(), area.y1() - SCENERY), area.z1() - SCENERY,
                area.x2() + SCENERY, Math.min(level.getMaxBuildHeight() - 1, area.y2() + SCENERY), area.z2() + SCENERY);
        for (Place other : all.all) {
            if (touch(other.box, box)) return Optional.of(text("in_the_way", other.site.toString(), other.look));
        }
        String first = start != null ? start : look;
        Place made = new Place(site.getId(), look, area, box);
        all.all.add(made);
        all.setDirty();
        Job job = new Job(made, new SiteJob(level, box, world, sites.blocks(server, site.getId(), first)), true);
        job.visitors.add(player.getUUID());
        jobs.add(job);
        player.sendSystemMessage(text("opening", site.getName(), site.shownName(look)).withStyle(ChatFormatting.GRAY));
        return Optional.empty();
    }

    private static @Nullable ServerLevel levelOf(MinecraftServer server, Site site) {
        ResourceLocation name = ResourceLocation.tryParse(site.getDimension().toString());
        return name == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, name));
    }

    /** With room for the players between two places. */
    private static boolean touch(RegionArea one, RegionArea other) {
        return one.x1() - 2 * SCENERY <= other.x2() && other.x1() - 2 * SCENERY <= one.x2()
                && one.z1() - 2 * SCENERY <= other.z2() && other.z1() - 2 * SCENERY <= one.z2();
    }

    private void enter(ServerPlayer player, ServerLevel level, Place place) {
        boolean isInside = place.box.contains(player.getBlockX(), player.getBlockY(), player.getBlockZ());
        rememberHome(player);
        // Whoever stands in the place already sees it change around them.
        Vec3 at = isInside && free(level, player.blockPosition()) ? player.position() : standing(level, place);
        Move.to(player, level, at, player.getYRot(), player.getXRot());
        Site site = mod.getRegistry().getSite(place.site).orElse(null);
        player.sendSystemMessage(text("welcome", site == null ? place.site.toString() : site.getName(),
                site == null ? place.look : site.shownName(place.look)).withStyle(ChatFormatting.GOLD).append("\n")
                .append(button("save", "/storynpcs site save")).append(" ")
                .append(button("close", "/storynpcs site close")).append(" ")
                .append(button("discard", "/storynpcs site discard")).append(" ")
                .append(button("leave", "/storynpcs site leave")));
    }

    private static boolean free(ServerLevel level, BlockPos feet) {
        return level.isEmptyBlock(feet) && level.isEmptyBlock(feet.above());
    }

    /** On top of whatever stands in the middle, or on a block in the air when nothing does. */
    private static Vec3 standing(ServerLevel level, Place place) {
        int x = Math.floorDiv(place.area.x1() + place.area.x2(), 2), z = Math.floorDiv(place.area.z1() + place.area.z2(), 2);
        int y = place.box.y2();
        while (y > place.box.y1() && !level.getBlockState(new BlockPos(x, y, z)).isSolid()) y--;
        return new Vec3(x + 0.5, y + 1, z + 0.5);
    }

    /** Something to click in the chat. */
    public static MutableComponent button(String key, String command) {
        return Component.literal("[").append(text("button." + key)).append("]").withStyle(style -> style
                .withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
    }

    // ---- home ----

    private static void rememberHome(ServerPlayer player) {
        if (isWorkshop(player.level())) return;
        CompoundTag home = new CompoundTag();
        home.putString("dimension", player.level().dimension().location().toString());
        home.putDouble("x", player.getX());
        home.putDouble("y", player.getY());
        home.putDouble("z", player.getZ());
        CompoundTag kept = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        kept.put(HOME, home);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
    }

    /** Back to where the player came from, or to the spawn of the world. @return false when they are not here */
    public boolean leave(ServerPlayer player) {
        if (!isWorkshop(player.level())) return false;
        CompoundTag kept = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag home = kept.getCompound(HOME);
        kept.remove(HOME);
        ResourceLocation name = home.isEmpty() ? null : ResourceLocation.tryParse(home.getString("dimension"));
        ServerLevel level = name == null ? null : player.server.getLevel(ResourceKey.create(Registries.DIMENSION, name));
        if (level != null) {
            Move.to(player, level, new Vec3(home.getDouble("x"), home.getDouble("y"), home.getDouble("z")), player.getYRot(), player.getXRot());
        } else {
            ServerLevel overworld = player.server.overworld();
            Move.to(player, overworld, Vec3.atBottomCenterOf(overworld.getHeightmapPos(
                            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, overworld.getSharedSpawnPos())),
                    overworld.getSharedSpawnAngle(), 0);
        }
        return true;
    }

    // ---- what may be changed there ----

    /** The land around a place is only there to be looked at: it is not saved. */
    boolean isScenery(ServerLevel level, BlockPos pos) {
        if (!isWorkshop(level)) return false;
        Place place = at(level, pos);
        return place == null || !place.area.contains(pos.getX(), pos.getY(), pos.getZ());
    }

    // ---- time goes on ----

    void tick(MinecraftServer server) {
        Places all = places(server);
        if (all == null) return;
        long nanos = ServerSettings.DUNGEONS_BUILD_MILLISECONDS.get() * 1_000_000L;
        if (!jobs.isEmpty()) {
            Job job = jobs.get(0);
            if (goOn(server, all, job, nanos)) {
                job.work.close();
                jobs.remove(job);
            }
        }
        for (Saving one : List.copyOf(savings)) {
            boolean loaded = true;
            for (ChunkHold hold : one.holds()) loaded &= hold.isLoaded();
            if (!loaded) continue;
            savings.remove(one);
            try {
                write(server, all, one);
            } finally {
                one.holds().forEach(ChunkHold::close);
            }
        }
        ServerLevel level = server.getLevel(Keys.SITES);
        for (ServerPlayer player : List.copyOf(level.players())) {
            Place place = at(level, player.blockPosition());
            if (place == null) leave(player);
            else if (player.getY() < place.box.y1() - DEEP) Move.to(player, level, standing(level, place), player.getYRot(), 0);
        }
    }

    /** @return whether it is over, one way or the other */
    private boolean goOn(MinecraftServer server, Places all, Job job, long nanos) {
        try {
            if (!job.work.go(nanos)) return false;
        } catch (RuntimeException e) {
            StoryNpcs.LOGGER.error("The building place for the look '{}' of the site {} cannot be made", job.place.look, job.place.site, e);
            tell(server, job.visitors, text("not_opened", String.valueOf(e.getMessage())).withStyle(ChatFormatting.RED));
            if (job.opens) empty(server, job.place);
            return true;
        }
        if (job.opens) {
            job.place.ready = true;
            ServerLevel level = server.getLevel(Keys.SITES);
            for (UUID who : job.visitors) {
                ServerPlayer player = server.getPlayerList().getPlayer(who);
                if (player != null) enter(player, level, job.place);
            }
        } else {
            all.all.remove(job.place);
        }
        all.setDirty();
        return true;
    }

    private static void tell(MinecraftServer server, List<UUID> players, Component text) {
        for (UUID who : players) {
            ServerPlayer player = who == null ? null : server.getPlayerList().getPlayer(who);
            if (player != null) player.sendSystemMessage(text);
        }
    }

    private void empty(MinecraftServer server, Place place) {
        place.ready = false;
        places.setDirty();
        jobs.add(new Job(place, new SiteJob(server.getLevel(Keys.SITES), place.box, null, null), false));
    }

    // ---- saving ----

    /**
     * Writes what stands in a building place; the answer comes when the land is loaded.
     *
     * @param all    whether blocks that are the same in the world are kept in the look too
     * @param closes whether the place goes away afterwards
     * @return why not
     */
    public Optional<Component> save(ServerPlayer player, boolean all, boolean closes) {
        Place place = at(player.level(), player.blockPosition());
        if (place == null || !place.ready) return Optional.of(text("not_here"));
        if (savings.stream().anyMatch(one -> one.place() == place)) return Optional.of(text("being_saved"));
        Site site = mod.getRegistry().getSite(place.site).orElse(null);
        if (site == null || !place.area.equals(site.getArea())) return Optional.of(text("other_area"));
        ServerLevel world = levelOf(player.server, site);
        if (world == null) return Optional.of(text("no_world", site.getDimension().toString()));
        savings.add(new Saving(place.site, place.look, place.area, player.serverLevel(),
                new BlockPos(place.area.x1(), place.area.y1(), place.area.z1()), world, !all, place, closes,
                List.of(SiteJob.hold(player.serverLevel(), place.area), SiteJob.hold(world, place.area)), player.getUUID()));
        return Optional.empty();
    }

    /**
     * Makes a look of what stands somewhere now, completely: it stays so when the world changes.
     *
     * @param from the lowest corner of a box as large as the site
     */
    public Optional<Component> take(Site site, String look, ServerLevel level, BlockPos from, @Nullable ServerPlayer player) {
        RegionArea area = site.getArea();
        RegionArea box = new RegionArea(from.getX(), from.getY(), from.getZ(), from.getX() + area.x2() - area.x1(),
                from.getY() + area.y2() - area.y1(), from.getZ() + area.z2() - area.z1());
        savings.add(new Saving(site.getId(), look, area, level, from, level, false, null, false,
                List.of(SiteJob.hold(level, box)), player == null ? null : player.getUUID()));
        return Optional.empty();
    }

    private void write(MinecraftServer server, Places all, Saving one) {
        List<UUID> asker = one.player() == null ? List.of() : List.of(one.player());
        Site site = mod.getRegistry().getSite(one.site()).orElse(null);
        SiteFiles files = sites.files();
        if (site == null || files == null || site.look(one.look()).isEmpty() || !one.area().equals(site.getArea())) {
            tell(server, asker, text("other_area").withStyle(ChatFormatting.RED));
            return;
        }
        int[] own = {0};
        try {
            files.write(one.site(), one.look(), blocks(one, own));
        } catch (IOException | RuntimeException e) {
            StoryNpcs.LOGGER.error("The look '{}' of the site {} cannot be written", one.look(), one.site(), e);
            tell(server, asker, text("not_written", String.valueOf(e.getMessage())).withStyle(ChatFormatting.RED));
            return;
        }
        sites.reload();
        tell(server, asker, text(one.same() ? "saved" : "saved_all", site.getName(), site.shownName(one.look()), own[0])
                .withStyle(ChatFormatting.GREEN));
        if (one.closes() && one.place() != null && all.all.contains(one.place())) closePlace(server, one.place());
    }

    /** @param own gets the number of blocks that are not left to the world */
    private static Schematic blocks(Saving one, int[] own) {
        RegionArea area = one.area();
        int width = area.x2() - area.x1() + 1, height = area.y2() - area.y1() + 1, length = area.z2() - area.z1() + 1;
        int[] cells = new int[width * height * length];
        List<String> palette = new ArrayList<>(List.of(LookBlocks.WORLD));
        Map<BlockState, Integer> indexOf = new IdentityHashMap<>();
        List<Schematic.BlockEntityRecord> contents = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(), there = new BlockPos.MutableBlockPos();
        int at = 0;
        for (int y = 0; y < height; y++) {
            for (int z = 0; z < length; z++) {
                for (int x = 0; x < width; x++, at++) {
                    BlockState state = one.level().getBlockState(pos.setWithOffset(one.from(), x, y, z));
                    CompoundTag data = state.hasBlockEntity() ? SiteJob.contents(one.level(), pos) : null;
                    if (one.same()) {
                        there.set(area.x1() + x, area.y1() + y, area.z1() + z);
                        if (one.world().getBlockState(there) == state
                                && (data == null || data.equals(SiteJob.contents(one.world(), there)))) continue;
                    }
                    own[0]++;
                    cells[at] = indexOf.computeIfAbsent(state, added -> {
                        palette.add(BlockStateParser.serialize(added));
                        return palette.size() - 1;
                    });
                    if (data != null) {
                        contents.add(new Schematic.BlockEntityRecord(x, y, z,
                                String.valueOf(BlockEntityType.getKey(one.level().getBlockEntity(pos).getType())), data));
                    }
                }
            }
        }
        return new Schematic(one.look(), width, height, length, palette, cells, contents, List.of());
    }

    // ---- closing ----

    /** Takes the place away where a player stands; what was not saved is lost. @return false when there is none */
    public boolean discard(ServerPlayer player) {
        Place place = at(player.level(), player.blockPosition());
        if (place == null || !place.ready || savings.stream().anyMatch(one -> one.place() == place)) return false;
        closePlace(player.server, place);
        return true;
    }

    private void closePlace(MinecraftServer server, Place place) {
        ServerLevel level = server.getLevel(Keys.SITES);
        for (ServerPlayer player : List.copyOf(level.players())) if (at(level, player.blockPosition()) == place) leave(player);
        empty(server, place);
    }

    private static MutableComponent text(String key, Object... args) { return PlayerText.of(KEY + key, args); }
}
