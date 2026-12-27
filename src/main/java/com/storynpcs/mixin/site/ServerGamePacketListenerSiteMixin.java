package com.storynpcs.mixin.site;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.storynpcs.runtime.site.SitePackets;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** What a player who sees other blocks than those of the world is told, and kicked for. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerSiteMixin {

    @Shadow
    public ServerPlayer player;

    /**
     * When a block of the world changes, players who see another one there do not hear of it. And a chunk is
     * followed by the blocks of its looks: Forge 47 has no event for a chunk that was sent.
     */
    @WrapMethod(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V")
    private void storynpcs$send(Packet<?> packet, @Nullable PacketSendListener listener, Operation<Void> game) {
        SiteView view = SiteSight.of(player);
        if (view == null) {
            game.call(packet, listener);
            return;
        }
        Packet<?> seen = SitePackets.seenBy(view, packet);
        if (seen == null) return;
        game.call(seen, listener);
        if (seen instanceof ClientboundSectionBlocksUpdatePacket many) {
            SitePackets.after(player, view, many);
        } else if (seen instanceof ClientboundLevelChunkWithLightPacket chunk) {
            SitePackets.chunk(player, view, new ChunkPos(chunk.getX(), chunk.getZ()));
        }
    }

    /** Nobody is kicked for flying who stands on a floor that others do not see. */
    @WrapMethod(method = "noBlocksAround")
    private boolean storynpcs$noBlocksAround(Entity entity, Operation<Boolean> world) {
        SiteView view = SiteSight.of(entity);
        return view == null ? world.call(entity) : view.over(entity.level())
                .getBlockStates(entity.getBoundingBox().inflate(0.0625).expandTowards(0.0, -0.55, 0.0))
                .allMatch(BlockBehaviour.BlockStateBase::isAir);
    }
}
