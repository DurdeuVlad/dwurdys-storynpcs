package com.storynpcs.lite.editor;

import com.mojang.serialization.JsonOps;
import com.storynpcs.creator.scene.SceneStep;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.entity.MobBody;
import com.storynpcs.item.Payment;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.lite.Money;
import com.storynpcs.lite.Tool;
import com.storynpcs.network.WorldNames;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.RenderShape;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * What a row can be picked from, with readable names. The mod asks the client for most of these;
 * here the server knows them. It cannot know which pictures a client has, except those of the mod.
 */
final class Lists {
    private static final String TEXTURES = "textures/entity";
    private static final List<String> SHIPPED_SKINS = List.of("default", "captain", "merchant", "mercenary", "goblin");
    /** The skins that every client has for players without one. */
    private static final List<String> PLAYER_SKINS =
            List.of("alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri");
    private static final Set<EntityType<?>> NOT_MOBS =
            Set.of(EntityType.PLAYER, EntityType.ARMOR_STAND, EntityType.MANNEQUIN, EntityType.ENDER_DRAGON);
    /** Mobs that Minecraft files under MISC, beside boats and arrows. */
    private static final Set<EntityType<?>> VILLAGE_MOBS =
            Set.of(EntityType.VILLAGER, EntityType.IRON_GOLEM, EntityType.SNOW_GOLEM);

    private Lists() {}

    static Component text(FormText text) {
        if (text.key() == null) return Component.literal(text.literal());
        Object[] args = text.args().stream().map(arg -> arg instanceof FormText nested ? text(nested) : arg).toArray();
        return Component.translatableEscape(text.key(), args);
    }

    static List<EditorCatalog.Entry> entries(ServerPlayer player, Source source, EditorCatalog catalog) {
        if (source == Source.SOMEBODY) {
            return Stream.concat(Stream.of(SceneStep.PLAYER, SceneStep.NOTHING)
                            .map(id -> new EditorCatalog.Entry(id, label(player, source, id, catalog))),
                    catalog.of(Source.SPAWNABLE).stream()).toList();
        }
        Stream<Identifier> ids = switch (source) {
            case ITEM -> Stream.concat(Stream.of(Identifier.parse(ItemKind.COIN.itemId().toString())),
                    BuiltInRegistries.ITEM.keySet().stream().filter(id -> !id.getPath().equals("air")));
            case BLOCK -> BuiltInRegistries.BLOCK.keySet().stream().filter(id ->
                    BuiltInRegistries.BLOCK.getValue(id).defaultBlockState().getRenderShape() == RenderShape.MODEL);
            case DOOR -> BuiltInRegistries.BLOCK.keySet().stream()
                    .filter(id -> BuiltInRegistries.BLOCK.getValue(id) instanceof DoorBlock);
            case ENTITY -> BuiltInRegistries.ENTITY_TYPE.stream()
                    .filter(type -> DefaultAttributes.hasSupplier(type) && !NOT_MOBS.contains(type))
                    .map(BuiltInRegistries.ENTITY_TYPE::getKey);
            case EFFECT -> BuiltInRegistries.MOB_EFFECT.keySet().stream();
            case PARTICLE -> BuiltInRegistries.PARTICLE_TYPE.keySet().stream();
            case SOUND -> BuiltInRegistries.SOUND_EVENT.keySet().stream();
            case TEXTURE -> skins();
            case MOB -> BuiltInRegistries.ENTITY_TYPE.stream().filter(MobBody::canBe)
                    .map(BuiltInRegistries.ENTITY_TYPE::getKey);
            case DIMENSION -> player.level().getServer().levelKeys().stream().map(ResourceKey::identifier);
            case BIOME -> player.registryAccess().lookupOrThrow(Registries.BIOME).keySet().stream();
            default -> null;
        };
        if (ids == null) return catalog.of(source);
        return ids.map(Identifier::toString)
                .map(id -> new EditorCatalog.Entry(id, label(player, source, id, catalog)))
                .sorted(Comparator.comparing((EditorCatalog.Entry entry) -> !entry.id().startsWith("storynpcs:"))
                        .thenComparing(EditorCatalog.Entry::label, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private static Stream<Identifier> skins() {
        Stream<Identifier> shipped = SHIPPED_SKINS.stream()
                .map(name -> Identifier.fromNamespaceAndPath("storynpcs", TEXTURES + "/" + name + ".png"));
        Stream<Identifier> players = Stream.of("wide", "slim").flatMap(build -> PLAYER_SKINS.stream()
                .map(name -> Identifier.withDefaultNamespace(TEXTURES + "/player/" + build + "/" + name + ".png")));
        return Stream.concat(shipped, players);
    }

    /** Everything that can be fought, by name. */
    static List<EditorCatalog.Entry> mobs() {
        return BuiltInRegistries.ENTITY_TYPE.stream()
                .filter(type -> type.getCategory() != MobCategory.MISC || VILLAGE_MOBS.contains(type))
                .map(type -> new EditorCatalog.Entry(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(),
                        type.getDescription().getString()))
                .sorted(Comparator.comparing(EditorCatalog.Entry::label, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** A readable name for a chosen id; the id itself when it has none. */
    static String label(ServerPlayer player, Source source, String id, EditorCatalog catalog) {
        if (source == Source.SOMEBODY && (id.equals(SceneStep.PLAYER) || id.equals(SceneStep.NOTHING))) {
            return Component.translatable("gui.storynpcs.npc_form.world.scene."
                    + (id.equals(SceneStep.PLAYER) ? "player" : "nobody")).getString();
        }
        if (source == Source.ITEM && id.indexOf('{') > 0) return itemWithData(player, id);
        Identifier key = Identifier.tryParse(id);
        if (key == null) return id;
        return switch (source) {
            case ITEM -> SavedItemData.item(key)
                    .map(i -> Money.orCoins(id, new ItemStack(i)).getItemName().getString()).orElse(id);
            case BLOCK, DOOR -> BuiltInRegistries.BLOCK.getOptional(key).map(b -> b.getName().getString()).orElse(id);
            case ENTITY, MOB -> BuiltInRegistries.ENTITY_TYPE.getOptional(key)
                    .map(type -> type.getDescription().getString()).orElse(id);
            case EFFECT -> BuiltInRegistries.MOB_EFFECT.getOptional(key)
                    .map(effect -> effect.getDisplayName().getString()).orElse(id);
            case SOUND, PARTICLE -> key.getNamespace().equals("minecraft") ? key.getPath() : id;
            case TEXTURE -> skin(key);
            case MOB_TEXTURE -> key.getPath().replace(TEXTURES + "/", "").replace(".png", "");
            case DIMENSION -> WorldNames.dimension(id).getString();
            case BIOME -> WorldNames.biome(id).getString();
            case SOMEBODY -> id.contains(":") ? label(player, Source.SPAWNABLE, id, catalog) : id;
            default -> catalog.labelOf(source, id).orElse(key.getPath());
        };
    }

    /** An item with its own name goes by that; any other shows that it is no plain one. */
    private static String itemWithData(ServerPlayer player, String text) {
        try {
            ItemStack stack = Payment.stack(player.registryAccess(), ItemKind.of(text), 1).orElseThrow();
            return stack.getHoverName().getString() + (stack.has(DataComponents.CUSTOM_NAME) ? "" : " *");
        } catch (RuntimeException unreadable) {
            return text;
        }
    }

    private static String skin(Identifier key) {
        String file = key.getPath().substring(key.getPath().lastIndexOf('/') + 1).replace(".png", "");
        if (key.getNamespace().equals("storynpcs") && SHIPPED_SKINS.contains(file)) {
            return Component.translatable("gui.storynpcs.npc_form.skin." + file).getString();
        }
        String name = file.isEmpty() ? key.toString() : Character.toUpperCase(file.charAt(0)) + file.substring(1);
        return key.getPath().contains("/player/slim/")
                ? Component.translatable("gui.storynpcs.npc_form.skin.slim", name).getString() : name;
    }

    /** What the player holds, with its data; the other hand when this one has the tool that opened the editor. */
    static Optional<ItemKind> held(ServerPlayer player) {
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || Tool.isTool(held)) held = player.getOffhandItem();
        if (held.isEmpty()) return Optional.empty();
        return Optional.of(new ItemKind(idOf(held), data(player, held).orElse("")));
    }

    static NamespacedId idOf(ItemStack stack) {
        return NamespacedId.of(Money.idOf(stack).orElseGet(() -> BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
    }

    /** Name, enchantments and so on as text; blank for a plain item, empty when it cannot be written down. */
    static Optional<String> data(ServerPlayer player, ItemStack stack) {
        if (stack.getComponentsPatch().isEmpty() || Money.isMoney(stack)) return Optional.of("");
        return DataComponentPatch.CODEC.encodeStart(player.registryAccess().createSerializationContext(JsonOps.INSTANCE),
                        stack.getComponentsPatch()).result().map(Object::toString)
                .filter(data -> data.length() <= NpcItemStack.MAX_COMPONENTS_LENGTH);
    }
}
