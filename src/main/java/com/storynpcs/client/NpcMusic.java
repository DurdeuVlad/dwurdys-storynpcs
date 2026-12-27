package com.storynpcs.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.SelectMusicEvent;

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
        bus.addListener(NpcMusic::onSelect);
        bus.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> SLOTS.clear());
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> SLOTS.clear());
    }

    /**
     * Plays a sound of the game, of a mod or of a resource pack.
     * @param sound its id; blank or unknown to this client empties the slot
     */
    public static void play(Slot slot, String sound) {
        Identifier id = sound == null || sound.isBlank() ? null : Identifier.tryParse(sound.trim());
        if (id == null || Minecraft.getInstance().getSoundManager().getSoundEvent(id) == null) {
            SLOTS.remove(slot);
            return;
        }
        Music playing = SLOTS.get(slot);
        if (playing != null && playing.sound().value().location().equals(id)) return;
        SLOTS.put(slot, new Music(Holder.direct(SoundEvent.createVariableRangeEvent(id)), 0, 0, true));
    }

    public static void stop(Slot slot) { SLOTS.remove(slot); }

    /** Whether the player hears music of StoryNPCs now, or is about to. */
    public static boolean isChosen() { return next() != null; }

    private static Music next() {
        return SLOTS.isEmpty() || !StoryNpcsClientConfig.PLAY_MUSIC.get() ? null : SLOTS.get(Collections.max(SLOTS.keySet()));
    }

    private static void onSelect(SelectMusicEvent event) {
        Music next = next();
        Music before = CHOSEN.getAndSet(next);
        if (next == null && before != null) Minecraft.getInstance().getMusicManager().stopPlaying(before);
        if (next != null) event.setMusic(next);
    }
}
