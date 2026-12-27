package com.storynpcs.mixin;

import com.storynpcs.dungeon.DungeonLand;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.PrimaryLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** What the game writes into level.dat. There is no event for it. */
@Mixin(PrimaryLevelData.class)
abstract class PrimaryLevelDataMixin {

    // Both names of createTag, see SituationalMusicMixin.
    @Inject(method = {"createTag", "m_6626_"}, at = @At("RETURN"), remap = false)
    private void storynpcs$onSave(CallbackInfoReturnable<CompoundTag> saved) {
        DungeonLand.leaveOutOf(saved.getReturnValue());
    }
}
