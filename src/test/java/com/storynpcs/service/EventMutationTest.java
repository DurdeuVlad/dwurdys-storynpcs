package com.storynpcs.service;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.domain.worldevent.EventStage;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EventMutationTest {

    private static final NamespacedId ID = NamespacedId.of("storynpcs:raid");

    private static WorldEvent raid() {
        WorldEvent raid = new WorldEvent(ID, "Raid");
        raid.getPlace().setNearPlayer(true);
        EventStage wave = new EventStage();
        wave.setEnemies(List.of(new EventSquad(NamespacedId.of("minecraft:zombie"), 3)));
        raid.setStages(List.of(wave));
        return raid;
    }

    private static MutationRequest request(String action, long revision) {
        String capability = action.equals("delete") ? "event.delete" : "event.mutate";
        return new MutationRequest("event." + action, "command", capability, ID, revision, UUID.randomUUID(), 2);
    }

    @Test
    @DisplayName("An event is saved, does not change with the object it came from, and is deleted")
    void savedAndDeleted(@TempDir Path folder) {
        DefinitionRegistry registry = new DefinitionRegistry();
        var service = new StoryNpcsApplicationService(registry, new ProgressionRepository(folder), new EventPublisher());
        WorldEvent mine = raid();
        var saved = service.saveEvent(request("replace", 0), mine);
        assertThat(saved.newlyApplied()).as(saved.formatReport(5)).isTrue();
        mine.getStages().get(0).setPauseSeconds(99);
        assertThat(registry.getEvent(ID).orElseThrow().getStages().get(0).getPauseSeconds()).isEqualTo(5);
        assertThat(service.saveEvent(request("replace", 0), raid()).applied()).as("an old revision").isFalse();

        WorldEvent empty = raid();
        empty.setStages(List.of());
        assertThat(service.saveEvent(request("replace", service.currentRevision("event", ID)), empty).applied()).isFalse();
        assertThat(service.deleteEvent(request("delete", service.currentRevision("event", ID))).applied()).isTrue();
        assertThat(registry.getAllEvents()).isEmpty();
    }
}
