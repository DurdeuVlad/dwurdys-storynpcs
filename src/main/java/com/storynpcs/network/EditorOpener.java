package com.storynpcs.network;

import net.minecraft.world.entity.EntitySpawnReason;
import com.storynpcs.StoryNpcs;
import com.storynpcs.block.StoryBlockEntity;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.creator.recipe.CarpentryRecipe;
import com.storynpcs.domain.animation.NpcAnimation;
import com.storynpcs.domain.animation.ReadyAnimations;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueGraphSerde;
import com.storynpcs.domain.faction.FactionSerde;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.quest.QuestSerde;
import com.storynpcs.domain.schematic.SchematicStore;
import com.storynpcs.editor.EditorRevisions;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.runtime.orchestration.SpawnDefinitions;
import com.storynpcs.service.MutationRequest;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/** Opens an editor on an operator's client, with everything they can pick from. */
public final class EditorOpener {

    /** Well inside the 1 MiB a payload may have, next to the definition itself. */
    private static final int MAX_CATALOG_CHARS = 400_000;

    private EditorOpener() {}

    /**
     * Always opens what is in the file: an NPC in the world may be sitting in the tavern, act in a scene or be in
     * a phase of a fight, and saving that would make it stay so for good. The caller has checked that the player
     * may edit NPCs.
     */
    public static void openNpc(ServerPlayer player, StoryNpcs mod, NpcDefinition any, boolean created) {
        NpcDefinition npc = mod.getRegistry().getNpc(any.getId()).orElse(any);
        PacketDistributor.sendToPlayer(player, new ClientboundNpcEditorOpenPayload(
                npc.getId().toString(), NpcDefinitionSerde.toJson(npc),
                mod.getApplicationService().currentRevision("npc", npc.getId()),
                catalogJson(player, mod), created));
    }

    /**
     * Puts a new NPC into the world and opens its editor. The caller has checked
     * that the player may do so; the player is told when it does not work.
     */
    public static boolean createNpc(ServerPlayer player, StoryNpcs mod, Vec3 place) {
        String number = String.valueOf(System.currentTimeMillis() % 100000);
        NamespacedId id = NamespacedId.of("storynpcs", "npc_" + number);
        String name = "StoryNPC " + number;
        NpcDefinition npc = new NpcDefinition(id, name);
        var service = mod.getApplicationService();
        var result = service.createNpc(new MutationRequest("npc.create", "player:" + player.getUUID(), "npc.mutate",
                id, service.currentRevision("npc", id), UUID.randomUUID(), 2), npc);
        if (!result.applied()) {
            player.sendSystemMessage(Component.translatableEscape(
                    "message.storynpcs.failed_to_scaffold_npc", result.formatReport(3)));
            return false;
        }
        StoryNpcEntity entity = StoryNpcRegistry.STORY_NPC.get().create(player.level(), EntitySpawnReason.LOAD);
        if (entity == null) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.failed_to_instantiate_npc_entity"));
            return false;
        }
        entity.setPos(place);
        entity.setDefinitionId(id.toString());
        entity.setStartPosition(entity.blockPosition());
        player.level().addFreshEntity(entity);
        openNpc(player, mod, npc, true);
        player.sendSystemMessage(Component.translatableEscape(
                "message.storynpcs.created_and_spawned_opened_editor", name, id));
        return true;
    }

    /** The caller has checked that the player may edit conversations. */
    public static void openDialogue(ServerPlayer player, StoryNpcs mod, DialogueGraph dialogue) {
        PacketDistributor.sendToPlayer(player, new ClientboundDialogueEditorOpenPayload(
                dialogue.getId().toString(), DialogueGraphSerde.toJson(dialogue),
                mod.getApplicationService().currentRevision("dialogue", dialogue.getId()),
                catalogJson(player, mod)));
    }

    /** The caller has checked that the player may edit blocks. */
    public static void openBlock(ServerPlayer player, StoryNpcs mod, StoryBlockEntity<?> block) {
        PacketDistributor.sendToPlayer(player, new ClientboundBlockEditorOpenPayload(block.getBlockPos(), block.kind(),
                BlockKind.write(block.settings()), catalogJson(player, mod), block.status()));
    }

    /** Opens the quest editor on one quest, or on the list when there is no id. */
    public static void openQuests(ServerPlayer player, StoryNpcs mod, NamespacedId questId) {
        var service = mod.getApplicationService();
        PacketDistributor.sendToPlayer(player, new ClientboundQuestEditorOpenPayload(
                questId != null ? questId.toString() : "",
                QuestSerde.toJsonList(List.copyOf(mod.getRegistry().getAllQuests())),
                questId != null ? service.currentRevision("quest", questId) : 0L,
                EditorRevisions.toJson(service.currentRevisions("quest")), catalogJson(player, mod)));
    }

    /** Opens the faction editor on one faction, or on the list when there is no id. */
    public static void openFactions(ServerPlayer player, StoryNpcs mod, NamespacedId factionId) {
        var service = mod.getApplicationService();
        PacketDistributor.sendToPlayer(player, new ClientboundFactionEditorOpenPayload(
                factionId != null ? factionId.toString() : "",
                FactionSerde.toJsonList(List.copyOf(mod.getRegistry().getAllFactions())),
                factionId != null ? service.currentRevision("faction", factionId) : 0L,
                EditorRevisions.toJson(service.currentRevisions("faction"))));
    }

    static String catalogJson(ServerPlayer player, StoryNpcs mod) {
        for (int limit = EditorCatalog.MAX_ENTRIES; limit > 0; limit /= 2) {
            String json = catalog(player, mod, limit).toJson();
            if (json.length() <= MAX_CATALOG_CHARS) return json;
        }
        return "";
    }

    private static EditorCatalog catalog(ServerPlayer player, StoryNpcs mod, int limit) {
        var registry = mod.getRegistry();
        Map<Source, List<EditorCatalog.Entry>> entries = new EnumMap<>(Source.class);
        entries.put(Source.DIALOGUE, entries(registry.getAllDialogues(), limit, d -> d.getId(), d -> d.getTitle()));
        entries.put(Source.FACTION, entries(registry.getAllFactions(), limit, f -> f.getId(), f -> f.getName()));
        entries.put(Source.NPC, entries(authored(registry), limit, n -> n.getId(),
                n -> n.getDisplay() == null ? "" : n.getDisplay().getName()));
        entries.put(Source.SPAWNABLE, spawnable(registry, limit));
        entries.put(Source.QUEST, entries(registry.getAllQuests(), limit, q -> q.getId(), q -> q.getTitle()));
        entries.put(Source.TRANSPORT,
                entries(registry.getAllTransportLocations(), limit, t -> t.getId(), t -> t.getName()));
        entries.put(Source.SCRIPT, entries(registry.getAllScripts(), limit, s -> s.getId(), s -> ""));
        entries.put(Source.SCENE, entries(registry.getAllScenes(), limit, s -> s.getId(), s -> s.getName()));
        entries.put(Source.EVENT, entries(registry.getAllEvents(), limit, e -> e.getId(), e -> e.getName()));
        entries.put(Source.REGION, entries(registry.getAllRegions(), limit, r -> r.getId(), r -> r.getName()));
        entries.put(Source.BOARD, entries(registry.getAllBoards(), limit, b -> b.getId(), b -> b.getName()));
        entries.put(Source.SITE, entries(registry.getAllSites(), limit, s -> s.getId(), s -> s.getName()));
        entries.put(Source.DUNGEON, entries(registry.getAllDungeons(), limit, d -> d.getId(), d -> d.getName()));
        entries.put(Source.TITLE, entries(registry.getAllTitles(), limit, t -> t.getId(), t -> t.getName()));
        entries.put(Source.CHECK, entries(registry.getAllChecks(), limit, t -> t.getId(), t -> t.label()));
        List<NpcAnimation> animations = new ArrayList<>(ReadyAnimations.list());
        animations.removeIf(ready -> registry.getAnimation(ready.getId()).isPresent());
        animations.addAll(registry.getAllAnimations());
        entries.put(Source.ANIMATION, entries(animations, limit, a -> a.getId(), a -> a.label()));
        entries.put(Source.SKIN, entries(mod.getSkinSync().store().ids(), limit, id -> id, id -> ""));
        entries.put(Source.SCHEMATIC, entries(SchematicStore.list(player.level().getServer()), limit,
                name -> NamespacedId.of(SchematicStore.NAMESPACE, name), name -> ""));
        entries.put(Source.RECIPE_GROUP, registry.getAllRecipes().stream().map(CarpentryRecipe::getGroupId)
                .filter(Objects::nonNull).distinct().map(group -> new EditorCatalog.Entry(group.toString(), ""))
                .sorted(Comparator.comparing(EditorCatalog.Entry::id)).limit(limit).toList());
        return new EditorCatalog(entries, names(player, mod), mod.getIntegrations().catalog(limit));
    }

    /** NPCs that somebody made, without the copies that spawners and scenes keep for themselves. */
    static List<NpcDefinition> authored(DefinitionRegistry registry) {
        return registry.getAllNpcs().stream().filter(npc -> !SpawnDefinitions.isCopy(npc.getId())).toList();
    }

    /** What a spawner can bring into the world: NPCs, and templates where both have the same id. */
    private static List<EditorCatalog.Entry> spawnable(DefinitionRegistry registry, int limit) {
        Map<NamespacedId, NpcDefinition> all = new LinkedHashMap<>();
        for (NpcDefinition npc : authored(registry)) all.put(npc.getId(), npc);
        for (var template : registry.getAllTemplates()) {
            if (template.getDefinition() != null) all.put(template.getId(), template.getDefinition());
        }
        return entries(all.entrySet(), limit, Map.Entry::getKey, entry -> entry.getValue().getDisplay() == null
                ? "" : entry.getValue().getDisplay().getName());
    }

    private static <T> List<EditorCatalog.Entry> entries(Collection<T> all, int limit,
                                                         Function<T, NamespacedId> id, Function<T, String> label) {
        return all.stream().filter(one -> id.apply(one) != null)
                .map(one -> new EditorCatalog.Entry(id.apply(one).toString(),
                        label.apply(one) == null ? "" : label.apply(one)))
                .sorted(Comparator.comparing(EditorCatalog.Entry::id)).limit(limit).toList();
    }

    /** A handful of names from every name list of this server, in random order. */
    private static List<String> names(ServerPlayer player, StoryNpcs mod) {
        var service = mod.getNameGenerationService(player.level().getServer());
        List<NamespacedId> cultures = service == null ? List.of() : new ArrayList<>(service.cultures());
        List<String> names = new ArrayList<>();
        if (cultures.isEmpty()) return names;
        for (int i = 0; i < EditorCatalog.MAX_NAMES; i++) {
            service.suggest(cultures.get(player.getRandom().nextInt(cultures.size())), player.getRandom().nextLong())
                    .filter(name -> !names.contains(name)).ifPresent(names::add);
        }
        return names;
    }
}
