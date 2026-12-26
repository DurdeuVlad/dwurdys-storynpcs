package com.storynpcs.service;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.trader.TraderRole;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.service.StoryNpcsApplicationService.GiftRefusal;
import com.storynpcs.yaml.CrossReferenceValidator;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopAndGiftTest {

    private static final NamespacedId GIVER = NamespacedId.of("storynpcs:giver");

    @TempDir Path folder;
    private final DefinitionRegistry registry = new DefinitionRegistry();
    private final UUID player = UUID.randomUUID();
    private StoryNpcsApplicationService service;

    @BeforeEach
    void setUp() { service = restarted(); }

    private StoryNpcsApplicationService restarted() {
        return new StoryNpcsApplicationService(registry, new ProgressionRepository(folder), new EventPublisher());
    }

    private NpcDefinition seller(String id, String sameAs) {
        var npc = new NpcDefinition(NamespacedId.of("storynpcs", id), id);
        npc.setTrader(new TraderRole());
        npc.getTrader().setSameShopAs(sameAs == null ? null : NamespacedId.of("storynpcs", sameAs));
        registry.registerNpc(npc);
        return npc;
    }

    @Test
    @DisplayName("NPCs that share a shop all lead to the one that owns it")
    void sharedShops() {
        var anna = seller("anna", null);
        assertEquals(anna.getId(), service.shopOf(seller("bert", "anna")).orElseThrow().ownerId());
        assertEquals(anna.getId(), service.shopOf(seller("carl", "bert")).orElseThrow().ownerId());
        assertTrue(service.shopOf(new NpcDefinition(GIVER, "x")).isEmpty());
    }

    @Test
    @DisplayName("A circle of shared shops, or a shop that is gone, sells nothing and is reported")
    void brokenSharing() {
        var one = seller("one", "two");
        seller("two", "one");
        assertTrue(service.shopOf(one).isEmpty());
        assertTrue(service.shopOf(seller("lost", "nobody")).isEmpty());
        assertTrue(CrossReferenceValidator.validate(registry).getDiagnostics().stream()
                .anyMatch(d -> d.code().equals("REF_NPC_SHOP_MISSING") && d.message().contains("lost")));
    }

    @Test
    @DisplayName("A gift given once stays given after a restart, until it is reset")
    void once() {
        var job = new JobConfig(JobType.ITEM_GIVER);
        job.setGiftRepeat(JobConfig.GiftRepeat.ONCE);
        assertEquals(Optional.empty(), service.giftRefusal(player, GIVER, job, 3));
        service.recordGift(player, GIVER, 3);
        service = restarted();
        assertEquals(Optional.of(GiftRefusal.ALREADY_TAKEN), service.giftRefusal(player, GIVER, job, 900));
        assertEquals(Optional.empty(), service.giftRefusal(UUID.randomUUID(), GIVER, job, 3));
        assertTrue(service.forgetGift(player, GIVER));
        assertFalse(service.forgetGift(player, GIVER));
        assertEquals(Optional.empty(), service.giftRefusal(player, GIVER, job, 900));
    }

    @Test
    @DisplayName("A daily gift comes back on the next day, also when the clock was set back")
    void daily() {
        var job = new JobConfig(JobType.ITEM_GIVER);
        job.setGiftRepeat(JobConfig.GiftRepeat.DAILY);
        service.recordGift(player, GIVER, 3);
        assertEquals(Optional.of(GiftRefusal.ALREADY_TAKEN), service.giftRefusal(player, GIVER, job, 3));
        assertEquals(Optional.empty(), service.giftRefusal(player, GIVER, job, 4));
        assertEquals(Optional.empty(), service.giftRefusal(player, GIVER, job, 0));
    }

    @Test
    @DisplayName("A gift with conditions is only for players who meet them")
    void conditions() {
        registry.registerFaction(new Faction(NamespacedId.of("storynpcs:town"), "Town", 0, -500, 500));
        var job = new JobConfig(JobType.ITEM_GIVER);
        job.setGiftConditions(List.of(
                new DialogueCondition(DialogueCondition.Type.FACTION_POINTS, "storynpcs:town", ">=", "1000000")));
        assertEquals(Optional.of(GiftRefusal.CONDITIONS), service.giftRefusal(player, GIVER, job, 0));
        job.setGiftConditions(List.of(
                new DialogueCondition(DialogueCondition.Type.FACTION_POINTS, "storynpcs:town", ">=", "-1000000")));
        assertEquals(Optional.empty(), service.giftRefusal(player, GIVER, job, 0));
    }
}
