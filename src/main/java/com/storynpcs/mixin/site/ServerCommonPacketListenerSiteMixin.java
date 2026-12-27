package com.storynpcs.mixin.site;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.storynpcs.runtime.site.SitePackets;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

/** When a block of the world changes, players who see another one there do not hear of it. */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerCommonPacketListenerSiteMixin {

    @WrapMethod(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V")
    private void storynpcs$send(Packet<?> packet, @Nullable PacketSendListener listener, Operation<Void> game) {
        SiteView view = (Object) this instanceof ServerGamePacketListenerImpl play ? SiteSight.of(play.player) : null;
        if (view == null) {
            game.call(packet, listener);
            return;
        }
        Packet<?> seen = SitePackets.seenBy(view, packet);
        if (seen == null) return;
        game.call(seen, listener);
        if (seen instanceof ClientboundSectionBlocksUpdatePacket many) {
            SitePackets.after(((ServerGamePacketListenerImpl) (Object) this).player, view, many);
        }
    }
}
