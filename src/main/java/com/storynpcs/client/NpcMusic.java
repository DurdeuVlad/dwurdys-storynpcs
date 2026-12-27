package com.storynpcs.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Music that StoryNPCs plays in place of that of the game, again and again until its slot is
 * emptied. It goes through the game's own music, so the volume slider for music counts.
 */
public final class NpcMusic {

    /** Later ones win. */
    public enum Slot { REGION, EVENT, FIGHT }

    private static final Map<Slot, Music> SLOTS = new EnumMap<>(Slot.class);
    /** What was chosen last, to stop it when nothing takes its place. */
    private static final AtomicReference<Music> CHOSEN = new AtomicReference<>();

    private NpcMusic() {}

    static void register(IEventBus bus) {
        bus.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> SLOTS.clear());
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> SLOTS.clear());
    }

    /**
     * Plays a sound of the game, of a mod or of a resource pack.
     * @param sound its id; blank or unknown to this client empties the slot
     */
    public static void play(Slot slot, String sound) {
        ResourceLocation id = sound == null || sound.isBlank() ? null : ResourceLocation.tryParse(sound.trim());
        if (id == null || Minecraft.getInstance().getSoundManager().getSoundEvent(id) == null) {
            SLOTS.remove(slot);
            return;
        }
        Music playing = SLOTS.get(slot);
        if (playing != null && playing.getEvent().value().getLocation().equals(id)) return;
        SLOTS.put(slot, new Music(Holder.direct(SoundEvent.createVariableRangeEvent(id)), 0, 0, true));
    }

    public static void stop(Slot slot) { SLOTS.remove(slot); }

    /**
     * What to play now, asked by the game every tick through {@link com.storynpcs.mixin.SituationalMusicMixin}.
     * @param ofTheGame what it would play by itself
     */
    public static Music choose(Music ofTheGame) {
        Music next = SLOTS.isEmpty() ? null : SLOTS.get(Collections.max(SLOTS.keySet()));
        if (!StoryNpcsClientConfig.PLAY_MUSIC.get()) next = null;
        Music before = CHOSEN.getAndSet(next);
        if (next == null && before != null) Minecraft.getInstance().getMusicManager().stopPlaying(before);
        return next == null ? ofTheGame : next;
    }
}
