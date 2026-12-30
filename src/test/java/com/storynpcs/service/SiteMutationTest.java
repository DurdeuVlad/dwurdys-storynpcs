package com.storynpcs.service;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.site.Look;
import com.storynpcs.domain.site.Site;
import com.storynpcs.domain.title.Title;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SiteMutationTest {

    private static final NamespacedId MILL = NamespacedId.of("storynpcs:mill");
    private static final NamespacedId HERO = NamespacedId.of("storynpcs:hero");
    private static final NamespacedId KING = NamespacedId.of("storynpcs:king");

    @TempDir Path folder;

    private final DefinitionRegistry registry = new DefinitionRegistry();
    private final UUID player = UUID.randomUUID();
    private StoryNpcsApplicationService service;

    @BeforeEach
    void setUp() {
        service = new StoryNpcsApplicationService(registry, new ProgressionRepository(folder), new EventPublisher());
        registry.registerTitle(new Title(HERO, "Hero"));
        registry.registerTitle(new Title(KING, "King"));
    }

    private static Look look(String key, NamespacedId title) {
        Look look = new Look(key, "");
        if (title != null) look.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.TITLE, title.toString(), "==", "")));
        return look;
    }

    private static Site mill() {
        Site site = new Site(MILL, "Mill", NamespacedId.of("minecraft:overworld"), new RegionArea(0, 0, 0, 3, 3, 3));
        site.setLooks(List.of(look("palace", KING), look("rebuilt", HERO), look("secret", null)));
        return site;
    }

    private static MutationRequest request(String action, long revision) {
        return new MutationRequest("site." + action, "command", action.equals("delete") ? "site.delete" : "site.mutate", MILL, revision, UUID.randomUUID(), 2);
    }

    @Test
    @DisplayName("A place is saved, does not change with the object it came from, and is deleted")
    void savedAndDeleted() {
        Site mine = mill();
        var saved = service.saveSite(request("replace", 0), mine);
        assertThat(saved.newlyApplied()).as(saved.formatReport(5)).isTrue();
        mine.setName("Changed behind the back");
        assertThat(registry.getSite(MILL).orElseThrow().getName()).isEqualTo("Mill");
        long before = registry.siteChanges();
        assertThat(service.deleteSite(request("delete", service.currentRevision("site", MILL))).applied()).isTrue();
        assertThat(registry.getSite(MILL)).isEmpty();
        assertThat(registry.siteChanges()).as("who sees it has to be told").isNotEqualTo(before);
    }

    @Test
    @DisplayName("Whether there is any place at all is right after every way in which places come and go")
    void anyPlace() {
        assertThat(registry.hasSites()).isFalse();
        registry.registerSite(mill());
        assertThat(registry.hasSites()).as("after one was added").isTrue();
        DefinitionRegistry reloaded = new DefinitionRegistry();
        reloaded.copyFrom(registry);
        assertThat(reloaded.hasSites()).as("after a reload with one").isTrue();
        reloaded.copyFrom(new DefinitionRegistry());
        assertThat(reloaded.hasSites()).as("after a reload without any").isFalse();
        registry.removeSite(MILL);
        assertThat(registry.hasSites()).as("after the last one was deleted").isFalse();
        registry.registerSite(mill());
        registry.clear();
        assertThat(registry.hasSites()).as("after the world was closed").isFalse();
    }

    @Test
    @DisplayName("The first look whose conditions are met is seen; without one it is the world")
    void whoSeesWhat() {
        service.saveSite(mill());
        assertThat(service.lookOf(player, MILL)).isEqualTo(Look.WORLD);
        service.earnTitle(player, HERO);
        assertThat(service.lookOf(player, MILL)).isEqualTo("rebuilt");
        service.earnTitle(player, KING);
        assertThat(service.lookOf(player, MILL)).isEqualTo("palace");
        assertThat(service.lookOf(UUID.randomUUID(), MILL)).as("somebody else").isEqualTo(Look.WORLD);
        assertThat(service.lookOf(player, NamespacedId.of("storynpcs:nowhere"))).isEqualTo(Look.WORLD);
    }

    @Test
    @DisplayName("What a player was given wins over the conditions, also after a restart, until they decide again")
    void given() {
        service.saveSite(mill());
        service.earnTitle(player, HERO);
        assertThat(service.giveLook(player, MILL, "secret")).isTrue();
        assertThat(service.giveLook(player, MILL, "secret")).as("nothing new").isFalse();
        assertThat(service.lookOf(player, MILL)).isEqualTo("secret");
        PlayerProgression read = new ProgressionRepository(folder).getOrCreate(player);
        assertThat(read.getGivenLooks()).containsEntry(MILL, "secret");
        service.giveLook(player, MILL, Look.WORLD);
        assertThat(service.lookOf(player, MILL)).isEqualTo(Look.WORLD);
        service.giveLook(player, MILL, Look.AUTO);
        assertThat(service.lookOf(player, MILL)).isEqualTo("rebuilt");
    }

    @Test
    @DisplayName("A look that no longer exists is forgotten, and a place that is switched off is the world")
    void gone() {
        service.saveSite(mill());
        service.giveLook(player, MILL, "burning");
        assertThat(service.lookOf(player, MILL)).isEqualTo(Look.WORLD);
        service.giveLook(player, MILL, "secret");
        Site off = mill();
        off.setEnabled(false);
        service.saveSite(off);
        assertThat(service.lookOf(player, MILL)).isEqualTo(Look.WORLD);
    }

    @Test
    @DisplayName("Conditions elsewhere can ask what a player sees")
    void condition() {
        service.saveSite(mill());
        var rebuilt = new DialogueCondition(DialogueCondition.Type.SITE_LOOK, MILL.toString(), "==", "rebuilt");
        var other = new DialogueCondition(DialogueCondition.Type.SITE_LOOK, MILL.toString(), "!=", "rebuilt");
        assertThat(service.meetsConditions(player, List.of(rebuilt))).isFalse();
        assertThat(service.meetsConditions(player, List.of(other))).isTrue();
        service.earnTitle(player, HERO);
        assertThat(service.meetsConditions(player, List.of(rebuilt))).isTrue();
        assertThat(service.meetsConditions(player, List.of(other))).isFalse();
    }
}
