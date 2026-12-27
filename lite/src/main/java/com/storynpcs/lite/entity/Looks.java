package com.storynpcs.lite.entity;

import com.mojang.datafixers.util.Either;
import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.domain.npc.DisplayProjectionResolver;
import com.storynpcs.domain.npc.NpcVariant;
import com.storynpcs.entity.LevelText;
import com.storynpcs.entity.MobBody;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.lite.Texts;
import com.storynpcs.lite.skin.SkinPack;
import com.storynpcs.lite.skin.Skins;
import net.minecraft.ChatFormatting;
import net.minecraft.core.ClientAsset.ResourceTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Turns the look an author gave an NPC into what Minecraft itself can draw. */
final class Looks {
    // Numbers of the data of a mannequin and of every entity, as Minecraft 1.21.11 counts them.
    private static final int CUSTOM_NAME = 2, NAME_VISIBLE = 3, SKIN_LAYERS = 16, PROFILE = 17, DESCRIPTION = 19;
    private static final int THROWN_ITEM = 8;
    private static final byte ALL_LAYERS = 0x7F;
    private static final float NORMAL_SIZE = 5;

    static final Disguise PLAIN = mannequin(ResolvableProfile.Static.EMPTY, true, "", List.of(), 1);
    static final Disguise ARROW = new Disguise(EntityType.ARROW, 11, List.of(), 0);
    static final Disguise SEAT = new Disguise(EntityType.ITEM_DISPLAY, 8, List.of(), 0);

    private Looks() {}

    static Disguise of(NpcBody npc, DisplayProjection look) {
        double scale = Math.clamp(look.scaleY() * look.modelSize() / NORMAL_SIZE, 0.0625, 16);
        List<DataValue<?>> plate = new ArrayList<>();
        if (!look.nameVisible(npc.isAggressive())) {
            plate.add(value(CUSTOM_NAME, EntityDataSerializers.OPTIONAL_COMPONENT, Optional.<Component>empty()));
            plate.add(value(NAME_VISIBLE, EntityDataSerializers.BOOLEAN, false));
        } else if (((StoryNpcEntity) npc).getNpcLevel() > 0) {
            var levelled = (StoryNpcEntity) npc;
            plate.add(value(CUSTOM_NAME, EntityDataSerializers.OPTIONAL_COMPONENT, Optional.of(Component.empty()
                    .append(Texts.written(LevelText.of(levelled.getNpcLevel(), levelled.getNpcRank())
                            .withStyle(ChatFormatting.AQUA))).append(" ").append(npc.getName()))));
        }
        Disguise mob = look.isMob() ? mob(npc, look, plate, scale) : null;
        return mob != null ? mob : mannequin(profile(look), look.showLayers(), look.title(), plate, scale);
    }

    /** The lines of the name plate that clients draw above it by themselves. */
    static List<Component> plate(StoryNpcEntity npc) {
        Component name = npc.getCustomName();
        boolean isShown = npc.isCustomNameVisible();
        Optional<Component> title = Optional.empty();
        for (DataValue<?> value : npc.disguise().data()) {
            switch (value.id()) {
                case CUSTOM_NAME -> name = text(value).orElse(null);
                case NAME_VISIBLE -> isShown = (Boolean) value.value();
                case DESCRIPTION -> {
                    if (npc.disguise().type() == EntityType.MANNEQUIN) title = text(value);
                }
                default -> {}
            }
        }
        if (name == null || !isShown) return List.of();
        return title.isPresent() ? List.of(name, title.get()) : List.of(name);
    }

    @SuppressWarnings("unchecked")
    private static Optional<Component> text(DataValue<?> value) { return (Optional<Component>) value.value(); }

    private static Disguise mob(NpcBody npc, DisplayProjection look, List<DataValue<?>> plate, double scale) {
        var figure = MobBody.create(look, npc.level()).map(MobBody::figure).orElse(null);
        if (figure == null) return null;
        int own = figure instanceof LivingEntity ? Disguise.ALIVE : 8;
        List<DataValue<?>> data = new ArrayList<>(plate);
        var set = figure.getEntityData().getNonDefaultValues();
        if (set != null) set.stream().filter(value -> value.id() >= own).forEach(data::add);
        return new Disguise(figure.getType(), own, List.copyOf(data), own == Disguise.ALIVE ? scale : 0);
    }

    private static Disguise mannequin(ResolvableProfile profile, boolean layers, String title,
                                      List<DataValue<?>> plate, double scale) {
        List<DataValue<?>> data = new ArrayList<>(plate);
        data.add(value(SKIN_LAYERS, EntityDataSerializers.BYTE, layers ? ALL_LAYERS : (byte) 0));
        data.add(value(PROFILE, EntityDataSerializers.RESOLVABLE_PROFILE, profile));
        // A mannequin that says nothing about itself is labelled "NPC".
        data.add(value(DESCRIPTION, EntityDataSerializers.OPTIONAL_COMPONENT, title == null || title.isBlank()
                ? Optional.<Component>empty() : Optional.of(Component.literal(title))));
        return new Disguise(EntityType.MANNEQUIN, Disguise.ALIVE, List.copyOf(data), scale);
    }

    private static ResolvableProfile profile(DisplayProjection look) {
        Optional<ResourceTexture> cape = texture(look.cloakTexture());
        var slim = look.variant().modelFamily() == NpcVariant.ModelFamily.HUMANOID_SLIM;
        var model = Optional.of(slim ? PlayerModelType.SLIM : PlayerModelType.WIDE);
        if (look.isPlayerSkin()) {
            return new ResolvableProfile.Dynamic(Either.left(look.skinPlayer()),
                    new PlayerSkin.Patch(Optional.empty(), cape, Optional.empty(), Optional.empty()));
        }
        Optional<ResourceTexture> body = look.skinPainted() != null ? Optional.of(new ResourceTexture(SkinPack.painted(look.skinPainted())))
                : look.isRemoteSkin() ? Optional.of(new ResourceTexture(SkinPack.fromWeb(look.skinUrl()))) : texture(look.skinTexture());
        return new ResolvableProfile.Static(Either.right(ResolvableProfile.Partial.EMPTY),
                new PlayerSkin.Patch(body, cape, Optional.empty(), model));
    }

    /** The client puts "textures/" before the name and ".png" behind it. */
    private static Optional<ResourceTexture> texture(com.storynpcs.domain.common.NamespacedId file) {
        if (file == null || file.equals(DisplayProjectionResolver.DEFAULT_SKIN)) return Optional.empty();
        Identifier id = Identifier.tryParse(file.toString());
        return Optional.ofNullable(id).map(found -> new ResourceTexture(found.withPath(path ->
                path.replaceFirst("^textures/", "").replaceFirst("\\.png$", ""))));
    }

    static boolean isSkin(DataValue<?> value) {
        return value.id() == PROFILE && value.value() instanceof ResolvableProfile;
    }

    /** Leaves out pictures the client does not have: it would show purple squares in their place. */
    static DataValue<?> forClient(DataValue<?> value, UUID player) {
        if (value.id() != PROFILE || !(value.value() instanceof ResolvableProfile profile)) return value;
        PlayerSkin.Patch skin = profile.skinPatch();
        var shown = new PlayerSkin.Patch(skin.body().filter(picture -> Skins.has(player, picture.id())),
                skin.cape().filter(picture -> Skins.has(player, picture.id())), skin.elytra(), skin.model());
        if (shown.equals(skin)) return value;
        return value(PROFILE, EntityDataSerializers.RESOLVABLE_PROFILE, switch (profile) {
            case ResolvableProfile.Static known -> new ResolvableProfile.Static(known.unpack(), shown);
            case ResolvableProfile.Dynamic named -> new ResolvableProfile.Dynamic(Either.left(named.name().orElseThrow()), shown);
            default -> profile;
        });
    }

    static Disguise thrown(ItemStack item) {
        return item.isEmpty() ? ARROW : new Disguise(EntityType.SNOWBALL, THROWN_ITEM,
                List.of(value(THROWN_ITEM, EntityDataSerializers.ITEM_STACK, item.copy())), 0);
    }

    private static <T> DataValue<T> value(int number, EntityDataSerializer<T> kind, T value) {
        return new DataValue<>(number, kind, value);
    }
}
