package com.storynpcs.runtime.quest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.entity.QuestPart;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Waves of enemies come for an NPC or a place. Everybody near who has the step takes part, in a
 * party or not. A wave that was beaten stays beaten when a later one is lost.
 */
final class Defence extends Encounter implements QuestPart {

    static final double START_BLOCKS = 12.0;
    private static final double AWAY_BLOCKS = 48.0;
    private static final int AWAY_TICKS = 200;

    private enum Phase { WAIT, FIGHT }

    private final ServerLevel level;
    private final @Nullable StoryNpcEntity npc;
    private final BlockPos place;
    private final ServerBossEvent enemies = bar(BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
    private final ServerBossEvent health;
    private Phase phase = Phase.WAIT;
    private int phaseEnds;
    private int lastSeen;
    private boolean fallen;

    /** @param npc whom to defend; null for a place */
    Defence(StoryNpcs mod, Quest quest, QuestObjective step, ServerLevel level, @Nullable StoryNpcEntity npc,
            @Nullable GuideSpot spot, int now) {
        super(mod, quest, step);
        this.level = level;
        this.npc = npc;
        this.place = npc != null ? npc.blockPosition() : BlockPos.containing(spot.x(), spot.y(), spot.z());
        this.health = npc == null ? null : bar(BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.PROGRESS);
        this.lastSeen = now;
        this.phaseEnds = now + ServerSettings.ESCORT_READY_SECONDS.get().intValue() * 20;
        if (npc != null) npc.setQuestPart(this);
        gather();
        warn();
    }

    boolean isFor(ServerLevel level, @Nullable StoryNpcEntity npc) { return this.level == level && this.npc == npc; }

    @Override
    public boolean isCopy() { return false; }

    @Override
    public boolean onFall(DamageSource source) {
        // Whoever removes the NPC with a command, or drops it into the void, means it.
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        fallen = true;
        return true;
    }

    private BlockPos middle() { return npc != null ? npc.blockPosition() : place; }

    private void gather() {
        BlockPos middle = middle();
        setCompany(level.players().stream()
                .filter(player -> player.blockPosition().distSqr(middle) <= AWAY_BLOCKS * AWAY_BLOCKS)
                .filter(this::canTakePart).toList());
    }

    @Override
    void tick(MinecraftServer server, int now) {
        gather();
        if (fallen) {
            tell(ChatFormatting.RED, "fell", npc.getName());
            end();
            return;
        }
        if (npc != null && (npc.isRemoved() || !npc.isAlive())) {
            end();
            return;
        }
        if (company.isEmpty()) {
            if (now - lastSeen >= AWAY_TICKS) end();
            else attackers.tick(level, middle(), targets(), now);
            return;
        }
        lastSeen = now;
        if (health != null) show(health, npc.getName(), npc.getHealth() / npc.getMaxHealth());
        if (phase == Phase.WAIT) waitForWave(now);
        else fight(now);
    }

    private void waitForWave(int now) {
        int left = (phaseEnds - now + 19) / 20;
        if (left > 0) {
            show(enemies, text("ready", left), 1.0F);
            return;
        }
        phase = Phase.FIGHT;
        helpers.clear();
        gather();
        attackers.call(step.getEnemyCount(), now);
        warn();
    }

    private void fight(int now) {
        attackers.tick(level, middle(), targets(), now);
        if (!attackers.areBeaten()) {
            show(enemies, waveName(), attackers.share());
            return;
        }
        phase = Phase.WAIT;
        phaseEnds = now + ServerSettings.ESCORT_BREAK_SECONDS.get().intValue() * 20;
        for (ServerPlayer player : allWhoHelped(level.getServer())) mod.getQuestWorldTracker().countOne(player, quest, step);
        gather();
        if (company.isEmpty()) end();
    }

    /** Those who joined later have more waves to go; the bar counts for whoever is farthest. */
    private Component waveName() {
        int beaten = company.stream().mapToInt(player ->
                mod.getQuestWorldTracker().countOf(player, quest.getId(), step.getId())).max().orElse(0);
        return text("wave", Math.min(beaten + 1, step.getRequiredCount()), step.getRequiredCount(), attackers.left());
    }

    private List<LivingEntity> targets() {
        List<LivingEntity> targets = new ArrayList<>();
        for (ServerPlayer player : company) {
            if (npc != null) targets.add(npc);
            if (!player.isCreative()) targets.add(player);
        }
        return targets;
    }

    @Override
    void end() {
        super.end();
        if (npc != null && npc.getQuestPart() == this) {
            npc.setQuestPart(null);
            if (npc.isAlive()) npc.setHealth(npc.getMaxHealth());
        }
    }
}
