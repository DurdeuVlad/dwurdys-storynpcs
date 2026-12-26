package com.storynpcs.migration.cnpc;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.role.banker.BankVault.VaultItem;
import com.storynpcs.domain.schematic.SchematicStore;
import com.storynpcs.migration.ConflictPolicy;
import com.storynpcs.migration.DefinitionImporter;
import com.storynpcs.migration.FieldMappingRegistry.Action;
import com.storynpcs.migration.FieldMappingRegistry.FieldMapping;
import com.storynpcs.migration.ImportPlan;
import com.storynpcs.migration.ImportReport;
import com.storynpcs.migration.ImportSource;
import com.storynpcs.migration.RegistryImportSink;
import com.storynpcs.runtime.ImportedBlocks;
import com.storynpcs.runtime.ImportedNpcs;
import com.storynpcs.runtime.ScriptMemory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Brings a CustomNPCs world over: definitions first, then the NPCs in their
 * places, then what the players did and own.
 */
public final class CnpcImport {

    /** The folder CustomNPCs keeps in a world. */
    public static final String FOLDER = "customnpcs";

    /**
     * @param standing    NPCs in the world that take (or would take) their places now
     * @param standingOld those that an earlier import brought over
     * @param blocks      placed blocks that a block of StoryNPCs takes (or would take) the place of
     * @param buildings   building plans that are (or would be) copied
     * @param players     players whose progress or belongings came (or would come) over
     * @param stacks      stacks of items in their banks and letters
     * @param banksOld    players whose bank an earlier import brought over
     */
    public record Result(CnpcImportSummary summary, int standing, int standingOld, int blocks, int buildings,
                         int players, int stacks, int banksOld) {}

    private final MinecraftServer server;
    private final StoryNpcs mod;
    private final Path folder;
    private final boolean ownWorld;

    /** @param folder the {@code customnpcs} folder of a world, or a copy of its files */
    public CnpcImport(MinecraftServer server, StoryNpcs mod, Path folder) {
        this.server = server;
        this.mod = mod;
        this.folder = folder;
        this.ownWorld = folder.normalize().equals(world(server).resolve(FOLDER).normalize());
    }

    private static Path world(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).normalize();
    }

    public static boolean modInstalled() {
        return ModList.get().isLoaded(FOLDER);
    }

    /** Null when there is nothing of CustomNPCs in the folder. */
    public Result run(String packageName, ConflictPolicy policy, boolean dryRun) throws IOException {
        Map<String, Map<String, String>> files = CnpcFolder.read(folder);
        ImportedNpcs places = ImportedNpcs.of(server);
        ImportedBlocks blockPlaces = ImportedBlocks.of(server);
        CnpcRescue.Found world = world();
        List<CnpcStanding> all = world.npcs();
        List<CnpcStanding> fresh = all.stream().filter(npc -> !places.knows(npc.uuid())).toList();
        // An NPC that is here already needs no definition, unless it is to be made anew.
        Map<String, List<CnpcStanding>> characters =
                CnpcStanding.byCharacter(policy == ConflictPolicy.REPLACE ? all : fresh);
        if (!characters.isEmpty()) {
            Map<String, String> texts = new TreeMap<>();
            characters.forEach((place, npcs) -> texts.put(place, npcs.getFirst().character()));
            files.put("standing", texts);
        }
        Map<String, CnpcBlock> blocks = new TreeMap<>();
        for (CnpcBlock block : world.blocks()) {
            if (!blockPlaces.knows(block.dimension(), block.pos())) blocks.put(block.place(), block);
        }
        if (!blocks.isEmpty()) {
            Map<String, String> texts = new TreeMap<>();
            blocks.forEach((place, block) -> texts.put(place, block.save().toString()));
            files.put("blocks", texts);
        }
        Map<String, String> players = CnpcFolder.players(folder);
        if (files.isEmpty() && players.isEmpty() && all.isEmpty() && world.blocks().isEmpty()) return null;

        CnpcItemReader items = CnpcItemReader.of(server);
        var service = mod.getApplicationService();
        var sink = new RegistryImportSink(service, mod.getRegistry());
        var importer = new DefinitionImporter();
        ImportPlan plan = importer.plan(new ImportSource(ImportSource.Kind.CUSTOMNPCS_TEXT_EXPORT, packageName,
                ImportSource.CURRENT_FORMAT_VERSION, folder.normalize().toString()), policy, files, sink, items);
        ImportReport report = dryRun ? importer.dryRun(plan) : importer.apply(plan, sink);
        if (!dryRun) {
            service.notifyDialogueDefinitionsReloaded();
            service.notifyRecipesLoaded("import");
            mod.getScriptRuntime().reload(mod.getRegistry().getAllScripts());
            ScriptMemory.of(server).add(null, CnpcFolder.worldData(folder));
        }
        if (!report.failureReason().isBlank()) return new Result(new CnpcImportSummary(report), 0, 0, 0, 0, 0, 0, 0);

        int standing = 0;
        for (var character : characters.entrySet()) {
            NamespacedId id = plan.placed().get(character.getKey());
            if (id == null) continue;
            for (CnpcStanding npc : character.getValue()) {
                if (dryRun ? !places.knows(npc.uuid()) : mod.getRegistry().getNpc(id).isPresent()
                        && places.add(npc.dimension(), new ImportedNpcs.Waiting(npc.uuid(), id, npc.x(), npc.y(),
                                npc.z(), npc.yaw(), npc.memory()))) {
                    standing++;
                }
            }
        }
        List<CnpcImportSummary.Loss> losses = new ArrayList<>();
        int placed = blocks(blocks, plan.blocks(), dryRun, losses);
        int buildings = buildings(dryRun, losses);
        int[] counts = players(players, items, dryRun, losses);
        return new Result(new CnpcImportSummary(report, losses), standing, all.size() - fresh.size(), placed,
                buildings, counts[0], counts[1], counts[2]);
    }

    /** @return how many blocks are on the way to their places */
    private int blocks(Map<String, CnpcBlock> old, Map<String, CnpcTranslator.PlacedBlock> made, boolean dryRun,
                       List<CnpcImportSummary.Loss> losses) {
        int placed = 0;
        Map<String, List<String>> whoLost = new LinkedHashMap<>();
        for (var entry : old.entrySet()) {
            CnpcTranslator.PlacedBlock block = made.get(entry.getKey());
            if (block == null) continue;
            CnpcBlock from = entry.getValue();
            block.notes().stream().filter(note -> note.action() == Action.UNSUPPORTED).map(FieldMapping::note).distinct()
                    .forEach(note -> whoLost.computeIfAbsent(note, n -> new ArrayList<>()).add(block.title()));
            if (block.block().isEmpty()) continue;
            if (dryRun || ImportedBlocks.of(server).add(from.dimension(), new ImportedBlocks.Waiting(from.pos(),
                    block.block(), block.settings(), block.memory()))) {
                placed++;
            }
        }
        whoLost.forEach((what, who) -> losses.add(new CnpcImportSummary.Loss(who.size() == 1 ? who.getFirst()
                : who.getFirst() + " and " + (who.size() - 1) + " more", List.of(what))));
        return placed;
    }

    /** Copies the plans of buildings to where Building Sites look for them. */
    private int buildings(boolean dryRun, List<CnpcImportSummary.Loss> losses) throws IOException {
        Path from = folder.resolve("schematics");
        if (!Files.isDirectory(from)) return 0;
        Path to = SchematicStore.creatorDir();
        int copied = 0;
        List<Path> plans;
        try (var files = Files.list(from)) {
            plans = files.filter(file -> Files.isRegularFile(file)
                    && file.getFileName().toString().toLowerCase(Locale.ROOT).matches(".+\\.schem(atic)?")).sorted().toList();
        }
        for (Path plan : plans) {
            String name = plan.getFileName().toString();
            String end = name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT);
            Path copy = to.resolve(CnpcBlocks.building(name) + end);
            if (Files.exists(copy)) {
                if (Files.mismatch(plan, copy) >= 0) {
                    losses.add(new CnpcImportSummary.Loss("Building " + name, List.of("not copied: there is another "
                            + "building with this name in " + to)));
                }
                continue;
            }
            if (!dryRun) {
                Files.createDirectories(to);
                Files.copy(plan, copy);
            }
            copied++;
        }
        return copied;
    }

    private CnpcRescue.Found world() throws IOException {
        if (!ownWorld) return new CnpcRescue.Found(CnpcStanding.read(folder), CnpcBlock.read(folder));
        // What is loaded now has to be in the files first.
        if (modInstalled()) server.saveAllChunks(true, true, true);
        return new CnpcRescue(world(server)).all(modInstalled());
    }

    /** @return players, stacks of items, and players whose bank was brought over before */
    private int[] players(Map<String, String> files, CnpcItemReader items, boolean dryRun,
                          List<CnpcImportSummary.Loss> losses) {
        int changed = 0;
        int stacks = 0;
        int before = 0;
        for (var file : files.entrySet()) {
            CnpcPlayers player;
            try {
                player = CnpcPlayers.read(file.getValue(), items, mod.getRegistry());
            } catch (Exception damaged) {
                losses.add(new CnpcImportSummary.Loss(file.getKey(),
                        List.of("not brought over: this file cannot be read: " + damaged.getMessage())));
                continue;
            }
            List<String> lost = new ArrayList<>(dryRun ? player.lostItems() : player.lost());
            boolean news = dryRun && player.hasProgress();
            try {
                if (!dryRun) {
                    news = mod.getApplicationService().importProgression(player.progress());
                    news |= ScriptMemory.of(server).add(player.uuid(), player.memory());
                }
                if (player.itemCount() > 0 && mod.getBankRepository() != null) {
                    if (mod.getApplicationService().hasImportedVault(mod.getBankRepository(), player.uuid(), FOLDER)) {
                        before++;
                    } else {
                        List<VaultItem> left = dryRun ? List.of() : mod.getApplicationService()
                                .importVault(mod.getBankRepository(), player.uuid(), FOLDER, player::fill);
                        left.forEach(item -> lost.add(item.getCount() + " x " + item.getItemId()
                                + ": the bank is full, it is still in the old file"));
                        stacks += player.itemCount() - left.size();
                        news = true;
                    }
                }
            } catch (RuntimeException unavailable) {
                lost.add("not brought over: " + unavailable.getMessage());
            }
            if (news) changed++;
            if (!lost.isEmpty()) losses.add(new CnpcImportSummary.Loss("Player " + player.name(), lost));
        }
        return new int[] {changed, stacks, before};
    }

    static boolean isPlayerFile(Path file) {
        return file.getParent() != null && file.getParent().getFileName() != null
                && file.getParent().getFileName().toString().equalsIgnoreCase("playerdata")
                && Files.isRegularFile(file);
    }
}
