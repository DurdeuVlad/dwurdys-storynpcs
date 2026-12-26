package com.storynpcs.client.boss;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** The music of a boss fight, in place of the music of the game. It goes on until the server says it is over. */
public final class FightMusic {

    private static Song playing;

    private FightMusic() {}

    public static void play(String sound) {
        if (playing != null) playing.fading = true;
        playing = null;
        ResourceLocation id = sound.isBlank() ? null : ResourceLocation.tryParse(sound);
        if (id == null) return;
        playing = new Song(SoundEvent.createVariableRangeEvent(id));
        Minecraft.getInstance().getMusicManager().stopPlaying();
        Minecraft.getInstance().getSoundManager().play(playing);
    }

    private static final class Song extends AbstractTickableSoundInstance {

        private boolean fading;

        private Song(SoundEvent sound) {
            super(sound, SoundSource.MUSIC, RandomSource.create());
            looping = true;
            delay = 0;
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
            volume = 0.8F;
        }

        @Override
        public void tick() {
            // The game starts its own music from time to time.
            if (!fading) {
                Minecraft.getInstance().getMusicManager().stopPlaying();
            } else {
                volume -= 0.03F;
                if (volume <= 0) stop();
            }
        }
    }
}
