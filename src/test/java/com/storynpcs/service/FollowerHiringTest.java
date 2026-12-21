package com.storynpcs.service;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.api.event.FollowerOwnerChangeEvent;
import com.storynpcs.api.event.StoryNpcsEvent;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.role.follower.FollowerRole;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FollowerHiringTest {

    private static final NamespacedId NPC = NamespacedId.of("storynpcs:mercenary");
    private final UUID player = UUID.randomUUID();
    private final UUID rival = UUID.randomUUID();
    private final List<StoryNpcsEvent> events = new ArrayList<>();
    private StoryNpcsApplicationService service;

    @BeforeEach
    void setUp(@TempDir Path dir) {
        var publisher = new EventPublisher();
        publisher.register(events::add);
        service = new StoryNpcsApplicationService(
                new DefinitionRegistry(), new ProgressionRepository(dir), publisher);
    }

    private FollowerStateMutationRequest hire(UUID who, UUID owner) {
        return FollowerStateMutationRequest.setOwner("player", who, who, NPC, owner, UUID.randomUUID(), 0);
    }

    @Test
    void freeFollowerIsHiredAndFollows() {
        var role = new FollowerRole();
        assertThat(service.hireFollower(hire(player, player), role, null).applied()).isTrue();
        assertThat(role.isOwnedBy(player)).isTrue();
        assertThat(role.getState()).isEqualTo(FollowerRole.State.FOLLOWING);
        assertThat(events).anySatisfy(e -> assertThat(e)
                .isEqualTo(new FollowerOwnerChangeEvent(player, NPC, null, player)));
    }

    @Test
    void someoneElsesFollowerCannotBeHired() {
        var role = new FollowerRole(rival);
        var result = service.hireFollower(hire(player, player), role, null);
        assertThat(result.applied()).isFalse();
        assertThat(result.diagnostics().getErrors())
                .anyMatch(e -> "FOLLOWER_ALREADY_HIRED".equals(e.code()));
        assertThat(service.mutateFollowerState(hire(player, player), role).applied()).isFalse();
        assertThat(role.isOwnedBy(rival)).isTrue();
    }

    @Test
    void freeFollowerCannotBeAssignedToSomeoneElse() {
        var role = new FollowerRole();
        assertThat(service.hireFollower(hire(player, rival), role, null).applied()).isFalse();
        assertThat(service.mutateFollowerState(hire(player, rival), role).applied()).isFalse();
        assertThat(role.getOwnerUuid()).isNull();
    }

    @Test
    void onlyTheOwnerCanDismiss() {
        var role = new FollowerRole(player);
        assertThat(service.mutateFollowerState(FollowerStateMutationRequest.release(
                "player", rival, rival, NPC, UUID.randomUUID()), role).applied()).isFalse();
        assertThat(role.isOwnedBy(player)).isTrue();
        assertThat(service.mutateFollowerState(FollowerStateMutationRequest.release(
                "player", player, player, NPC, UUID.randomUUID()), role).applied()).isTrue();
        assertThat(role.getOwnerUuid()).isNull();
        assertThat(role.getState()).isEqualTo(FollowerRole.State.STAYING);
    }
}
