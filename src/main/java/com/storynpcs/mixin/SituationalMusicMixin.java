package com.storynpcs.mixin;

import com.storynpcs.client.NpcMusic;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.Music;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Forge 47 has no event for the choice of music, which later versions have. */
@Mixin(Minecraft.class)
abstract class SituationalMusicMixin {

    // Both names of getSituationalMusic: the one in the development game and the one in a real Forge game. A refmap
    // would need the annotation processor of Mixin, which does not compile against the game that CI builds with.
    @Inject(method = {"getSituationalMusic", "m_91107_"}, at = @At("RETURN"), cancellable = true, remap = false)
    private void storynpcs$chooseMusic(CallbackInfoReturnable<Music> choice) {
        Music ofTheGame = choice.getReturnValue();
        Music chosen = NpcMusic.choose(ofTheGame);
        if (chosen != ofTheGame) choice.setReturnValue(chosen);
    }
}
