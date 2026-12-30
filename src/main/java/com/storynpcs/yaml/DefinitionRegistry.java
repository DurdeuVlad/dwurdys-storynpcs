package com.storynpcs.yaml;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.transport.TransportLocation;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Thread-safe central registry for all loaded story definitions.
 */
public class DefinitionRegistry {
    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();
    // Sorted by id, so that every list of them looks the same after each restart.
    private final Map<NamespacedId, NpcDefinition> npcs = new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, DialogueGraph> dialogues = new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, Faction> factions = new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, Quest> quests = new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, TransportLocation> transportLocations = new ConcurrentSkipListMap<>();
    private final com.storynpcs.creator.template.TemplateLibrary templates =
            new com.storynpcs.creator.template.TemplateLibrary();
    private final Map<NamespacedId, com.storynpcs.creator.recipe.CarpentryRecipe> recipes =
            new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, com.storynpcs.creator.scene.SceneDefinition> scenes =
            new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, com.storynpcs.creator.transform.TransformRule> transforms =
            new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, com.storynpcs.creator.spawn.NaturalSpawnRule> naturalSpawns =
            new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, com.storynpcs.domain.region.Region> regions = new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, com.storynpcs.domain.worldevent.WorldEvent> events = new ConcurrentSkipListMap<>();
    private final java.util.concurrent.atomic.AtomicLong regionChanges =
            new java.util.concurrent.atomic.AtomicLong();
    private final Map<NamespacedId, com.storynpcs.domain.title.Title> titles = new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, com.storynpcs.domain.check.SkillCheck> checks = new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, com.storynpcs.domain.board.QuestBoard> boards = new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, com.storynpcs.domain.dungeon.Dungeon> dungeons = new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, com.storynpcs.domain.site.Site> sites = new ConcurrentSkipListMap<>();
    private final java.util.concurrent.atomic.AtomicLong siteChanges = new java.util.concurrent.atomic.AtomicLong();
    /** Kept beside the sites, because every NPC asks many times per tick. */
    private volatile boolean hasSites;
    /** Tasks of boards that were asked for, until any file changes. */
    private volatile BoardQuests boardQuests = new BoardQuests(-1, Map.of());

    private record BoardQuests(long revision, Map<NamespacedId, Optional<Quest>> made) {}
    private final Map<NamespacedId, com.storynpcs.creator.world.WorldToolDefinition> worldTools =
            new LinkedHashMap<>();
    private final Map<NamespacedId, com.storynpcs.creator.template.SpawnerRule> spawners =
            new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, com.storynpcs.domain.script.ScriptDefinition> scripts =
            new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, com.storynpcs.domain.animation.NpcAnimation> animations =
            new ConcurrentSkipListMap<>();
    /** Goes up with every change of an animation, so that players are sent the new ones. */
    private final java.util.concurrent.atomic.AtomicLong animationChanges =
            new java.util.concurrent.atomic.AtomicLong();
    private final Map<NamespacedId, com.storynpcs.creator.gui.CustomGuiLayout> guiLayouts =
            new ConcurrentSkipListMap<>();
    private final Map<NamespacedId, com.storynpcs.creator.gui.ModelPreset> modelPresets =
            new ConcurrentSkipListMap<>();
    /**
     * Monotonic registry revision — bumped on every register/remove. Authoring
     * patch plans capture it as their baseRevision so staleness is detectable.
     */
    private final java.util.concurrent.atomic.AtomicLong revision =
            new java.util.concurrent.atomic.AtomicLong();

    public long revision() {
        return revision.get();
    }

    public void registerNpc(NpcDefinition npc) {
        rwLock.writeLock().lock();
        try {
            npcs.put(npc.getId(), npc);
            revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public Optional<NpcDefinition> getNpc(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(npcs.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public Collection<NpcDefinition> getAllNpcs() {
        rwLock.readLock().lock();
        try {
            return List.copyOf(npcs.values());
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public void removeNpc(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            npcs.remove(id);
            revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerDialogue(DialogueGraph dialogue) {
        rwLock.writeLock().lock();
        try {
            dialogues.put(dialogue.getId(), dialogue);
            revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public Optional<DialogueGraph> getDialogue(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(dialogues.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public Collection<DialogueGraph> getAllDialogues() {
        rwLock.readLock().lock();
        try {
            return List.copyOf(dialogues.values());
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public void removeDialogue(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            dialogues.remove(id);
            revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerFaction(Faction faction) {
        rwLock.writeLock().lock();
        try {
            factions.put(faction.getId(), faction);
            revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public Optional<Faction> getFaction(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(factions.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public Collection<Faction> getAllFactions() {
        rwLock.readLock().lock();
        try {
            return List.copyOf(factions.values());
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public void removeFaction(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            factions.remove(id);
            revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerTransportLocation(TransportLocation location) {
        rwLock.writeLock().lock();
        try {
            transportLocations.put(location.getId(), location);
            revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public Optional<TransportLocation> getTransportLocation(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(transportLocations.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public Collection<TransportLocation> getAllTransportLocations() {
        rwLock.readLock().lock();
        try {
            return List.copyOf(transportLocations.values());
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeTransportLocation(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (transportLocations.remove(id) == null) return false;
            revision.incrementAndGet();
            return true;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerQuest(Quest quest) {
        rwLock.writeLock().lock();
        try {
            quests.put(quest.getId(), quest);
            revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /** A quest from a file, or a task that came up on a board. */
    public Optional<Quest> getQuest(NamespacedId id) {
        if (com.storynpcs.domain.board.BoardRolls.isRoll(id)) return boardQuest(id);
        return writtenQuest(id);
    }

    /** Everybody gets the same object, as with a quest from a file. */
    private Optional<Quest> boardQuest(NamespacedId id) {
        long now = revision.get();
        BoardQuests known = boardQuests;
        // More than a thousand at once are the leftovers of a long time without changes.
        if (known.revision() != now || known.made().size() > 1000) {
            boardQuests = known = new BoardQuests(now, new ConcurrentHashMap<>());
        }
        return known.made().computeIfAbsent(id, roll -> com.storynpcs.domain.board.BoardRolls.resolve(
                roll, this::getBoard, this::writtenQuest, this::nameOfTarget));
    }

    /** What players call the target of a quest step, blank for what has no name in the files. */
    private String nameOfTarget(String target) {
        String text = target.trim();
        String faction = com.storynpcs.domain.quest.QuestTargets.FACTION_PREFIX;
        if (text.startsWith(faction)) {
            return NamespacedId.parse(text.substring(faction.length())).flatMap(this::getFaction)
                    .map(Faction::getName).orElse("");
        }
        if (text.startsWith("region:")) {
            return NamespacedId.parse(text.substring(7)).flatMap(this::getRegion).map(region -> region.getName()).orElse("");
        }
        return NamespacedId.parse(text).flatMap(id -> getNpc(id).map(npc -> npc.getDisplay().getName())
                .or(() -> getTransportLocation(id).map(place -> place.getName()))).orElse("");
    }

    private Optional<Quest> writtenQuest(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(quests.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public Collection<Quest> getAllQuests() {
        rwLock.readLock().lock();
        try {
            return List.copyOf(quests.values());
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public void removeQuest(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            quests.remove(id);
            revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerTemplate(com.storynpcs.creator.template.NpcTemplate template) {
        rwLock.writeLock().lock();
        try {
            templates.put(template);
            revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public Optional<com.storynpcs.creator.template.NpcTemplate> getTemplate(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return templates.get(id);
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public Collection<com.storynpcs.creator.template.NpcTemplate> getAllTemplates() {
        rwLock.readLock().lock();
        try {
            return templates.all();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    /** Register a spawner as dependent on a template — surfaced on template delete. */
    public void registerTemplateSpawnerDependent(NamespacedId templateId, NamespacedId spawnerId) {
        rwLock.writeLock().lock();
        try {
            templates.registerSpawner(templateId, spawnerId);
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public java.util.List<NamespacedId> templateSpawnerDependents(NamespacedId templateId) {
        rwLock.readLock().lock();
        try {
            return templates.dependentSpawners(templateId);
        } finally {
            rwLock.readLock().unlock();
        }
    }

    /**
     * Register a spawner rule (P8-1). The rule's {@code templateId} is recorded
     * as a dependent on that template — a template delete reports its spawners.
     * A rule retargeted to a different template drops its stale dependency.
     */
    public void registerSpawnerRule(com.storynpcs.creator.template.SpawnerRule rule) {
        rwLock.writeLock().lock();
        try {
            var previous = spawners.put(rule.getId(), rule);
            if (previous != null && !previous.getTemplateId().equals(rule.getTemplateId())) {
                templates.unregisterSpawner(previous.getTemplateId(), rule.getId());
            }
            templates.registerSpawner(rule.getTemplateId(), rule.getId());
            revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public Optional<com.storynpcs.creator.template.SpawnerRule> getSpawnerRule(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(spawners.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.creator.template.SpawnerRule> getAllSpawnerRules() {
        rwLock.readLock().lock();
        try {
            return spawners.values().stream()
                    .sorted(Comparator.comparing(r -> r.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    /** Removes a spawner rule and its template dependency record. */
    public boolean removeSpawnerRule(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            var removed = spawners.remove(id);
            if (removed == null) {
                return false;
            }
            templates.unregisterSpawner(removed.getTemplateId(), id);
            revision.incrementAndGet();
            return true;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /** Register a world-tool definition (P8-3). */
    public void registerWorldTool(com.storynpcs.creator.world.WorldToolDefinition tool) {
        if (tool != null && tool.getId() != null) {
            rwLock.writeLock().lock();
            try {
                var previous = worldTools.put(tool.getId(), tool);
                if (previous != tool) {
                    revision.incrementAndGet();
                }
            } finally {
                rwLock.writeLock().unlock();
            }
        }
    }

    public Optional<com.storynpcs.creator.world.WorldToolDefinition> getWorldTool(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(worldTools.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.creator.world.WorldToolDefinition> getAllWorldTools() {
        rwLock.readLock().lock();
        try {
            return worldTools.values().stream()
                    .sorted(java.util.Comparator.comparing(t -> t.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeWorldTool(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (worldTools.remove(id) != null) {
                revision.incrementAndGet();
                return true;
            }
            return false;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /** Register a carpentry recipe (P8-4). Same-id replace bumps the revision. */
    public void registerRecipe(com.storynpcs.creator.recipe.CarpentryRecipe recipe) {
        if (recipe != null && recipe.getId() != null) {
            rwLock.writeLock().lock();
            try {
                if (recipes.put(recipe.getId(), recipe) != recipe) {
                    revision.incrementAndGet();
                }
            } finally {
                rwLock.writeLock().unlock();
            }
        }
    }

    public Optional<com.storynpcs.creator.recipe.CarpentryRecipe> getRecipe(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(recipes.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.creator.recipe.CarpentryRecipe> getAllRecipes() {
        rwLock.readLock().lock();
        try {
            return recipes.values().stream()
                    .sorted(java.util.Comparator.comparing(r -> r.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    /** Recipes in a group, sorted deterministically by id. */
    public java.util.List<com.storynpcs.creator.recipe.CarpentryRecipe> getRecipesInGroup(NamespacedId groupId) {
        rwLock.readLock().lock();
        try {
            return recipes.values().stream()
                    .filter(r -> groupId.equals(r.getGroupId()))
                    .sorted(java.util.Comparator.comparing(r -> r.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeRecipe(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (recipes.remove(id) != null) {
                revision.incrementAndGet();
                return true;
            }
            return false;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /** Register a scene definition (P8-5). */
    public void registerScene(com.storynpcs.creator.scene.SceneDefinition scene) {
        if (scene != null && scene.getId() != null) {
            rwLock.writeLock().lock();
            try {
                if (scenes.put(scene.getId(), scene) != scene) {
                    revision.incrementAndGet();
                }
            } finally {
                rwLock.writeLock().unlock();
            }
        }
    }

    public Optional<com.storynpcs.creator.scene.SceneDefinition> getScene(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(scenes.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.creator.scene.SceneDefinition> getAllScenes() {
        rwLock.readLock().lock();
        try {
            return scenes.values().stream()
                    .sorted(java.util.Comparator.comparing(s -> s.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeScene(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (scenes.remove(id) != null) {
                revision.incrementAndGet();
                return true;
            }
            return false;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /** Register a transform rule (P8-5). */
    public void registerTransform(com.storynpcs.creator.transform.TransformRule rule) {
        if (rule != null && rule.getId() != null) {
            rwLock.writeLock().lock();
            try {
                if (transforms.put(rule.getId(), rule) != rule) {
                    revision.incrementAndGet();
                }
            } finally {
                rwLock.writeLock().unlock();
            }
        }
    }

    public Optional<com.storynpcs.creator.transform.TransformRule> getTransform(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(transforms.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.creator.transform.TransformRule> getAllTransforms() {
        rwLock.readLock().lock();
        try {
            return transforms.values().stream()
                    .sorted(java.util.Comparator.comparing(r -> r.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeTransform(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (transforms.remove(id) != null) {
                revision.incrementAndGet();
                return true;
            }
            return false;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /** Register a natural-spawn rule (P8-5). */
    public void registerNaturalSpawn(com.storynpcs.creator.spawn.NaturalSpawnRule rule) {
        if (rule != null && rule.getId() != null) {
            rwLock.writeLock().lock();
            try {
                if (naturalSpawns.put(rule.getId(), rule) != rule) {
                    revision.incrementAndGet();
                }
            } finally {
                rwLock.writeLock().unlock();
            }
        }
    }

    public Optional<com.storynpcs.creator.spawn.NaturalSpawnRule> getNaturalSpawn(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(naturalSpawns.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.creator.spawn.NaturalSpawnRule> getAllNaturalSpawns() {
        rwLock.readLock().lock();
        try {
            return naturalSpawns.values().stream()
                    .sorted(java.util.Comparator.comparing(r -> r.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeNaturalSpawn(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (naturalSpawns.remove(id) != null) {
                revision.incrementAndGet();
                return true;
            }
            return false;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerRegion(com.storynpcs.domain.region.Region region) {
        if (region != null && region.getId() != null) {
            rwLock.writeLock().lock();
            try {
                if (regions.put(region.getId(), region) != region) {
                    regionChanges.incrementAndGet();
                    revision.incrementAndGet();
                }
            } finally {
                rwLock.writeLock().unlock();
            }
        }
    }

    public Optional<com.storynpcs.domain.region.Region> getRegion(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(regions.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.domain.region.Region> getAllRegions() {
        rwLock.readLock().lock();
        try {
            return regions.values().stream()
                    .sorted(java.util.Comparator.comparing(one -> one.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeRegion(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (regions.remove(id) != null) {
                regionChanges.incrementAndGet();
                revision.incrementAndGet();
                return true;
            }
            return false;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerEvent(com.storynpcs.domain.worldevent.WorldEvent event) {
        if (event != null && event.getId() != null) {
            rwLock.writeLock().lock();
            try {
                if (events.put(event.getId(), event) != event) {
                    revision.incrementAndGet();
                }
            } finally {
                rwLock.writeLock().unlock();
            }
        }
    }

    public Optional<com.storynpcs.domain.worldevent.WorldEvent> getEvent(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(events.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.domain.worldevent.WorldEvent> getAllEvents() {
        rwLock.readLock().lock();
        try {
            return events.values().stream()
                    .sorted(java.util.Comparator.comparing(one -> one.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeEvent(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (events.remove(id) != null) {
                revision.incrementAndGet();
                return true;
            }
            return false;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /** Goes up with every change of a region, so that whoever keeps them sorted sorts them again. */
    public long regionChanges() { return regionChanges.get(); }

    public void registerTitle(com.storynpcs.domain.title.Title title) {
        if (title == null || title.getId() == null) return;
        rwLock.writeLock().lock();
        try {
            if (titles.put(title.getId(), title) != title) revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public Optional<com.storynpcs.domain.title.Title> getTitle(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(titles.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.domain.title.Title> getAllTitles() {
        rwLock.readLock().lock();
        try {
            return titles.values().stream()
                    .sorted(java.util.Comparator.comparing(one -> one.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeTitle(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (titles.remove(id) == null) return false;
            revision.incrementAndGet();
            return true;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerCheck(com.storynpcs.domain.check.SkillCheck check) {
        if (check == null || check.getId() == null) return;
        rwLock.writeLock().lock();
        try {
            if (checks.put(check.getId(), check) != check) revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public Optional<com.storynpcs.domain.check.SkillCheck> getCheck(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(checks.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.domain.check.SkillCheck> getAllChecks() {
        rwLock.readLock().lock();
        try {
            return checks.values().stream()
                    .sorted(java.util.Comparator.comparing(one -> one.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeCheck(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (checks.remove(id) == null) return false;
            revision.incrementAndGet();
            return true;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerBoard(com.storynpcs.domain.board.QuestBoard board) {
        if (board == null || board.getId() == null) return;
        rwLock.writeLock().lock();
        try {
            if (boards.put(board.getId(), board) != board) revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public Optional<com.storynpcs.domain.board.QuestBoard> getBoard(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(boards.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.domain.board.QuestBoard> getAllBoards() {
        rwLock.readLock().lock();
        try {
            return boards.values().stream()
                    .sorted(java.util.Comparator.comparing(one -> one.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeBoard(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (boards.remove(id) == null) return false;
            revision.incrementAndGet();
            return true;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerDungeon(com.storynpcs.domain.dungeon.Dungeon dungeon) {
        if (dungeon == null || dungeon.getId() == null) return;
        rwLock.writeLock().lock();
        try {
            if (dungeons.put(dungeon.getId(), dungeon) != dungeon) revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public Optional<com.storynpcs.domain.dungeon.Dungeon> getDungeon(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(dungeons.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.domain.dungeon.Dungeon> getAllDungeons() {
        rwLock.readLock().lock();
        try {
            return dungeons.values().stream()
                    .sorted(java.util.Comparator.comparing(one -> one.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeDungeon(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (dungeons.remove(id) == null) return false;
            revision.incrementAndGet();
            return true;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerSite(com.storynpcs.domain.site.Site site) {
        if (site == null || site.getId() == null) return;
        rwLock.writeLock().lock();
        try {
            if (sites.put(site.getId(), site) != site) {
                sitesChanged();
                revision.incrementAndGet();
            }
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public Optional<com.storynpcs.domain.site.Site> getSite(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(sites.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.domain.site.Site> getAllSites() {
        rwLock.readLock().lock();
        try {
            return sites.values().stream()
                    .sorted(java.util.Comparator.comparing(one -> one.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeSite(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (sites.remove(id) == null) return false;
            sitesChanged();
            revision.incrementAndGet();
            return true;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /** Goes up with every change of a site. */
    public long siteChanges() { return siteChanges.get(); }

    /** Whether there is any site. Takes no lock and makes no list. */
    public boolean hasSites() { return hasSites; }

    /** Call this with the write lock, after the sites have changed. */
    private void sitesChanged() {
        hasSites = !sites.isEmpty();
        siteChanges.incrementAndGet();
    }

    public void registerGuiLayout(com.storynpcs.creator.gui.CustomGuiLayout layout) {
        if (layout != null && layout.getId() != null) {
            rwLock.writeLock().lock();
            try {
                if (guiLayouts.put(layout.getId(), layout) != layout) {
                    revision.incrementAndGet();
                }
            } finally {
                rwLock.writeLock().unlock();
            }
        }
    }

    public Optional<com.storynpcs.creator.gui.CustomGuiLayout> getGuiLayout(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(guiLayouts.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.creator.gui.CustomGuiLayout> getAllGuiLayouts() {
        rwLock.readLock().lock();
        try {
            return guiLayouts.values().stream()
                    .sorted(java.util.Comparator.comparing(l -> l.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeGuiLayout(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (guiLayouts.remove(id) != null) {
                revision.incrementAndGet();
                return true;
            }
            return false;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerScript(com.storynpcs.domain.script.ScriptDefinition script) {
        if (script != null && script.getId() != null) {
            rwLock.writeLock().lock();
            try {
                if (scripts.put(script.getId(), script) != script) {
                    revision.incrementAndGet();
                }
            } finally {
                rwLock.writeLock().unlock();
            }
        }
    }

    public Optional<com.storynpcs.domain.script.ScriptDefinition> getScript(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(scripts.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.domain.script.ScriptDefinition> getAllScripts() {
        rwLock.readLock().lock();
        try {
            return scripts.values().stream()
                    .sorted(java.util.Comparator.comparing(d -> d.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeScript(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (scripts.remove(id) != null) {
                revision.incrementAndGet();
                return true;
            }
            return false;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerAnimation(com.storynpcs.domain.animation.NpcAnimation animation) {
        if (animation != null && animation.getId() != null) {
            rwLock.writeLock().lock();
            try {
                if (animations.put(animation.getId(), animation) != animation) {
                    animationChanges.incrementAndGet();
                    revision.incrementAndGet();
                }
            } finally {
                rwLock.writeLock().unlock();
            }
        }
    }

    /** An animation made for this world; {@link com.storynpcs.domain.animation.ReadyAnimations} has the others. */
    public Optional<com.storynpcs.domain.animation.NpcAnimation> getAnimation(NamespacedId id) {
        return Optional.ofNullable(animations.get(id));
    }

    /** The animation of this world, else the one that comes with the mod, else null. */
    public com.storynpcs.domain.animation.NpcAnimation findAnimation(NamespacedId id) {
        if (id == null) return null;
        var own = animations.get(id);
        return own != null ? own : com.storynpcs.domain.animation.ReadyAnimations.get(id);
    }

    public long getAnimationChanges() { return animationChanges.get(); }

    public java.util.List<com.storynpcs.domain.animation.NpcAnimation> getAllAnimations() {
        return animations.values().stream()
                .sorted(java.util.Comparator.comparing(a -> a.getId().toString()))
                .toList();
    }

    public boolean removeAnimation(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (animations.remove(id) != null) {
                animationChanges.incrementAndGet();
                revision.incrementAndGet();
                return true;
            }
            return false;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void registerModelPreset(com.storynpcs.creator.gui.ModelPreset preset) {
        if (preset != null && preset.getId() != null) {
            rwLock.writeLock().lock();
            try {
                if (modelPresets.put(preset.getId(), preset) != preset) {
                    revision.incrementAndGet();
                }
            } finally {
                rwLock.writeLock().unlock();
            }
        }
    }

    public Optional<com.storynpcs.creator.gui.ModelPreset> getModelPreset(NamespacedId id) {
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(modelPresets.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public java.util.List<com.storynpcs.creator.gui.ModelPreset> getAllModelPresets() {
        rwLock.readLock().lock();
        try {
            return modelPresets.values().stream()
                    .sorted(java.util.Comparator.comparing(p -> p.getId().toString()))
                    .toList();
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public boolean removeModelPreset(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            if (modelPresets.remove(id) != null) {
                revision.incrementAndGet();
                return true;
            }
            return false;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    /** Deterministic template search — delegated to the library's matcher. */
    public java.util.List<NamespacedId> searchTemplates(String query) {
        rwLock.readLock().lock();
        try {
            return templates.search(query);
        } finally {
            rwLock.readLock().unlock();
        }
    }

    /**
     * Delete a template. Returns the library's outcome — dependent spawners
     * are surfaced to the caller rather than silently orphaned.
     */
    public com.storynpcs.creator.template.TemplateLibrary.DeleteOutcome removeTemplate(NamespacedId id) {
        rwLock.writeLock().lock();
        try {
            var outcome = templates.delete(id);
            if (outcome.removed()) {
                revision.incrementAndGet();
            }
            return outcome;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void copyFrom(DefinitionRegistry other) {
        rwLock.writeLock().lock();
        other.rwLock.readLock().lock();
        try {
            npcs.clear();
            npcs.putAll(other.npcs);
            dialogues.clear();
            dialogues.putAll(other.dialogues);
            factions.clear();
            factions.putAll(other.factions);
            quests.clear();
            quests.putAll(other.quests);
            transportLocations.clear();
            transportLocations.putAll(other.transportLocations);
            templates.clear();
            for (var template : other.templates.all()) {
                templates.put(template);
            }
            spawners.clear();
            spawners.putAll(other.spawners);
            worldTools.clear();
            worldTools.putAll(other.worldTools);
            recipes.clear();
            recipes.putAll(other.recipes);
            scenes.clear();
            scenes.putAll(other.scenes);
            transforms.clear();
            transforms.putAll(other.transforms);
            naturalSpawns.clear();
            naturalSpawns.putAll(other.naturalSpawns);
            regions.clear();
            regions.putAll(other.regions);
            regionChanges.incrementAndGet();
            titles.clear();
            titles.putAll(other.titles);
            checks.clear();
            checks.putAll(other.checks);
            boards.clear();
            boards.putAll(other.boards);
            dungeons.clear();
            dungeons.putAll(other.dungeons);
            sites.clear();
            sites.putAll(other.sites);
            sitesChanged();
            events.clear();
            events.putAll(other.events);
            guiLayouts.clear();
            guiLayouts.putAll(other.guiLayouts);
            scripts.clear();
            scripts.putAll(other.scripts);
            animations.clear();
            animationChanges.incrementAndGet();
            animations.putAll(other.animations);
            modelPresets.clear();
            modelPresets.putAll(other.modelPresets);
            for (var template : other.templates.all()) {
                for (var dependent : other.templates.dependentSpawners(template.getId())) {
                    templates.registerSpawner(template.getId(), dependent);
                }
            }
            revision.incrementAndGet();
        } finally {
            other.rwLock.readLock().unlock();
            rwLock.writeLock().unlock();
        }
    }

    public void clear() {
        rwLock.writeLock().lock();
        try {
            npcs.clear();
            dialogues.clear();
            factions.clear();
            quests.clear();
            transportLocations.clear();
            templates.clear();
            spawners.clear();
            worldTools.clear();
            recipes.clear();
            scenes.clear();
            transforms.clear();
            regions.clear();
            regionChanges.incrementAndGet();
            titles.clear();
            checks.clear();
            boards.clear();
            sites.clear();
            sitesChanged();
            dungeons.clear();
            events.clear();
            naturalSpawns.clear();
            guiLayouts.clear();
            scripts.clear();
            animations.clear();
            animationChanges.incrementAndGet();
            modelPresets.clear();
            revision.incrementAndGet();
        } finally {
            rwLock.writeLock().unlock();
        }
    }
}
