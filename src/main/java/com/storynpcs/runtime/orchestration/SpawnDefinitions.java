package com.storynpcs.runtime.orchestration;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.service.MutationRequest;
import com.storynpcs.service.StoryNpcsApplicationService;
import com.storynpcs.yaml.DefinitionRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.UUID;

/**
 * Which NPC a spawner, a natural spawn or a scene puts into the world. A rule
 * names a template, which gives each rule its own copy, or simply an NPC,
 * which is used as it is.
 */
public final class SpawnDefinitions {

    private static final Logger LOGGER = LoggerFactory.getLogger(SpawnDefinitions.class);
    private static final String COPIES = "storynpcs";
    private static final List<String> COPY_FOLDERS = List.of("spawned/", "naturalspawn/", "scene/");

    private SpawnDefinitions() {}

    /** Whether something can be spawned from this id. */
    public static boolean isKnown(DefinitionRegistry registry, NamespacedId source) {
        return hasTemplate(registry, source) || registry.getNpc(source).isPresent();
    }

    /** Whether an NPC is the copy that belongs to one rule, and not something an author made. */
    public static boolean isCopy(NamespacedId npcId) {
        return npcId.getNamespace().equals(COPIES)
                && COPY_FOLDERS.stream().anyMatch(npcId.getPath()::startsWith);
    }

    public static NamespacedId naturalSpawnCopy(NamespacedId ruleId) {
        return NamespacedId.of(COPIES, "naturalspawn/" + ruleId.getPath().replace('/', '_'));
    }

    public static NamespacedId sceneCopy(NamespacedId sceneId, int index) {
        return NamespacedId.of(COPIES, "scene/" + sceneId.getPath().replace('/', '_') + "_" + index);
    }

    private static boolean hasTemplate(DefinitionRegistry registry, NamespacedId source) {
        return registry.getTemplate(source).filter(template -> template.getDefinition() != null).isPresent();
    }

    /**
     * The NPC to spawn, after copying the template where that is still to be done.
     *
     * @param copyId the NPC that is this rule's own copy of its template
     * @return null while neither a template nor an NPC has the id
     */
    public static NamespacedId resolve(DefinitionRegistry registry, StoryNpcsApplicationService service,
                                       NamespacedId source, NamespacedId copyId) {
        if (!hasTemplate(registry, source)) {
            return registry.getNpc(source).isPresent() ? source : null;
        }
        if (registry.getNpc(copyId).isPresent()) return copyId;
        if (service == null) return null;
        var result = service.createNpc(new MutationRequest("npc.create", "system", "npc.mutate", copyId,
                        service.currentRevision("npc", copyId), UUID.randomUUID()),
                registry.getTemplate(source).orElseThrow().instantiate(copyId));
        if (!result.applied()) {
            LOGGER.warn("{} could not be made from template {}: {}", copyId, source, result.formatReport(5));
            return null;
        }
        return copyId;
    }
}
