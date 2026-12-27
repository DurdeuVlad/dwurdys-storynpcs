package com.storynpcs.entity;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.level.LevelGrowth;
import com.storynpcs.domain.level.LevelRange;
import com.storynpcs.domain.level.LevelSource;
import com.storynpcs.domain.level.NpcLevel;
import com.storynpcs.domain.level.NpcRank;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * The level of one NPC and what it does to its health, damage and experience. The numbers of the
 * definition stay as they are; the level multiplies them, so that every change of the definition,
 * of the settings or of the level counts at once. Server only.
 */
final class NpcLeveling {

    static final Identifier HEALTH = Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, "level_health");
    static final Identifier DAMAGE = Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, "level_damage");
    /** How near a player must be for an NPC that follows the level of players. */
    private static final double PLAYER_BLOCKS = 64;

    private static final String KEY_LEVEL = "StoryNpcLevel";
    private static final String KEY_GIVEN = "StoryNpcLevelGiven";
    private static final String KEY_RANK = "StoryNpcLevelRank";
    private static final int NONE = 0;

    private final StoryNpcEntity npc;
    private int level = NONE;
    /** Somebody else decided on the level: the one who called this NPC, or a command. */
    private boolean given;
    /** Only for a given level: the rank that came with it, or null for that of the definition. */
    private NpcRank givenRank;
    private NpcRank rank = NpcRank.NORMAL;
    private double healthFactor = 1;
    private double damageFactor = 1;
    private double experienceFactor = 1;
    /** Health from the disk: the game cuts it to the health without a level before the level is known. */
    private float savedHealth = -1;

    NpcLeveling(StoryNpcEntity npc) { this.npc = npc; }

    int level() { return level; }
    NpcRank rank() { return rank; }
    double damage(double written) { return written * damageFactor; }
    double experienceFactor() { return experienceFactor; }

    /** The definition or something it stands on has changed. */
    void refresh() { update(true); }

    /** Now and then: the settings, the region or the players nearby may have changed. */
    void tick() {
        update(false);
        if (npc.getDefinition().isPresent()) savedHealth = -1;
    }

    /** One that comes back gets a new level of its range. */
    void onReturn() {
        if (!given) level = NONE;
        update(true);
    }

    void give(int newLevel, NpcRank newRank) {
        given = newLevel > NONE;
        givenRank = given ? newRank : null;
        level = Math.max(NONE, newLevel);
        update(true);
    }

    /** @param now also in the middle of a fight, where an NPC otherwise keeps its level */
    private void update(boolean now) {
        StoryNpcs mod = StoryNpcsAccess.mod(npc);
        if (mod == null || npc.level().isClientSide()) return;
        // NPCs near the world spawn are there before their files are read: their level has to wait, not go.
        if (npc.getDefinition().isEmpty()) return;
        NpcLevel written = npc.getDefinition().get().getLevel();
        boolean leveled = (written != null || given) && ServerSettings.LEVELS_ENABLED.get();
        if (!leveled) {
            // Kept for the day the owner turns levels on again; a definition without one forgets it.
            if (written == null && !given) level = NONE;
            apply(NONE, NpcRank.NORMAL, NpcLevel.STATS_AS_WRITTEN);
            return;
        }
        if (level == NONE || now || npc.getThreatManager().getCurrentTarget().isEmpty()) {
            level = choose(mod, written);
        }
        apply(level, givenRank != null ? givenRank : written == null ? NpcRank.NORMAL : written.getRank(),
                written == null ? 1 : written.getStatsFor());
    }

    private int choose(StoryNpcs mod, NpcLevel written) {
        int highest = ServerSettings.LEVELS_MAX_LEVEL.get().intValue();
        if (given) return Math.min(level, highest);
        LevelRange range = written.getRange();
        if (written.getFrom() == LevelSource.PLAYERS) {
            range = range.upTo(highest);
            var player = npc.level().getNearestPlayer(npc.getX(), npc.getY(), npc.getZ(), PLAYER_BLOCKS,
                    EntitySelector.NO_SPECTATORS);
            if (player instanceof ServerPlayer near) {
                return range.clamp(mod.getPlayerLevels().together(near) + written.getAbovePlayers());
            }
            return level == NONE ? range.min() : range.clamp(level);
        }
        if (written.getFrom() == LevelSource.REGION) {
            range = mod.getRegions().levelsAt(npc.level(), npc.homeOrPlace()).orElse(range);
        }
        range = range.upTo(highest);
        return range.contains(level) ? level : range.pick(new java.util.Random(npc.getRandom().nextLong()));
    }

    private void apply(int newLevel, NpcRank newRank, int statsFor) {
        rank = newRank;
        LevelGrowth growth = newLevel == NONE ? null : ServerSettings.levelGrowth();
        healthFactor = growth == null ? 1 : growth.health().factor(newLevel, newRank, statsFor);
        damageFactor = growth == null ? 1 : growth.damage().factor(newLevel, newRank, statsFor);
        experienceFactor = growth == null ? 1 : growth.experience().factor(newLevel, newRank, statsFor);
        float before = npc.getMaxHealth();
        npc.applyModifier(HEALTH, Attributes.MAX_HEALTH, healthFactor - 1, Operation.ADD_MULTIPLIED_TOTAL);
        npc.applyModifier(DAMAGE, Attributes.ATTACK_DAMAGE, damageFactor - 1, Operation.ADD_MULTIPLIED_TOTAL);
        float after = npc.getMaxHealth();
        if (savedHealth >= 0 && after != before) {
            npc.setHealth(savedHealth);
            savedHealth = -1;
        } else if (after != before && npc.getHealth() > 0 && !npc.isHiddenDefeat()) {
            npc.setHealth(npc.getHealth() / before * after);
        }
        npc.showLevel(ServerSettings.LEVELS_SHOW_ON_NPCS.get() ? newLevel : NONE, newRank);
    }

    /** Its wounds from before are healed, also those that are not counted yet. */
    void forgetWounds() { savedHealth = -1; }

    // ---- disk ----

    void save(CompoundTag tag) {
        if (level == NONE) return;
        tag.putInt(KEY_LEVEL, level);
        if (given) tag.putBoolean(KEY_GIVEN, true);
        if (givenRank != null) tag.putString(KEY_RANK, givenRank.name());
    }

    /** Before the definition is known. */
    void load(CompoundTag tag) {
        level = Math.max(NONE, tag.getIntOr(KEY_LEVEL, 0));
        given = level != NONE && tag.getBooleanOr(KEY_GIVEN, false);
        givenRank = null;
        for (NpcRank one : NpcRank.values()) {
            if (given && one.name().equals(tag.getStringOr(KEY_RANK, ""))) givenRank = one;
        }
        savedHealth = tag.get("Health") instanceof net.minecraft.nbt.NumericTag ? tag.getFloatOr("Health", 0.0F) : -1;
    }
}
