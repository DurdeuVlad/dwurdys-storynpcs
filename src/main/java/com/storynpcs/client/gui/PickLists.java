package com.storynpcs.client.gui;

import com.storynpcs.client.StoryNpcsClient;
import com.storynpcs.creator.scene.SceneStep;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.entity.MobBody;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.item.Payment;
import com.storynpcs.network.WorldNames;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** What a pick row can choose from: the world's own content, or a registry this client knows. */
final class PickLists {

    private static final String REGION_PREFIX = "region:";
    private static final String TEXTURES = "textures/entity";
    /** Skins that ship with the mod and have a proper name. */
    private static final List<String> SHIPPED_SKINS = List.of("default", "captain", "merchant", "mercenary", "goblin");

    /** Alive for the game, but nothing that fights or can be called. */
    private static final Set<EntityType<?>> NOT_MOBS = Set.of(EntityType.PLAYER, EntityType.ARMOR_STAND,
            EntityType.ENDER_DRAGON, StoryNpcRegistry.STORY_NPC.get());

    /** Mobs that Minecraft files under MISC, beside boats and arrows. */
    private static final List<String> VILLAGE_MOBS =
            List.of("minecraft:villager", "minecraft:iron_golem", "minecraft:snow_golem");

    private PickLists() {}

    /** Text of the NPC form as a component. */
    static Component text(FormText text) {
        if (text.key() == null) return Component.literal(text.literal());
        Object[] args = text.args().stream().map(arg -> arg instanceof FormText nested ? text(nested) : arg).toArray();
        return Component.translatableEscape(text.key(), args);
    }

    static List<EditorCatalog.Entry> entries(Source source, EditorCatalog catalog) {
        Stream<Identifier> ids = switch (source) {
            case ITEM -> BuiltInRegistries.ITEM.keySet().stream()
                    .filter(id -> !id.getPath().equals("air"));
            case BLOCK -> BuiltInRegistries.BLOCK.keySet().stream()
                    .filter(id -> BuiltInRegistries.BLOCK.getValue(id).defaultBlockState().getRenderShape() == RenderShape.MODEL);
            case DOOR -> BuiltInRegistries.BLOCK.keySet().stream()
                    .filter(id -> BuiltInRegistries.BLOCK.getValue(id) instanceof DoorBlock)
                    .filter(id -> !id.getNamespace().equals("storynpcs"));
            case ENTITY -> BuiltInRegistries.ENTITY_TYPE.entrySet().stream()
                    .filter(type -> DefaultAttributes.hasSupplier(type.getValue()) && !NOT_MOBS.contains(type.getValue()))
                    .map(type -> type.getKey().identifier());
            case EFFECT -> BuiltInRegistries.MOB_EFFECT.keySet().stream();
            case PARTICLE -> BuiltInRegistries.PARTICLE_TYPE.keySet().stream();
            case SOUND -> Minecraft.getInstance().getSoundManager().getAvailableSounds().stream();
            case TEXTURE -> Minecraft.getInstance().getResourceManager()
                    // Vanilla mob textures do not fit the player model; its player skins do.
                    .listResources(TEXTURES, id -> id.getPath().endsWith(".png")
                            && (!id.getNamespace().equals("minecraft") || id.getPath().startsWith(TEXTURES + "/player/")))
                    .keySet().stream();
            case MOB -> BuiltInRegistries.ENTITY_TYPE.stream().filter(MobBody::canBe)
                    .map(BuiltInRegistries.ENTITY_TYPE::getKey);
            // The files of every mob: which of them fits a mob is up to the author.
            case MOB_TEXTURE -> Minecraft.getInstance().getResourceManager()
                    .listResources(TEXTURES, id -> id.getPath().endsWith(".png")
                            && !id.getPath().startsWith(TEXTURES + "/player/")).keySet().stream();
            case DIMENSION -> Minecraft.getInstance().getConnection().levels().stream().map(ResourceKey::identifier);
            case BIOME -> Minecraft.getInstance().getConnection().registryAccess()
                    .lookupOrThrow(Registries.BIOME).keySet().stream();
            case ANY_BLOCK -> BuiltInRegistries.BLOCK.entrySet().stream()
                    .filter(block -> !block.getValue().defaultBlockState().isAir()
                            && !(block.getValue() instanceof LiquidBlock)).map(block -> block.getKey().identifier());
            default -> null;
        };
        if (source == Source.SOMEBODY) {
            return Stream.concat(Stream.of(SceneStep.PLAYER, SceneStep.NOTHING)
                    .map(id -> new EditorCatalog.Entry(id, label(source, id, catalog))),
                    catalog.of(Source.SPAWNABLE).stream()).toList();
        }
        if (source == Source.HELPER) return Stream.concat(catalog.of(Source.SPAWNABLE).stream(), mobs().stream()).toList();
        if (source == Source.ENEMY) {
            return Stream.of(catalog.of(Source.NPC), mobs(), catalog.of(Source.FACTION).stream()
                    .map(faction -> new EditorCatalog.Entry(QuestTargets.FACTION_PREFIX + faction.id(),
                            label(source, QuestTargets.FACTION_PREFIX + faction.id(), catalog))).toList())
                    .flatMap(List::stream).toList();
        }
        if (source == Source.PLACE) {
            return Stream.concat(catalog.of(Source.TRANSPORT).stream(), catalog.of(Source.REGION).stream()
                    .map(region -> new EditorCatalog.Entry(REGION_PREFIX + region.id(),
                            label(source, REGION_PREFIX + region.id(), catalog)))).toList();
        }
        if (ids == null) return catalog.of(source);
        return ids.map(Identifier::toString)
                .map(id -> new EditorCatalog.Entry(id, label(source, id, catalog)))
                .sorted(Comparator.comparing((EditorCatalog.Entry entry) -> !ItemKind.isCoins(entry.id()))
                        .thenComparing(entry -> !entry.id().startsWith("storynpcs:"))
                        .thenComparing(EditorCatalog.Entry::label, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Items, and below each its versions with data that the creative inventory has: scrolls, potions, enchanted books. */
    static List<EditorCatalog.Entry> itemsWithData(EditorCatalog catalog) {
        Minecraft game = Minecraft.getInstance();
        CreativeModeTabs.tryRebuildTabContents(game.player.connection.enabledFeatures(),
                game.options.operatorItemsTab().get(), game.level.registryAccess());
        Map<String, List<EditorCatalog.Entry>> versions = new HashMap<>();
        for (ItemStack stack : CreativeModeTabs.searchTab().getDisplayItems()) {
            if (stack.getComponentsPatch().isEmpty()) continue;
            String item = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            HeldItem.data(stack).ifPresent(data ->
                    versions.computeIfAbsent(item, any -> new ArrayList<>())
                            .add(new EditorCatalog.Entry(item + data, nameWithData(stack))));
        }
        List<EditorCatalog.Entry> all = new ArrayList<>();
        for (EditorCatalog.Entry plain : entries(Source.ITEM, catalog)) {
            all.add(plain);
            all.addAll(versions.getOrDefault(plain.id(), List.of()));
        }
        return all;
    }

    /** "Potion of Swiftness, Speed (3:00)": what tells the versions of one item apart is in the first line below its name. */
    private static String nameWithData(ItemStack stack) {
        Minecraft game = Minecraft.getInstance();
        String name = stack.getHoverName().getString();
        if (stack.has(DataComponents.CUSTOM_NAME)) return name;
        return stack.getTooltipLines(Item.TooltipContext.of(game.level), game.player, TooltipFlag.NORMAL).stream().skip(1)
                .map(line -> line.getString().trim()).filter(line -> !line.isEmpty()).findFirst()
                .map(line -> name + ", " + line).orElse(name + " *");
    }

    /** Everything that can be fought, by name. */
    static List<EditorCatalog.Entry> mobs() {
        return BuiltInRegistries.ENTITY_TYPE.stream()
                .filter(type -> type.getCategory() != net.minecraft.world.entity.MobCategory.MISC
                        || VILLAGE_MOBS.contains(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString()))
                .map(type -> new EditorCatalog.Entry(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(),
                        type.getDescription().getString()))
                .sorted(Comparator.comparing(EditorCatalog.Entry::label, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** A readable name for a chosen id; the id itself when it has none. */
    static String label(Source source, String id, EditorCatalog catalog) {
        if (source == Source.ENEMY && id.startsWith(QuestTargets.FACTION_PREFIX)) {
            return Component.translatable("gui.storynpcs.npc_form.picker.faction", label(Source.FACTION,
                    id.substring(QuestTargets.FACTION_PREFIX.length()), catalog)).getString();
        }
        if (source == Source.PLACE && id.startsWith(REGION_PREFIX)) {
            return Component.translatable("gui.storynpcs.npc_form.picker.region", label(Source.REGION,
                    id.substring(REGION_PREFIX.length()), catalog)).getString();
        }
        if (source == Source.SOMEBODY && (id.equals(SceneStep.PLAYER) || id.equals(SceneStep.NOTHING))) {
            return Component.translatable("gui.storynpcs.npc_form.world.scene."
                    + (id.equals(SceneStep.PLAYER) ? "player" : "nobody")).getString();
        }
        if (source == Source.ITEM && id.indexOf('{') > 0) return itemWithData(id);
        Identifier key = Identifier.tryParse(id);
        if (key == null) return id;
        return switch (source) {
            case ITEM -> SavedItemData.item(key).map(i -> Component.translatable(i.getDescriptionId()).getString()).orElse(id);
            case ENEMY -> catalog.labelOf(Source.NPC, id).orElseGet(() -> label(Source.ENTITY, id, catalog));
            case PLACE -> catalog.labelOf(Source.TRANSPORT, id).orElse(id);
            case BLOCK, DOOR, ANY_BLOCK -> BuiltInRegistries.BLOCK.getOptional(key).map(b -> b.getName().getString()).orElse(id);
            case ENTITY -> BuiltInRegistries.ENTITY_TYPE.getOptional(key)
                    .map(type -> type.getDescription().getString()).orElse(id);
            case EFFECT -> BuiltInRegistries.MOB_EFFECT.getOptional(key)
                    .map(e -> e.getDisplayName().getString()).orElse(id);
            case SOUND, PARTICLE -> key.getNamespace().equals("minecraft") ? key.getPath() : id;
            case TEXTURE -> skin(key);
            case MOB -> BuiltInRegistries.ENTITY_TYPE.getOptional(key).map(e -> e.getDescription().getString()).orElse(id);
            case MOB_TEXTURE -> key.getPath().replace(TEXTURES + "/", "").replace(".png", "");
            case DIMENSION -> WorldNames.dimension(id).getString();
            case BIOME -> WorldNames.biome(id).getString();
            case SOMEBODY -> id.contains(":") ? label(Source.SPAWNABLE, id, catalog) : id;
            case HELPER -> catalog.labelOf(Source.SPAWNABLE, id).orElseGet(() -> label(Source.ENTITY, id, catalog));
            case ANIMATION -> animation(key, id, catalog);
            default -> catalog.labelOf(source, id).orElse(key.getPath());
        };
    }

    /** An item with its own name goes by that; any other shows what is special about it. */
    private static String itemWithData(String text) {
        try {
            ItemKind kind = ItemKind.of(text);
            var stack = Payment.stack(Minecraft.getInstance().level.registryAccess(), kind, 1).orElseThrow();
            return nameWithData(stack);
        } catch (RuntimeException unreadable) {
            return text;
        }
    }

    /** One made just now is not in the catalog that came with the editor. */
    private static String animation(Identifier key, String id, EditorCatalog catalog) {
        var library = StoryNpcsClient.animations();
        var animation = library == null ? null : library.get(NamespacedId.of(id));
        return animation != null ? animation.label()
                : catalog.labelOf(Source.ANIMATION, id).orElse(key.getPath());
    }

    private static String skin(Identifier key) {
        String file = key.getPath().substring(key.getPath().lastIndexOf('/') + 1).replace(".png", "");
        if (key.getNamespace().equals("storynpcs") && SHIPPED_SKINS.contains(file)) {
            return Component.translatable("gui.storynpcs.npc_form.skin." + file).getString();
        }
        boolean slim = key.getPath().contains("/player/slim/");
        String name = file.isEmpty() ? key.toString() : Character.toUpperCase(file.charAt(0)) + file.substring(1);
        return slim ? Component.translatable("gui.storynpcs.npc_form.skin.slim", name).getString() : name;
    }
}
