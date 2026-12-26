package com.storynpcs.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.api.event.FactionReputationChangeEvent;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.progression.PlayerDataRecord;
import com.storynpcs.domain.progression.PlayerDataRecord.Change;
import com.storynpcs.domain.progression.PlayerDataRecord.Kind;
import com.storynpcs.domain.progression.QuestProgressState.Status;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.transport.TransportLocation;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.DefinitionRegistry;

/** An operator looks at what is stored about a player and corrects it. */
class PlayerDataEditTest {

    private static final NamespacedId RATS = NamespacedId.of("storynpcs:rats");
    private static final NamespacedId GUILD = NamespacedId.of("storynpcs:guild");
    private static final NamespacedId MILL = NamespacedId.of("storynpcs:mill");
    private static final NamespacedId NOWHERE = NamespacedId.of("storynpcs:nowhere");

    @TempDir
    Path directory;

    private final UUID player = UUID.randomUUID();
    private final EventPublisher events = new EventPublisher();
    private StoryNpcsApplicationService service;

    @BeforeEach
    void start() throws Exception {
        var registry = new DefinitionRegistry();
        registry.registerFaction(new Faction(GUILD, "Guild", 1000, 0, 2000));
        registry.registerQuest(new Quest(RATS, "Rats!"));
        registry.registerTransportLocation(new TransportLocation(MILL, "Mill", "minecraft:overworld", 1, 2, 3));
        service = new StoryNpcsApplicationService(registry, new ProgressionRepository(directory), events);
    }

    private PlayerProgressionActionRequest request(String operation, UUID actor, int permission) {
        return new PlayerProgressionActionRequest(operation, "command", actor, player, UUID.randomUUID(), permission);
    }

    private AuthorizedActionResult edit(Change... changes) {
        return service.adminEditPlayerData(request("playerdata.edit", null, 2), List.of(changes));
    }

    private PlayerDataRecord seen() {
        return service.adminViewPlayerData(request("playerdata.read", null, 2)).record();
    }

    @Test
    @DisplayName("Every kind of change is stored, survives a restart and can be taken back")
    void changesAreStored() throws Exception {
        assertThat(edit(new Change(Kind.QUEST, RATS, "COMPLETED"), new Change(Kind.FACTION, GUILD, "1500"),
                new Change(Kind.PLACE, MILL, "yes")).applied()).isTrue();
        assertThat(seen()).isEqualTo(new PlayerDataRecord(Map.of(RATS, Status.COMPLETED), Map.of(GUILD, 1500),
                Set.of(MILL), Set.of(), 0));
        var afterRestart = new ProgressionRepository(directory);
        assertThat(afterRestart.knownPlayers()).containsExactly(player);
        assertThat(afterRestart.getOrCreate(player).getQuestState(RATS).getStatus()).isEqualTo(Status.COMPLETED);

        assertThat(edit(new Change(Kind.QUEST, RATS, ""), new Change(Kind.FACTION, GUILD, ""),
                new Change(Kind.PLACE, MILL, "")).applied()).isTrue();
        assertThat(seen()).isEqualTo(new PlayerDataRecord(Map.of(), Map.of(), Set.of(), Set.of(), 0));
    }

    @Test
    @DisplayName("One wrong change refuses all of them, and nobody hears about a standing that did not change")
    void allOrNothing() {
        var heard = new java.util.ArrayList<FactionReputationChangeEvent>();
        events.register(event -> {
            if (event instanceof FactionReputationChangeEvent standing) heard.add(standing);
        });
        var result = edit(new Change(Kind.FACTION, GUILD, "1500"), new Change(Kind.QUEST, NOWHERE, "COMPLETED"));
        assertThat(result.applied()).isFalse();
        assertThat(result.decision().message()).contains("storynpcs:nowhere");
        assertThat(seen().factions()).isEmpty();
        assertThat(heard).isEmpty();

        edit(new Change(Kind.FACTION, GUILD, "1500"));
        assertThat(heard).hasSize(1);
    }

    @Test
    @DisplayName("What no longer exists can still be taken away")
    void leftoversCanGo() throws Exception {
        var repository = new ProgressionRepository(directory);
        var stored = repository.getOrCreate(player);
        stored.getUnlockedTransportLocations().add(NOWHERE);
        repository.save(player, stored);
        start();
        assertThat(seen().places()).containsExactly(NOWHERE);
        assertThat(edit(new Change(Kind.PLACE, NOWHERE, "")).applied()).isTrue();
        assertThat(seen().places()).isEmpty();
    }

    @Test
    @DisplayName("Players cannot change their own data")
    void playersMayNot() {
        var result = service.adminEditPlayerData(request("playerdata.edit", player, 0),
                List.of(new Change(Kind.FACTION, GUILD, "2000")));
        assertThat(result.applied()).isFalse();
        assertThat(seen().factions()).isEmpty();
    }
}
