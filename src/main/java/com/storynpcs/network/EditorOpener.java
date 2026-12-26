package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.block.StoryBlockEntity;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.creator.recipe.CarpentryRecipe;
import com.storynpcs.domain.animation.NpcAnimation;
import com.storynpcs.domain.animation.ReadyAnimations;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueGraphSerde;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.schematic.SchematicStore;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField.Source;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Opens an editor on an operator's client, with everything they can pick from. */
public final class EditorOpener {

    /** Well inside the 1 MiB a payload may have, next to the definition itself. */
    private static final int MAX_CATALOG_CHARS = 400_000;

    private EditorOpener() {}

    /** The caller has checked that the player may edit NPCs. */
    public static void openNpc(ServerPlayer player, StoryNpcs mod, NpcDefinition npc, boolean created) {
        PacketDistributor.sendToPlayer(player, new ClientboundNpcEditorOpenPayload(
                npc.getId().toString(), NpcDefinitionSerde.toJson(npc),
                mod.getApplicationService().currentRevision("npc", npc.getId()),
                catalogJson(player, mod), created));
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

    private static String catalogJson(ServerPlayer player, StoryNpcs mod) {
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
        entries.put(Source.NPC, entries(registry.getAllNpcs(), limit, n -> n.getId(),
                n -> n.getDisplay() == null ? "" : n.getDisplay().getName()));
        entries.put(Source.QUEST, entries(registry.getAllQuests(), limit, q -> q.getId(), q -> q.getTitle()));
        entries.put(Source.TRANSPORT,
                entries(registry.getAllTransportLocations(), limit, t -> t.getId(), t -> t.getName()));
        entries.put(Source.SCRIPT, entries(registry.getAllScripts(), limit, s -> s.getId(), s -> ""));
        List<NpcAnimation> animations = new ArrayList<>(ReadyAnimations.list());
        animations.removeIf(ready -> registry.getAnimation(ready.getId()).isPresent());
        animations.addAll(registry.getAllAnimations());
        entries.put(Source.ANIMATION, entries(animations, limit, a -> a.getId(), a -> a.label()));
        entries.put(Source.SKIN, entries(mod.getSkinSync().store().ids(), limit, id -> id, id -> ""));
        entries.put(Source.SCHEMATIC, entries(SchematicStore.list(player.getServer()), limit,
                name -> NamespacedId.of(SchematicStore.NAMESPACE, name), name -> ""));
        entries.put(Source.RECIPE_GROUP, registry.getAllRecipes().stream().map(CarpentryRecipe::getGroupId)
                .filter(Objects::nonNull).distinct().map(group -> new EditorCatalog.Entry(group.toString(), ""))
                .sorted(Comparator.comparing(EditorCatalog.Entry::id)).limit(limit).toList());
        return new EditorCatalog(entries, names(player, mod));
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
        var service = mod.getNameGenerationService(player.getServer());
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
