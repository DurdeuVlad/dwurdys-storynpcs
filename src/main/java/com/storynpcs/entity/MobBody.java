package com.storynpcs.entity;

import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.entity.EntitySpawnReason;
import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.domain.npc.NpcAi.AnimationStance;
import com.storynpcs.item.SavedItemData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.panda.Panda;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The mob an NPC looks like. A real entity of that type is made but never put into the world: it
 * follows what the NPC does, and the mob's own renderer draws it. That gives every mob, also one of
 * another mod, its own model, texture and movement. The server only makes one to learn its size.
 */
public final class MobBody {

    /** Data that would tie the figure to another entity or place. */
    private static final List<String> NOT_ABOUT_LOOKS = List.of("id", "UUID", "Pos", "Motion", "Rotation", "Passengers");
    private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    /** The game's own box of the dragon is 16 blocks wide, mostly air between its wings. */
    private static final EntityDimensions DRAGON_SIZE = EntityDimensions.scalable(5.0F, 3.0F).withEyeHeight(2.4F);
    /** Mobs whose attack is an animation of their own play it on this event. */
    private static final byte ATTACK_EVENT = 4;

    private final Entity figure;
    private final Map<EquipmentSlot, ItemStack> ownItems = new EnumMap<>(EquipmentSlot.class);
    private boolean moves = true;
    private boolean swinging;

    private MobBody(Entity figure) {
        this.figure = figure;
        if (figure instanceof LivingEntity living) {
            for (EquipmentSlot slot : WORN) ownItems.put(slot, living.getItemBySlot(slot));
        }
    }

    public Entity figure() { return figure; }

    // ---- which mobs ----

    /** Everything alive, and the end crystal, which earlier versions offered as a body. */
    public static boolean canBe(EntityType<?> type) {
        return type == EntityType.END_CRYSTAL || DefaultAttributes.hasSupplier(type) && type != EntityType.PLAYER
                && type != StoryNpcRegistry.STORY_NPC.get() && type != StoryNpcRegistry.NPC_FAKE_LIVING.get();
    }

    public static Optional<EntityType<?>> type(String id) {
        Identifier key = Identifier.tryParse(id);
        return key == null ? Optional.empty()
                : BuiltInRegistries.ENTITY_TYPE.getOptional(key).filter(MobBody::canBe);
    }

    /** The mob of this look, or empty when there is none, it cannot be made or its mod is missing. */
    public static Optional<MobBody> create(DisplayProjection look, Level level) {
        try {
            EntityType<?> type = type(look.mobId()).orElse(null);
            Entity figure = type == null ? null : type.create(level, EntitySpawnReason.LOAD);
            if (figure == null) return Optional.empty();
            if (!look.mobData().isEmpty()) applyData(figure, look.mobData());
            figure.setSilent(true);
            figure.noPhysics = true;
            return Optional.of(new MobBody(figure));
        } catch (RuntimeException | LinkageError broken) {
            StoryNpcs.LOGGER.warn("NPC '{}' cannot look like {}: {}", look.name(), look.mobId(), broken.toString());
            return Optional.empty();
        }
    }

    private static void applyData(Entity figure, String text) {
        try {
            CompoundTag data = SavedItemData.mobData(EntityType.getKey(figure.getType()).toString(),
                    TagParser.parseCompoundFully(text));
            NOT_ABOUT_LOOKS.forEach(data::remove);
            TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, figure.registryAccess());
            figure.saveWithoutId(saved);
            figure.load(TagValueInput.create(ProblemReporter.DISCARDING, figure.registryAccess(),
                    saved.buildResult().merge(data)));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException unreadable) {
            StoryNpcs.LOGGER.warn("Mob data '{}' cannot be read: {}", text, unreadable.getMessage());
        }
    }

    EntityDimensions size() {
        return figure instanceof EnderDragon ? DRAGON_SIZE : figure.getDimensions(net.minecraft.world.entity.Pose.STANDING);
    }

    // ---- client: doing what the NPC does ----

    /** Lets the mob live for one tick where the NPC is, which moves its legs, tail, wings and so on. */
    void tick(StoryNpcEntity npc) {
        follow(npc);
        if (!moves) return;
        try {
            figure.tickCount++;
            if (figure instanceof LivingEntity living) {
                // Dying is up to the NPC. The iron golem shows cracks when it is hurt.
                float health = npc.getMaxHealth() > 0 ? npc.getHealth() / npc.getMaxHealth() : 1;
                living.setHealth(Math.max(0.01F, health) * living.getMaxHealth());
            }
            if (npc.swinging && !swinging) figure.handleEntityEvent(ATTACK_EVENT);
            swinging = npc.swinging;
            figure.tick();
        } catch (RuntimeException | LinkageError broken) {
            moves = false;
            StoryNpcs.LOGGER.warn("{} stands still as an NPC, it cannot move outside the world: {}",
                    figure.getType(), broken.toString());
        }
        follow(npc);
    }

    /** Takes over the place, posture and items of the NPC. Called again for every picture. */
    public void follow(StoryNpcEntity npc) {
        // The dragon's model looks the other way.
        float turn = figure instanceof EnderDragon ? 180 : 0;
        figure.setPos(npc.getX(), npc.getY(), npc.getZ());
        figure.xo = figure.xOld = npc.xo;
        figure.yo = figure.yOld = npc.yo;
        figure.zo = figure.zOld = npc.zo;
        figure.setDeltaMovement(npc.getX() - npc.xo, npc.getY() - npc.yo, npc.getZ() - npc.zo);
        figure.setYRot((turn == 0 ? npc.getYRot() : npc.yBodyRot) + turn);
        figure.yRotO = (turn == 0 ? npc.yRotO : npc.yBodyRotO) + turn;
        figure.setXRot(npc.getXRot());
        figure.xRotO = npc.xRotO;
        figure.setOnGround(npc.onGround() || npc.isPreview());
        figure.setInvisible(npc.isInvisible());
        if (!(figure instanceof LivingEntity living)) return;
        living.yBodyRot = npc.yBodyRot + turn;
        living.yBodyRotO = npc.yBodyRotO + turn;
        living.yHeadRot = npc.yHeadRot + turn;
        living.yHeadRotO = npc.yHeadRotO + turn;
        living.hurtTime = npc.hurtTime;
        living.hurtDuration = npc.hurtDuration;
        living.deathTime = npc.deathTime;
        living.swinging = npc.swinging;
        living.swingingArm = npc.swingingArm;
        living.swingTime = npc.swingTime;
        living.attackAnim = npc.attackAnim;
        living.oAttackAnim = npc.oAttackAnim;
        pose(living, npc);
        for (EquipmentSlot slot : WORN) {
            ItemStack item = npc.getItemBySlot(slot);
            if (item.isEmpty()) item = ownItems.get(slot);
            if (living.getItemBySlot(slot) != item) living.setItemSlot(slot, item);
        }
    }

    private static void pose(LivingEntity figure, StoryNpcEntity npc) {
        AnimationStance stance = npc.animationStance();
        boolean sits = stance == AnimationStance.SITTING;
        if (figure instanceof TamableAnimal pet) pet.setInSittingPose(sits);
        else if (figure instanceof Fox fox) fox.setSitting(sits);
        else if (figure instanceof Panda panda) panda.sit(sits);
        if (figure instanceof Mob mob) mob.setAggressive(npc.isAggressive() || stance == AnimationStance.AIMING);
        if (figure.getPose() != npc.getPose()
                && Set.of(net.minecraft.world.entity.Pose.STANDING, net.minecraft.world.entity.Pose.CROUCHING,
                        net.minecraft.world.entity.Pose.SLEEPING).contains(npc.getPose())) {
            figure.setPose(npc.getPose());
        }
    }
}
