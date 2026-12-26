package com.storynpcs.service;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.domain.animation.AnimatedPart;
import com.storynpcs.domain.animation.AnimationMoment;
import com.storynpcs.domain.animation.AnimationPose;
import com.storynpcs.domain.animation.NpcAnimation;
import com.storynpcs.domain.animation.Playback;
import com.storynpcs.domain.animation.Turn;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Animations are saved and deleted like every other definition: checked, on disk first, never over newer work. */
class AnimationMutationTest {

    private static final NamespacedId ID = NamespacedId.of("storynpcs:hail");

    @TempDir
    Path tempDir;

    private DefinitionRegistry registry;
    private StoryNpcsApplicationService service;

    @BeforeEach
    void setUp() throws Exception {
        registry = new DefinitionRegistry();
        service = new StoryNpcsApplicationService(registry, new ProgressionRepository(tempDir.resolve("progress")),
                new EventPublisher());
        Files.createDirectories(tempDir.resolve("definitions"));
        YamlDefinitionLoader loader = new YamlDefinitionLoader(registry);
        loader.loadDirectory(tempDir.resolve("definitions"));
        service.setLoader(loader);
    }

    private static NpcAnimation hail() {
        NpcAnimation animation = new NpcAnimation(ID, "Hail a cart", Playback.ONCE);
        animation.add(new AnimationPose(10).turn(AnimatedPart.RIGHT_ARM, new Turn(-170, 0, 12.5f)));
        return animation;
    }

    private static MutationRequest request(String operation, long revision) {
        return new MutationRequest("animation." + operation, "command",
                operation.equals("delete") ? "animation.delete" : "animation.edit", ID, revision, UUID.randomUUID(), 2);
    }

    @Test
    void whatIsSavedIsPlayedAndReadBackFromDisk() throws Exception {
        long before = registry.getAnimationChanges();
        assertThat(service.saveAnimation(request("replace", 0), hail()).newlyApplied()).isTrue();

        assertThat(registry.findAnimation(ID)).isNotNull();
        assertThat(registry.getAnimationChanges()).as("players are told").isGreaterThan(before);
        Path file;
        try (var files = Files.walk(tempDir.resolve("definitions"))) {
            file = files.filter(Files::isRegularFile).filter(one -> one.toString().endsWith(".yaml"))
                    .findFirst().orElseThrow();
        }
        assertThat(file.getParent().getFileName()).hasToString("animations");
        DefinitionRegistry reread = new DefinitionRegistry();
        var loaded = new YamlDefinitionLoader(reread).loadDirectory(tempDir.resolve("definitions"));
        assertThat(loaded.getDiagnostics()).isEmpty();
        assertThat(reread.getAnimation(ID).orElseThrow().getPoses().get(0).turnOf(AnimatedPart.RIGHT_ARM))
                .isEqualTo(new Turn(-170, 0, 12.5f));
    }

    @Test
    void nobodyOverwritesNewerWork() {
        service.saveAnimation(request("replace", 0), hail());
        NpcAnimation late = hail();
        late.setName("Late");
        var result = service.saveAnimation(request("replace", 0), late);
        assertThat(result.newlyApplied()).isFalse();
        assertThat(result.diagnostics().getErrors()).anyMatch(error -> error.code().equals("STALE_REVISION"));
        assertThat(registry.findAnimation(ID).getName()).isEqualTo("Hail a cart");
    }

    @Test
    void anEmptyAnimationIsNotSaved() {
        var result = service.saveAnimation(request("replace", 0), new NpcAnimation(ID, "Nothing", Playback.ONCE));
        assertThat(result.newlyApplied()).isFalse();
        assertThat(result.diagnostics().getErrors()).isNotEmpty();
        assertThat(registry.findAnimation(ID)).isNull();
    }

    @Test
    void aDeletedAnimationLeavesItsNpcsMovingAsUsual() {
        service.saveAnimation(request("replace", 0), hail());
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs:driver"), "Driver");
        npc.getDisplay().setAnimation(AnimationMoment.STANDING, ID);
        registry.registerNpc(npc);

        assertThat(service.deleteAnimation(request("delete", 1)).newlyApplied()).isTrue();
        assertThat(registry.findAnimation(ID)).isNull();
        assertThat(registry.getNpc(npc.getId())).as("the NPC stays").isPresent();
        assertThat(tempDir.resolve("definitions/animations/hail.yaml")).doesNotExist();
    }
}
