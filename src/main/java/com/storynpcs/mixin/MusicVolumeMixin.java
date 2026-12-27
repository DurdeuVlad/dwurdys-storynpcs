package com.storynpcs.mixin;

import com.storynpcs.client.NpcMusic;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets the music of a boss fight or a region be heard in biomes that turn music off.
 *
 * <p>Such a biome (the Pale Garden) sets the volume of all music to zero, and the game then
 * fades out and stops whatever plays, also what a mod chose. NeoForge has an event for the
 * piece, but none for this volume. The volume slider of the player still counts.
 */
@Mixin(Minecraft.class)
abstract class MusicVolumeMixin {
    @Inject(method = "getMusicVolume", at = @At("HEAD"), cancellable = true)
    private void storynpcs$fullVolume(CallbackInfoReturnable<Float> result) {
        if (NpcMusic.isChosen()) result.setReturnValue(1.0F);
    }
}
