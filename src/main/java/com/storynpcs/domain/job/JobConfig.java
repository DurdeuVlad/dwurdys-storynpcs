package com.storynpcs.domain.job;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.npc.NpcItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * Typed per-job configuration (P6-4). Every job shares the common lifecycle
 * surface — enabled, tick budget, pause-on-unload — plus its own bounded
 * knobs. Invalid configs fail at load via bounded setters.
 */
public class JobConfig {

    /** What a giver hands over: everything, one thing at random, or only what the player does not carry. */
    public enum GiftMode { ALL, RANDOM, MISSING }

    /** When a player gets the next gift: after a pause, never, or on the next Minecraft day. */
    public enum GiftRepeat { TIMER, ONCE, DAILY }

    /** Whom a healer treats. Friends and enemies follow from its faction; monsters are always enemies. */
    public enum HealWho { PLAYERS, FRIENDS, ENEMIES, EVERYONE }

    /** Which mobs a guard goes for on its own. */
    public enum GuardAgainst { MONSTERS, MONSTERS_AND_ANIMALS, LISTED }

    public enum SpawnOrder { IN_TURN, RANDOM }

    public enum SpawnWhen { ALWAYS, FIGHTING }

    /**
     * Where a cook has its ingredients from. With its own it cooks for show, uses nothing up and leaves no
     * meal behind; otherwise it takes them out of chests nearby and puts the meals back there.
     */
    public enum CookSupplies { OWN, CHEST }

    public static final int MAX_GIFTS = 18;
    public static final int MAX_GIFT_CONDITIONS = 8;
    public static final int MAX_EFFECTS = 8;
    public static final int MAX_SPAWN_KINDS = 16;
    public static final int MAX_GUARD_MOBS = 128;
    public static final int MAX_MEALS = 16;

    @JsonProperty(required = true)
    private JobType type;

    @JsonProperty
    private boolean enabled = true;

    /** Ticks between job handler runs — the observable per-job budget. */
    @JsonProperty
    private int tickPeriod = 20;

    /** Pause the job when the actor is unloaded rather than resuming blindly. */
    @JsonProperty
    private boolean pauseOnUnload = true;

    // --- per-job bounded knobs (unused fields ignored per type) -------------

    /** SPAWNER: entities spawned per cycle. */
    @JsonProperty
    private int spawnCount = 1;
    /** SPAWNER: max living spawned entities owned by this job. */
    @JsonProperty
    private int maxSpawnedAlive = 8;
    /** SPAWNER: the one NPC it calls, from before there was a list. Counts only while the list is empty. */
    @JsonProperty
    private NamespacedId spawnDefinitionId;
    /** SPAWNER: the NPCs it calls. */
    @JsonProperty
    private List<NamespacedId> spawns = new ArrayList<>();
    /** SPAWNER: the mobs it calls, by entity type, after the NPCs. */
    @JsonProperty
    private List<NamespacedId> spawnMobs = new ArrayList<>();
    @JsonProperty
    private SpawnOrder spawnOrder = SpawnOrder.IN_TURN;
    @JsonProperty
    private SpawnWhen spawnWhen = SpawnWhen.ALWAYS;
    /** SPAWNER: whoever it called disappears when its fight is over. */
    @JsonProperty
    private boolean spawnsLeave;

    /** FARMER/BUILDER/COOK: work radius in blocks. */
    @JsonProperty
    private double workRadiusBlocks = 8.0;

    /** ITEM_GIVER: the one item it gives, from before there was a list. Counts only while the list is empty. */
    @JsonProperty
    private NamespacedId itemId;
    /** ITEM_GIVER: how many of {@link #itemId}. */
    @JsonProperty
    private int itemCount = 1;
    /** ITEM_GIVER: what it gives. */
    @JsonProperty
    private List<NpcItemStack> gifts = new ArrayList<>();
    @JsonProperty
    private GiftMode giftMode = GiftMode.ALL;
    @JsonProperty
    private GiftRepeat giftRepeat = GiftRepeat.TIMER;
    /** ITEM_GIVER: all must hold, or the player gets nothing. */
    @JsonProperty
    private List<DialogueCondition> giftConditions = new ArrayList<>();
    /** ITEM_GIVER: cooldown between interactions per player. */
    @JsonProperty
    private int interactionCooldownTicks = 6_000;

    /** GUARD/HEALER/BARD: effect radius or patrol radius in blocks. */
    @JsonProperty
    private double effectRadiusBlocks = 12.0;

    /** HEALER: health per cycle, 0 for none. Enemies are never healed. */
    @JsonProperty
    private double healAmount = 1.0;
    @JsonProperty
    private HealWho healWho = HealWho.PLAYERS;
    /** HEALER: effects given to everybody it treats, hurt or not. */
    @JsonProperty
    private List<JobEffect> healEffects = new ArrayList<>();
    @JsonProperty
    private int healEffectTicks = 200;

    /** GUARD: which mobs it goes for on its own; NPCs and players are a matter of factions. */
    @JsonProperty
    private GuardAgainst guardAgainst = GuardAgainst.MONSTERS;
    /** GUARD: entity types it attacks as well. */
    @JsonProperty
    private List<NamespacedId> guardAlso = new ArrayList<>();
    /** GUARD: entity types it leaves alone, whatever else is set. */
    @JsonProperty
    private List<NamespacedId> guardSpares = new ArrayList<>();

    /** CHUNK_LOADER: chunks kept loaded (bounded — never unbounded world load). */
    @JsonProperty
    private int chunkRadius = 1;

    /** CONVERSATION/PUPPET: spoken line or animation cycle id. */
    @JsonProperty
    private NamespacedId scriptId;

    /**
     * BUILDER: schematic name resolvable through {@code SchematicStore}. Without one, an NPC
     * that walks to its work builds what builder blocks nearby ask for.
     */
    @JsonProperty
    private NamespacedId buildSchematicId;

    /**
     * BUILDER: re-submit the build once the previous plan drains — the target's
     * maintain semantics (broken cells get replaced). Bounded by the build
     * service's global per-tick budget and active-build cap; default on.
     */
    @JsonProperty
    private boolean buildMaintain = true;

    /**
     * FARMER/BUILDER/COOK: the NPC walks to its work and does it by hand. When off,
     * it stands still and the work happens around it.
     */
    @JsonProperty
    private boolean walkToWork = true;

    /** BUILDER: how fast an NPC that walks to its work places blocks. */
    @JsonProperty
    private int buildBlocksPerSecond = 5;

    /** FARMER: also cuts ripe crops, sows them again and brings the harvest to a chest nearby. */
    @JsonProperty
    private boolean farmHarvest;

    /**
     * COOK: the meals it cooks, one after the other. While the list is empty, a cook for a shop cooks what
     * the shop sells, and any other cook everything it can.
     */
    @JsonProperty
    private List<NamespacedId> cookMeals = new ArrayList<>();
    @JsonProperty
    private CookSupplies cookSupplies = CookSupplies.OWN;
    /** COOK: a cooked meal fills up what the NPC's own shop has sold of it. */
    @JsonProperty
    private boolean cookForShop;
    /** COOK: rest between two dishes. */
    @JsonProperty
    private int cookPauseTicks = 200;

    public JobConfig() {}

    public JobConfig(JobType type) {
        this.type = type;
    }

    public JobType getType() { return type; }
    public void setType(JobType type) { this.type = type; }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public int getTickPeriod() { return tickPeriod; }
    public void setTickPeriod(int tickPeriod) {
        if (tickPeriod < 1 || tickPeriod > 72_000) {
            throw new IllegalArgumentException("tickPeriod must be in [1,72000]");
        }
        this.tickPeriod = tickPeriod;
    }

    public boolean isPauseOnUnload() { return pauseOnUnload; }
    public void setPauseOnUnload(boolean pauseOnUnload) { this.pauseOnUnload = pauseOnUnload; }

    public int getSpawnCount() { return spawnCount; }
    public void setSpawnCount(int spawnCount) {
        if (spawnCount < 1 || spawnCount > 32) {
            throw new IllegalArgumentException("spawnCount must be in [1,32]");
        }
        this.spawnCount = spawnCount;
    }

    public int getMaxSpawnedAlive() { return maxSpawnedAlive; }
    public void setMaxSpawnedAlive(int maxSpawnedAlive) {
        if (maxSpawnedAlive < 1 || maxSpawnedAlive > 64) {
            throw new IllegalArgumentException("maxSpawnedAlive must be in [1,64]");
        }
        this.maxSpawnedAlive = maxSpawnedAlive;
    }

    public NamespacedId getSpawnDefinitionId() { return spawnDefinitionId; }
    public void setSpawnDefinitionId(NamespacedId spawnDefinitionId) { this.spawnDefinitionId = spawnDefinitionId; }

    public double getWorkRadiusBlocks() { return workRadiusBlocks; }
    public void setWorkRadiusBlocks(double workRadiusBlocks) {
        if (workRadiusBlocks <= 0 || workRadiusBlocks > 64) {
            throw new IllegalArgumentException("workRadiusBlocks must be in (0,64]");
        }
        this.workRadiusBlocks = workRadiusBlocks;
    }

    public NamespacedId getItemId() { return itemId; }
    public void setItemId(NamespacedId itemId) { this.itemId = itemId; }

    public int getItemCount() { return itemCount; }
    public void setItemCount(int itemCount) {
        if (itemCount < 1 || itemCount > 64) {
            throw new IllegalArgumentException("itemCount must be in [1,64]");
        }
        this.itemCount = itemCount;
    }

    public int getInteractionCooldownTicks() { return interactionCooldownTicks; }
    public void setInteractionCooldownTicks(int interactionCooldownTicks) {
        if (interactionCooldownTicks < 0) {
            throw new IllegalArgumentException("interactionCooldownTicks must be >= 0");
        }
        this.interactionCooldownTicks = interactionCooldownTicks;
    }

    public double getEffectRadiusBlocks() { return effectRadiusBlocks; }
    public void setEffectRadiusBlocks(double effectRadiusBlocks) {
        if (effectRadiusBlocks <= 0 || effectRadiusBlocks > 64) {
            throw new IllegalArgumentException("effectRadiusBlocks must be in (0,64]");
        }
        this.effectRadiusBlocks = effectRadiusBlocks;
    }

    public int getChunkRadius() { return chunkRadius; }
    public void setChunkRadius(int chunkRadius) {
        if (chunkRadius < 0 || chunkRadius > 4) {
            throw new IllegalArgumentException("chunkRadius must be in [0,4]");
        }
        this.chunkRadius = chunkRadius;
    }

    public NamespacedId getScriptId() { return scriptId; }
    public void setScriptId(NamespacedId scriptId) { this.scriptId = scriptId; }

    public NamespacedId getBuildSchematicId() { return buildSchematicId; }
    public void setBuildSchematicId(NamespacedId buildSchematicId) { this.buildSchematicId = buildSchematicId; }

    public boolean isBuildMaintain() { return buildMaintain; }
    public void setBuildMaintain(boolean buildMaintain) { this.buildMaintain = buildMaintain; }

    public boolean isWalkToWork() { return walkToWork; }
    public void setWalkToWork(boolean walkToWork) { this.walkToWork = walkToWork; }

    public int getBuildBlocksPerSecond() { return buildBlocksPerSecond; }
    public void setBuildBlocksPerSecond(int buildBlocksPerSecond) {
        if (buildBlocksPerSecond < 1 || buildBlocksPerSecond > 200) {
            throw new IllegalArgumentException("buildBlocksPerSecond must be in [1,200]");
        }
        this.buildBlocksPerSecond = buildBlocksPerSecond;
    }

    public boolean isFarmHarvest() { return farmHarvest; }
    public void setFarmHarvest(boolean farmHarvest) { this.farmHarvest = farmHarvest; }

    public List<NamespacedId> getCookMeals() { return List.copyOf(cookMeals); }
    public void setCookMeals(Collection<NamespacedId> cookMeals) {
        this.cookMeals = bounded(distinct(cookMeals), MAX_MEALS, "cookMeals");
    }

    public CookSupplies getCookSupplies() { return cookSupplies; }
    public void setCookSupplies(CookSupplies cookSupplies) {
        this.cookSupplies = cookSupplies == null ? CookSupplies.OWN : cookSupplies;
    }

    public boolean isCookForShop() { return cookForShop; }
    public void setCookForShop(boolean cookForShop) { this.cookForShop = cookForShop; }

    public int getCookPauseTicks() { return cookPauseTicks; }
    public void setCookPauseTicks(int cookPauseTicks) {
        if (cookPauseTicks < 0 || cookPauseTicks > 72_000) {
            throw new IllegalArgumentException("cookPauseTicks must be in [0,72000]");
        }
        this.cookPauseTicks = cookPauseTicks;
    }

    /** What an ITEM_GIVER gives, also when the file still names a single item. */
    public List<NpcItemStack> effectiveGifts() {
        if (!gifts.isEmpty()) return List.copyOf(gifts);
        return itemId == null ? List.of() : List.of(NpcItemStack.of(itemId, itemCount, ""));
    }

    public List<NpcItemStack> getGifts() { return List.copyOf(gifts); }
    public void setGifts(Collection<NpcItemStack> gifts) { this.gifts = bounded(gifts, MAX_GIFTS, "gifts"); }

    public GiftMode getGiftMode() { return giftMode; }
    public void setGiftMode(GiftMode giftMode) { this.giftMode = giftMode == null ? GiftMode.ALL : giftMode; }

    public GiftRepeat getGiftRepeat() { return giftRepeat; }
    public void setGiftRepeat(GiftRepeat giftRepeat) {
        this.giftRepeat = giftRepeat == null ? GiftRepeat.TIMER : giftRepeat;
    }

    public List<DialogueCondition> getGiftConditions() { return List.copyOf(giftConditions); }
    public void setGiftConditions(Collection<DialogueCondition> giftConditions) {
        this.giftConditions = bounded(giftConditions, MAX_GIFT_CONDITIONS, "giftConditions");
    }

    public double getHealAmount() { return healAmount; }
    public void setHealAmount(double healAmount) {
        if (!(healAmount >= 0 && healAmount <= 100)) {
            throw new IllegalArgumentException("healAmount must be in [0,100]");
        }
        this.healAmount = healAmount;
    }

    public HealWho getHealWho() { return healWho; }
    public void setHealWho(HealWho healWho) { this.healWho = healWho == null ? HealWho.PLAYERS : healWho; }

    public List<JobEffect> getHealEffects() { return List.copyOf(healEffects); }
    public void setHealEffects(Collection<JobEffect> healEffects) {
        this.healEffects = bounded(healEffects, MAX_EFFECTS, "healEffects");
    }

    public int getHealEffectTicks() { return healEffectTicks; }
    public void setHealEffectTicks(int healEffectTicks) {
        if (healEffectTicks < 1 || healEffectTicks > 72_000) {
            throw new IllegalArgumentException("healEffectTicks must be in [1,72000]");
        }
        this.healEffectTicks = healEffectTicks;
    }

    public GuardAgainst getGuardAgainst() { return guardAgainst; }
    public void setGuardAgainst(GuardAgainst guardAgainst) {
        this.guardAgainst = guardAgainst == null ? GuardAgainst.MONSTERS : guardAgainst;
    }

    public List<NamespacedId> getGuardAlso() { return List.copyOf(guardAlso); }
    public void setGuardAlso(Collection<NamespacedId> guardAlso) {
        this.guardAlso = bounded(distinct(guardAlso), MAX_GUARD_MOBS, "guardAlso");
    }

    public List<NamespacedId> getGuardSpares() { return List.copyOf(guardSpares); }
    public void setGuardSpares(Collection<NamespacedId> guardSpares) {
        this.guardSpares = bounded(distinct(guardSpares), MAX_GUARD_MOBS, "guardSpares");
    }

    /** Whether a guard with this job attacks such a mob on its own. */
    public boolean guardsAgainst(NamespacedId entityType, boolean monster, boolean animal) {
        if (guardSpares.contains(entityType)) return false;
        return guardAlso.contains(entityType) || switch (guardAgainst) {
            case MONSTERS -> monster;
            case MONSTERS_AND_ANIMALS -> monster || animal;
            case LISTED -> false;
        };
    }

    /** The NPCs a SPAWNER calls, also when the file still names a single one. */
    public List<NamespacedId> effectiveSpawns() {
        if (!spawns.isEmpty() || !spawnMobs.isEmpty()) return List.copyOf(spawns);
        return spawnDefinitionId == null ? List.of() : List.of(spawnDefinitionId);
    }

    public List<NamespacedId> getSpawns() { return List.copyOf(spawns); }
    public void setSpawns(Collection<NamespacedId> spawns) {
        this.spawns = bounded(distinct(spawns), MAX_SPAWN_KINDS, "spawns");
    }

    public List<NamespacedId> getSpawnMobs() { return List.copyOf(spawnMobs); }
    public void setSpawnMobs(Collection<NamespacedId> spawnMobs) {
        this.spawnMobs = bounded(distinct(spawnMobs), MAX_SPAWN_KINDS, "spawnMobs");
    }

    public SpawnOrder getSpawnOrder() { return spawnOrder; }
    public void setSpawnOrder(SpawnOrder spawnOrder) {
        this.spawnOrder = spawnOrder == null ? SpawnOrder.IN_TURN : spawnOrder;
    }

    public SpawnWhen getSpawnWhen() { return spawnWhen; }
    public void setSpawnWhen(SpawnWhen spawnWhen) { this.spawnWhen = spawnWhen == null ? SpawnWhen.ALWAYS : spawnWhen; }

    public boolean isSpawnsLeave() { return spawnsLeave; }
    public void setSpawnsLeave(boolean spawnsLeave) { this.spawnsLeave = spawnsLeave; }

    private static Collection<NamespacedId> distinct(Collection<NamespacedId> ids) {
        return ids == null ? null : new LinkedHashSet<>(ids);
    }

    private static <T> List<T> bounded(Collection<T> values, int max, String name) {
        List<T> kept = new ArrayList<>();
        if (values != null) values.stream().filter(Objects::nonNull).forEach(kept::add);
        if (kept.size() > max) throw new IllegalArgumentException(name + " can hold at most " + max);
        return kept;
    }

    /** Per-type load-time validation beyond field bounds. */
    public void validate() {
        if (type == null) {
            throw new IllegalStateException("job type is required");
        }
        if (type == JobType.SPAWNER && effectiveSpawns().isEmpty() && spawnMobs.isEmpty()) {
            throw new IllegalStateException("SPAWNER job requires spawns or spawnMobs");
        }
        if (type == JobType.ITEM_GIVER && effectiveGifts().isEmpty()) {
            throw new IllegalStateException("ITEM_GIVER job requires gifts or itemId");
        }
        if (type == JobType.BUILDER && buildSchematicId == null && !walkToWork) {
            throw new IllegalStateException("BUILDER job requires buildSchematicId unless it walks to builder blocks");
        }
    }
}
