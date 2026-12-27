package com.storynpcs.domain.npc;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.service.StoryNpcsApplicationService;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DropLogTest {

    private static final NamespacedId CHIEF = NamespacedId.of("storynpcs:chief");
    private static final String NAMED = "{\"minecraft:custom_name\":\"\\\"Fang\\\"\"}";

    private static NpcItemStack item(String id, int count, String data) {
        return NpcItemStack.of(NamespacedId.of(id), count, data);
    }

    private static NpcInventory drops() {
        NpcInventory inventory = new NpcInventory();
        inventory.setDrop(3, item("minecraft:emerald", 5, ""), 50);
        inventory.setDrop(4, item("minecraft:iron_sword", 1, NAMED), 5);
        inventory.setDrop(7, item("minecraft:emerald", 1, ""), 50);
        inventory.setDrop(8, item("minecraft:iron_sword", 1, ""), 100);
        inventory.setDrop(9, item("minecraft:dirt", 1, ""), 0);
        return inventory;
    }

    @Test
    void eachItemHasOneSlotAndWhatNeverFallsHasNone() {
        var slots = DropLog.of(drops());
        assertThat(slots).extracting(DropLog.Slot::key).containsExactly(
                "minecraft:emerald", "minecraft:iron_sword" + NAMED, "minecraft:iron_sword");
        assertThat(slots).extracting(DropLog.Slot::chancePercent).containsExactly(75, 5, 100);
        assertThat(slots.get(1).key()).isEqualTo(DropLog.key(item("minecraft:iron_sword", 3, NAMED)));
        assertThat(DropLog.found(slots, Map.of("minecraft:emerald", 9, "minecraft:apple", 1))).isEqualTo(1);
        NpcInventory nothing = drops();
        nothing.setLootMode(NpcInventory.LootMode.NOTHING);
        assertThat(DropLog.of(nothing)).isEmpty();
        assertThat(DropLog.of(null)).isEmpty();
    }

    @Test
    void bossesAreThoseWithABarOrABossFight() {
        NpcDefinition npc = new NpcDefinition(CHIEF, "Chief");
        assertThat(DropLog.isBoss(npc)).isFalse();
        npc.getDisplay().setBossBarMode(1);
        assertThat(DropLog.isBoss(npc)).isTrue();
    }

    @Test
    void defeatsAndDropsAreCountedKeptAndAskedFor(@TempDir Path folder) throws Exception {
        var registry = new DefinitionRegistry();
        NpcDefinition chief = new NpcDefinition(CHIEF, "Chief");
        chief.setInventory(drops());
        registry.registerNpc(chief);
        var progressions = new ProgressionRepository(folder);
        var service = new StoryNpcsApplicationService(registry, progressions, new EventPublisher());
        UUID player = UUID.randomUUID();
        var twice = List.of(new DialogueCondition(DialogueCondition.Type.NPC_DEFEATS, CHIEF.toString(), ">=", "2"));
        var two = List.of(new DialogueCondition(DialogueCondition.Type.BOSS_DROPS, CHIEF.toString(), ">=", "2"));

        service.addNpcDefeats(player, CHIEF, 1);
        assertThat(service.meetsConditions(player, twice)).isFalse();
        service.addNpcDefeats(player, CHIEF, 1);
        assertThat(service.meetsConditions(player, twice)).isTrue();

        assertThat(service.addBossDrop(player, CHIEF, "minecraft:emerald", 5)).as("new").isTrue();
        assertThat(service.addBossDrop(player, CHIEF, "minecraft:emerald", 2)).as("known").isFalse();
        service.addBossDrop(player, CHIEF, "minecraft:apple", 1);
        assertThat(service.meetsConditions(player, two)).as("what is no drop any more does not count").isFalse();
        service.addBossDrop(player, CHIEF, "minecraft:iron_sword", 1);
        assertThat(service.meetsConditions(player, two)).isTrue();

        progressions.save(player);
        PlayerProgression loaded = new ProgressionRepository(folder).getOrCreate(player);
        assertThat(loaded.getNpcDefeats(CHIEF)).isEqualTo(2);
        assertThat(loaded.getBossDrops(CHIEF)).containsEntry("minecraft:emerald", 7);
        PlayerProgression copy = loaded.copy();
        loaded.addBossDrop(CHIEF, "minecraft:emerald", 1);
        loaded.setNpcDefeats(CHIEF, 9);
        assertThat(copy.getBossDrops(CHIEF)).containsEntry("minecraft:emerald", 7);
        loaded.restoreFrom(copy);
        assertThat(loaded.getNpcDefeats(CHIEF)).isEqualTo(2);

        service.clearBossLog(player, CHIEF);
        assertThat(progressions.getOrCreate(player).beatenNpcs()).isEmpty();
    }
}
