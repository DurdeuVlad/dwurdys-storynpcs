package com.storynpcs.service;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.api.event.RegionEvent;
import com.storynpcs.api.event.StoryNpcsEvent;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.transport.TransportLocation;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RegionMutationTest {

    private static final NamespacedId ID = NamespacedId.of("storynpcs:dark_wood");

    @TempDir Path folder;

    private final DefinitionRegistry registry = new DefinitionRegistry();
    private final List<StoryNpcsEvent> events = new ArrayList<>();
    private StoryNpcsApplicationService service;

    @BeforeEach
    void setUp() {
        var publisher = new EventPublisher();
        publisher.register(events::add);
        service = new StoryNpcsApplicationService(registry, new ProgressionRepository(folder), publisher);
    }

    private static Region region() {
        Region region = new Region();
        region.setId(ID);
        region.setName("Dark Wood");
        region.setAreas(List.of(new RegionArea(0, 0, 0, 10, 10, 10)));
        return region;
    }

    private static MutationRequest request(String action, long revision) {
        String capability = action.equals("delete") ? "region.delete" : "region.mutate";
        return new MutationRequest("region." + action, "command", capability, ID, revision, UUID.randomUUID(), 2);
    }

    @Test
    @DisplayName("A region is saved, does not change with the object it came from, and is deleted")
    void savedAndDeleted() {
        Region mine = region();
        var saved = service.saveRegion(request("replace", 0), mine);
        assertThat(saved.newlyApplied()).as(saved.formatReport(5)).isTrue();
        mine.setName("Changed behind the back");
        assertThat(registry.getRegion(ID).orElseThrow().getName()).isEqualTo("Dark Wood");

        assertThat(service.saveRegion(request("replace", 0), region()).applied()).as("an old revision").isFalse();
        assertThat(service.deleteRegion(request("delete", service.currentRevision("region", ID))).applied()).isTrue();
        assertThat(registry.getRegion(ID)).isEmpty();
    }

    @Test
    @DisplayName("One with a mistake is not saved")
    void mistakes() {
        Region reversed = region();
        reversed.setMinLevel(20);
        reversed.setMaxLevel(10);
        assertThat(service.saveRegion(request("replace", 0), reversed).applied()).isFalse();
        assertThat(registry.getRegion(ID)).isEmpty();
    }

    @Test
    @DisplayName("A player finds a region once, until it is forgotten")
    void foundOnce() {
        UUID player = UUID.randomUUID();
        assertThat(service.findRegion(player, ID)).isTrue();
        assertThat(service.findRegion(player, ID)).isFalse();
        assertThat(events).filteredOn(RegionEvent.class::isInstance).hasSize(1);
        assertThat(service.forgetRegions(player, NamespacedId.of("storynpcs:other"))).isZero();
        assertThat(service.forgetRegions(player, null)).isEqualTo(1);
        assertThat(service.findRegion(player, ID)).isTrue();
    }

    @Test
    @DisplayName("A travel place keeps the item that it is paid with")
    void feeItemOfTravelPlaces() {
        NamespacedId harbor = NamespacedId.of("storynpcs:harbor");
        var place = new TransportLocation(harbor, "Harbor", "minecraft:overworld", 0, 64, 0);
        place.setFeeItem(ItemKind.of("minecraft:diamond"));
        assertThat(service.saveTransportLocation(place).isValid()).isTrue();
        assertThat(registry.getTransportLocation(harbor).orElseThrow().getFeeItem()).isEqualTo(ItemKind.of("minecraft:diamond"));
    }
}
