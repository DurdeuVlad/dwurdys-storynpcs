package com.storynpcs.zone;

import com.storynpcs.StoryNpcs;
import com.storynpcs.admin.RuntimeTunables;
import com.storynpcs.command.StoryNpcsCommands;
import com.storynpcs.runtime.quest.RememberedPlaces;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.storynpcs.zone.Zones.text;

/** Takes a zone away and puts back what was there before. Can start again at any point. */
final class ZoneLeaving implements ZoneJob {

    private enum Step { START, LOAD, GOODBYE, BLOCKS, FILES }

    /** Chunks where NPCs were seen that nobody can load any more must not hold it up for ever. */
    private static final int MAX_WAIT_TICKS = 20 * 60;

    private final StoryNpcs mod;
    private final PlacedZones placed;
    private final CommandSourceStack source;
    private final ServerLevel level;
    private final PlacedZone zone;
    private final List<ChunkHold> holds = new ArrayList<>();
    private Step step = Step.START;
    private BlockChanges.Work work;
    private int waited;

    ZoneLeaving(StoryNpcs mod, PlacedZones placed, CommandSourceStack source, ServerLevel level, PlacedZone zone) {
        this.mod = mod;
        this.placed = placed;
        this.source = source;
        this.level = level;
        this.zone = zone;
    }

    @Override
    public String name() { return zone.name(); }

    @Override
    public boolean tick() throws Exception {
        switch (step) {
            case START -> {
                placed.save(zone.in(PlacedZone.Phase.LEAVING));
                ChunkHold here = new ChunkHold(level);
                here.add(zone.frame(), zone.blend() + ZoneLand.TREE_REACH + 1);
                holds.add(here);
                holdWanderers();
                step = Step.LOAD;
            }
            case LOAD -> {
                if (holds.get(0).isLoaded() && (waited++ > MAX_WAIT_TICKS
                        || holds.stream().allMatch(ChunkHold::isLoaded))) step = Step.GOODBYE;
            }
            case GOODBYE -> {
                sayGoodbye();
                Path before = placed.beforeOf(zone.name());
                BlockChanges old = Files.isRegularFile(before)
                        ? BlockChanges.fromBytes(Files.readAllBytes(before), level.registryAccess()) : new BlockChanges();
                work = old.new Work(level);
                step = Step.BLOCKS;
            }
            case BLOCKS -> {
                if (work.go((int) mod.getRuntimeTunables().longValue(RuntimeTunables.SCHEMATIC_BUILD_BLOCKS_PER_TICK))) {
                    step = Step.FILES;
                }
            }
            case FILES -> {
                boolean clean = Zones.definitions(mod).uninstall(zone.files(), source.getTextName());
                if (clean) StoryNpcsCommands.reloadDefinitions(level.getServer(), mod);
                placed.delete(zone);
                source.sendSuccess(() -> text("gone", zone.shownName()), true);
                if (!clean) source.sendFailure(text("files_stay", zone.shownName()));
                return true;
            }
        }
        return false;
    }

    /** NPCs that walked off, or followed somebody, are looked for where they were seen last. */
    private void holdWanderers() {
        Set<String> npcs = new HashSet<>();
        zone.npcs().forEach(npc -> npcs.add(npc.toString()));
        for (ServerLevel one : level.getServer().getAllLevels()) {
            ChunkHold there = new ChunkHold(one);
            String dimension = one.dimension().identifier().toString();
            RememberedPlaces.of(level.getServer()).npcs().values().stream()
                    .filter(place -> npcs.contains(place.npcId()) && place.dimension().equals(dimension))
                    .forEach(place -> there.add(ChunkPos.containing(place.pos())));
            holds.add(there);
        }
    }

    private void sayGoodbye() {
        Set<String> npcs = new HashSet<>();
        zone.npcs().forEach(npc -> npcs.add(npc.toString()));
        for (ServerLevel one : level.getServer().getAllLevels()) {
            for (Entity entity : com.google.common.collect.Lists.newArrayList(one.getAllEntities())) {
                // Spawners make NPCs without the tag; without their definition they would stay as strangers.
                if (entity.entityTags().contains(zone.tag())
                        || entity instanceof StoryNpcEntity npc && npcs.contains(npc.getDefinitionId())) entity.discard();
            }
        }
    }

    @Override
    public void failed(Component reason) { source.sendFailure(reason); }

    @Override
    public void close() { holds.forEach(ChunkHold::close); }
}
