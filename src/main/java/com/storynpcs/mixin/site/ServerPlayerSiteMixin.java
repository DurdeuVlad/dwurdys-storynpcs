package com.storynpcs.mixin.site;

import com.storynpcs.runtime.site.SeesSitesHere;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** A player knows what they see, so that the game can ask at every step. */
@Mixin(ServerPlayer.class)
public class ServerPlayerSiteMixin implements SeesSitesHere {

    @Unique
    private @Nullable SiteView storynpcs$view;

    /** The world for which the view was made: the first chunks of another one are sent before it is known what is seen there. */
    @Unique
    private @Nullable Level storynpcs$viewOf;

    @Override
    public @Nullable SiteView storynpcs$siteView() {
        return storynpcs$view != null && storynpcs$viewOf == ((ServerPlayer) (Object) this).level() ? storynpcs$view : null;
    }

    @Override
    public void storynpcs$setSiteView(@Nullable SiteView view) {
        storynpcs$view = view;
        storynpcs$viewOf = view == null ? null : ((ServerPlayer) (Object) this).level();
    }
}
