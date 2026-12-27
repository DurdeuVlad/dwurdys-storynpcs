package com.storynpcs.runtime;

import com.storynpcs.api.event.GearUpgradeEvent;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * What players see and hear when an NPC does something for them. Only looks:
 * nothing here changes the world, and it all works with older clients.
 */
public final class NpcGestures {

    private NpcGestures() {}

    /** A healer heals somebody: it lifts its arm towards them, and hearts rise from them. */
    public static void heal(StoryNpcEntity npc, LivingEntity healed) {
        above(npc, ParticleTypes.HEART, 1);
        around(healed, ParticleTypes.HEART, 3);
        if (npc.gesture(healed)) {
            sound(npc, SoundEvents.AMETHYST_BLOCK_CHIME, 0.6F, 1.2F);
        }
    }

    /** A healer gives somebody an effect without healing them. */
    public static void enchant(StoryNpcEntity npc, LivingEntity patient, boolean harmful) {
        around(patient, harmful ? ParticleTypes.WITCH : ParticleTypes.HAPPY_VILLAGER, 6);
        if (npc.gesture(patient)) {
            sound(npc, SoundEvents.AMETHYST_BLOCK_CHIME, 0.6F, harmful ? 0.6F : 1.2F);
        }
    }

    /** A bard plays: notes rise from it while somebody listens. */
    public static void play(StoryNpcEntity npc, LivingEntity listener) {
        npc.gesture(listener);
        if (npc.level() instanceof ServerLevel level) {
            for (int i = 0; i < 2; i++) {
                // Without a count the first offset is the color of the note.
                level.sendParticles(ParticleTypes.NOTE, npc.getX() + npc.getRandom().nextFloat() - 0.5,
                        npc.getY() + npc.getBbHeight() + 0.1 + 0.4 * i, npc.getZ() + npc.getRandom().nextFloat() - 0.5,
                        0, npc.getRandom().nextInt(25) / 24.0, 0, 0, 1);
            }
        }
    }

    /** An NPC gives an effect to those around it. */
    public static void bless(StoryNpcEntity npc, List<? extends LivingEntity> blessed) {
        npc.gesture(blessed.get(0));
        above(npc, ParticleTypes.ENCHANT, 12);
        for (LivingEntity target : blessed) {
            around(target, ParticleTypes.HAPPY_VILLAGER, 6);
        }
    }

    /** An NPC hands something to a player. */
    public static void handOver(StoryNpcEntity npc, LivingEntity to, ItemStack gift) {
        npc.gesture(to);
        if (npc.level() instanceof ServerLevel level && !gift.isEmpty()) {
            double dx = to.getX() - npc.getX();
            double dz = to.getZ() - npc.getZ();
            double far = Math.max(0.1, Math.sqrt(dx * dx + dz * dz));
            var item = new ItemParticleOption(ParticleTypes.ITEM, net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(gift));
            for (int i = 0; i < 6; i++) {
                level.sendParticles(item, npc.getX() + 0.5 * dx / far, npc.getY() + npc.getBbHeight() * 0.65,
                        npc.getZ() + 0.5 * dz / far, 0, dx / far, 0.6 + 0.1 * i, dz / far, 0.2);
            }
        }
        sound(npc, SoundEvents.ITEM_PICKUP, 0.4F, 1.4F);
    }

    /** A trainer shows how it is done. */
    public static void teach(StoryNpcEntity npc, LivingEntity pupil) {
        npc.gesture(pupil);
        around(pupil, ParticleTypes.HAPPY_VILLAGER, 6);
        sound(npc, SoundEvents.PLAYER_LEVELUP, 0.5F, 1.4F);
    }

    /** A blacksmith works on something of a player, and it shows how that ended. */
    public static void forge(StoryNpcEntity npc, LivingEntity owner, GearUpgradeEvent.Outcome outcome) {
        npc.gesture(owner);
        above(npc, ParticleTypes.LAVA, 4);
        switch (outcome) {
            case SUCCESS -> {
                around(owner, ParticleTypes.HAPPY_VILLAGER, 6);
                sound(npc, SoundEvents.ANVIL_USE, 0.6F, 1.2F);
                sound(npc, SoundEvents.PLAYER_LEVELUP, 0.5F, 1.6F);
            }
            case BROKEN -> {
                above(npc, ParticleTypes.LARGE_SMOKE, 8);
                sound(npc, SoundEvents.ITEM_BREAK.value(), 1.0F, 0.8F);
            }
            default -> {
                above(npc, ParticleTypes.SMOKE, 8);
                sound(npc, SoundEvents.ANVIL_LAND, 0.5F, 0.7F);
            }
        }
    }

    /** A postman hands over letters. */
    public static void deliver(StoryNpcEntity npc, LivingEntity to) {
        npc.gesture(to);
        sound(npc, SoundEvents.BOOK_PAGE_TURN, 1.0F, 1.0F);
    }

    /** A summoner calls somebody. */
    public static void summon(StoryNpcEntity npc, Entity summoned) {
        npc.gesture(null);
        above(npc, ParticleTypes.WITCH, 8);
        if (npc.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.POOF, summoned.getX(), summoned.getY() + summoned.getBbHeight() / 2,
                    summoned.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
        }
    }

    /** The song that a bard is set up with, if this game knows it. */
    public static void song(StoryNpcEntity npc, @Nullable String id) {
        var key = id == null ? null : net.minecraft.resources.Identifier.tryParse(id);
        if (key != null) {
            BuiltInRegistries.SOUND_EVENT.getOptional(key).ifPresent(song -> npc.level().playSound(null,
                    npc.getX(), npc.getY(), npc.getZ(), song, SoundSource.RECORDS, 1.0F, 1.0F));
        }
    }

    /** Around the body, and only for the others: a heart in front of the eyes hides the whole screen. */
    private static void around(LivingEntity who, ParticleOptions what, int count) {
        if (who.level() instanceof ServerLevel level) {
            for (ServerPlayer viewer : level.players()) {
                if (viewer != who) {
                    level.sendParticles(viewer, what, false, false, who.getX(), who.getY(0.6), who.getZ(),
                            count, who.getBbWidth() * 0.6, who.getBbHeight() * 0.25, who.getBbWidth() * 0.6, 0.02);
                }
            }
        }
    }

    private static void above(LivingEntity who, ParticleOptions what, int count) {
        if (who.level() instanceof ServerLevel level) {
            level.sendParticles(what, who.getX(), who.getY() + who.getBbHeight(), who.getZ(),
                    count, who.getBbWidth() / 2, 0.25, who.getBbWidth() / 2, 0.02);
        }
    }

    private static void sound(StoryNpcEntity npc, SoundEvent sound, float volume, float pitch) {
        npc.level().playSound(null, npc.getX(), npc.getY(), npc.getZ(), sound, SoundSource.NEUTRAL, volume, pitch);
    }
}
