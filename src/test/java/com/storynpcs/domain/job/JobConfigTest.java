package com.storynpcs.domain.job;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.npc.NpcItemStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobConfigTest {

    private static final NamespacedId ZOMBIE = NamespacedId.of("minecraft:zombie");
    private static final NamespacedId WOLF = NamespacedId.of("minecraft:wolf");

    private static JobConfig load(String job) {
        return NpcDefinitionSerde.fromJson("{\"id\":\"storynpcs:a\",\"job\":" + job + "}").orElseThrow().getJob();
    }

    @Test
    @DisplayName("Files from before there were lists still work as they did")
    void olderFiles() {
        JobConfig giver = load("{\"type\":\"ITEM_GIVER\",\"itemId\":\"minecraft:bread\",\"itemCount\":3}");
        giver.validate();
        assertEquals(List.of(NpcItemStack.of(NamespacedId.of("minecraft:bread"), 3, "")), giver.effectiveGifts());
        assertEquals(JobConfig.GiftRepeat.TIMER, giver.getGiftRepeat());
        assertEquals(JobConfig.GiftMode.ALL, giver.getGiftMode());

        JobConfig summoner = load("{\"type\":\"SPAWNER\",\"spawnDefinitionId\":\"storynpcs:goblin\"}");
        summoner.validate();
        assertEquals("[storynpcs:goblin]", summoner.effectiveSpawns().toString());
        assertEquals(JobConfig.SpawnWhen.ALWAYS, summoner.getSpawnWhen());

        JobConfig healer = load("{\"type\":\"HEALER\"}");
        assertEquals(1.0, healer.getHealAmount());
        assertEquals(JobConfig.HealWho.PLAYERS, healer.getHealWho());
    }

    @Test
    @DisplayName("The lists survive saving, and an id listed twice counts once")
    void roundTrip() {
        var npc = new NpcDefinition(NamespacedId.of("storynpcs:a"), "A");
        var job = new JobConfig(JobType.SPAWNER);
        job.setSpawnMobs(List.of(ZOMBIE, WOLF, ZOMBIE));
        job.setSpawnOrder(JobConfig.SpawnOrder.RANDOM);
        job.setSpawnWhen(JobConfig.SpawnWhen.FIGHTING);
        job.setSpawnsLeave(true);
        job.setHealEffects(List.of(new JobEffect(NamespacedId.of("minecraft:speed"), 2)));
        npc.setJob(job);
        JobConfig back = NpcDefinitionSerde.fromJson(NpcDefinitionSerde.toJson(npc)).orElseThrow().getJob();
        back.validate();
        assertEquals(List.of(ZOMBIE, WOLF), back.getSpawnMobs());
        assertEquals(JobConfig.SpawnOrder.RANDOM, back.getSpawnOrder());
        assertEquals(JobConfig.SpawnWhen.FIGHTING, back.getSpawnWhen());
        assertTrue(back.isSpawnsLeave());
        assertEquals(job.getHealEffects(), back.getHealEffects());
    }

    @Test
    @DisplayName("A guard goes by its list first, then by the kind of mob")
    void guards() {
        var job = new JobConfig(JobType.GUARD);
        assertTrue(job.guardsAgainst(ZOMBIE, true, false));
        assertFalse(job.guardsAgainst(WOLF, false, true));
        job.setGuardAlso(List.of(WOLF));
        assertTrue(job.guardsAgainst(WOLF, false, true));
        job.setGuardSpares(List.of(ZOMBIE, WOLF));
        assertFalse(job.guardsAgainst(ZOMBIE, true, false));
        assertFalse(job.guardsAgainst(WOLF, false, true), "leaving alone wins");
        job.setGuardSpares(null);
        job.setGuardAgainst(JobConfig.GuardAgainst.LISTED);
        assertFalse(job.guardsAgainst(ZOMBIE, true, false));
        assertTrue(job.guardsAgainst(WOLF, false, true));
    }

    @Test
    void bounds() {
        var job = new JobConfig(JobType.HEALER);
        assertThrows(IllegalArgumentException.class, () -> job.setHealAmount(-1));
        assertThrows(IllegalArgumentException.class, () -> job.setHealAmount(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> job.setHealEffectTicks(0));
        assertThrows(IllegalArgumentException.class, () -> new JobEffect(NamespacedId.of("minecraft:speed"), 10));
        assertThrows(IllegalArgumentException.class, () -> job.setGifts(Collections.nCopies(
                JobConfig.MAX_GIFTS + 1, NpcItemStack.single(NamespacedId.of("minecraft:bread")))));
        assertThrows(IllegalStateException.class, () -> new JobConfig(JobType.SPAWNER).validate());
        assertThrows(IllegalStateException.class, () -> new JobConfig(JobType.ITEM_GIVER).validate());
    }
}
