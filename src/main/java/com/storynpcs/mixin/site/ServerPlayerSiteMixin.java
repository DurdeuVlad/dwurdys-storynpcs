package com.storynpcs.mixin.site;

import com.storynpcs.runtime.site.SeesSitesHere;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** A player knows what they see, so that the game can ask at every step. */
@Mixin(ServerPlayer.class)
public class ServerPlayerSiteMixin implements SeesSitesHere {

    @Unique
    private @Nullable SiteView storynpcs$view;

    @Override
    public @Nullable SiteView storynpcs$siteView() { return storynpcs$view; }

    @Override
    public void storynpcs$setSiteView(@Nullable SiteView view) { storynpcs$view = view; }
}
