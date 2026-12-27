package com.storynpcs.mixin;

import com.storynpcs.StoryNpcsAccess;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Forge 47 has no event for the statistics of players, which later versions have. The events for made and smelted
 * items leave out stonecutters, smithing tables and the workbenches of other mods.
 */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {

    // Both names of awardStat, see SituationalMusicMixin.
    @Inject(method = {"awardStat", "m_6278_"}, at = @At("HEAD"), remap = false)
    private void storynpcs$onStat(Stat<?> stat, int amount, CallbackInfo info) {
        var player = (ServerPlayer) (Object) this;
        var mod = StoryNpcsAccess.mod(player.level());
        if (mod != null) mod.getQuestWorldTracker().onStat(player, stat, amount);
    }
}
