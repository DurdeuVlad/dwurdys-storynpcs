package com.storynpcs.runtime.quest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Escorts and defences that are going on now. They begin by themselves when a player with such a
 * step is there, and none of them outlives the server: the step simply begins anew.
 */
public final class Encounters {

    private static final int PERIOD_TICKS = 10;
    private static final double MEET_BLOCKS = 5.0;
    /** After a failure, so that nobody is attacked again while still picking up the pieces. */
    private static final int REST_TICKS = 300;

    private final StoryNpcs mod;
    private final List<Encounter> running = new ArrayList<>();
    /** By player and step, the tick from which on it may begin again. */
    private final Map<String, Integer> resting = new HashMap<>();

    Encounters(StoryNpcs mod) { this.mod = mod; }

    void clear() {
        running.clear();
        resting.clear();
    }

    /** A player has such a step open and nothing to do before it. */
    void approach(ServerPlayer player, Quest quest, QuestObjective step) {
        int now = player.level().getServer().getTickCount();
        if (step.getTarget() == null || step.getTarget().isBlank()
                || now < resting.getOrDefault(restKey(player, quest, step), 0)) return;
        if (step.getType() == QuestObjective.Type.ESCORT_NPC) escort(player, quest, step, now);
        else defend(player, quest, step, now);
    }

    private void escort(ServerPlayer player, Quest quest, QuestObjective step, int now) {
        boolean isBusy = running.stream().anyMatch(e -> e instanceof Escort escort && (escort.takesPart(player)
                || e.isStep(quest, step) && isOfParty(escort, player)));
        if (isBusy) return;
        String npcId = step.getTarget().trim();
        StoryNpcEntity original = null;
        if (guide().npcSpot(player, npcId).isPresent()) {
            original = near(player, npcId, MEET_BLOCKS);
            if (original == null) return; // the arrow leads to it
        }
        Escort escort = Escort.start(mod, quest, step, player, original, now);
        if (escort != null) running.add(escort);
    }

    private void defend(ServerPlayer player, Quest quest, QuestObjective step, int now) {
        String target = step.getTarget().trim();
        StoryNpcEntity npc = null;
        GuideSpot spot = null;
        if (guide().isNpc(target)) {
            npc = near(player, target, Defence.START_BLOCKS);
            if (npc == null || npc.getQuestPart() != null) return;
        } else {
            spot = guide().placeSpot(player, target).orElse(null);
            if (spot == null || !spot.isIn(Whereabouts.dimension(player.level()))
                    || spot.distanceTo(player.getX(), player.getY(), player.getZ())
                            > Math.min(Math.max(Defence.START_BLOCKS, spot.radius()), 32.0)) return;
            boolean isBusy = running.stream().anyMatch(e -> e instanceof Defence defence && e.isStep(quest, step)
                    && defence.isFor(player.level(), null));
            if (isBusy) return;
        }
        running.add(new Defence(mod, quest, step, player.level(), npc, spot, now));
    }

    private @Nullable StoryNpcEntity near(ServerPlayer player, String npcId, double blocks) {
        return guide().whereabouts().loaded(npcId).stream()
                .filter(npc -> npc.level() == player.level() && !npc.isHiddenDefeat()
                        && (npc.getQuestPart() == null || !npc.getQuestPart().isCopy())
                        && npc.distanceToSqr(player) <= blocks * blocks)
                .min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
    }

    private QuestGuide guide() { return mod.getQuestWorldTracker().guide(); }

    void tick(MinecraftServer server) {
        int now = server.getTickCount();
        if (now % PERIOD_TICKS != 0 || running.isEmpty()) return;
        for (Encounter encounter : List.copyOf(running)) {
            List<ServerPlayer> before = encounter.company;
            encounter.tick(server, now);
            if (!encounter.isOver()) continue;
            running.remove(encounter);
            for (ServerPlayer player : before) {
                resting.put(restKey(player, encounter.quest, encounter.step), now + REST_TICKS);
            }
        }
        resting.values().removeIf(until -> until < now);
    }

    void onDefeated(LivingEntity victim) { running.forEach(encounter -> encounter.attackers.beaten(victim)); }

    /** Whether a player who walks with a copy of this NPC must not see the NPC itself. */
    public boolean hides(StoryNpcEntity npc, ServerPlayer player) {
        for (Encounter encounter : running) {
            if (encounter instanceof Escort escort && escort.hides(npc, player)) return true;
        }
        return false;
    }

    private boolean isOfParty(Escort escort, ServerPlayer player) {
        return mod.getParties().othersOnline(player).stream().anyMatch(escort::isLed);
    }

    /** The escort that this player walks with, or whose party went on without them. */
    Optional<Escort> escortOf(ServerPlayer player, QuestObjective step) {
        return running.stream().filter(Escort.class::isInstance).map(Escort.class::cast)
                .filter(escort -> isSame(escort.step, step) && (escort.takesPart(player) || isOfParty(escort, player)))
                .findFirst();
    }

    /** Tasks of boards all have the same step id. */
    private static boolean isSame(QuestObjective a, QuestObjective b) {
        return a.getId().equals(b.getId()) && a.getTarget().equals(b.getTarget())
                && Objects.equals(a.getDestination(), b.getDestination());
    }

    private static String restKey(ServerPlayer player, Quest quest, QuestObjective step) {
        return player.getUUID() + "/" + quest.getId() + "/" + step.getId();
    }
}
