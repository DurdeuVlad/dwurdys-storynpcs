package com.storynpcs.lite.editor;

import com.storynpcs.editor.quest.Aim;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Where a player stands and which block within reach they look at behind the window. */
record PlayerAim(ServerPlayer player) implements Aim {

    @Override public String place() { return written(player.blockPosition()); }

    @Override public String block() {
        return player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK ? written(hit.getBlockPos()) : "";
    }

    private String written(BlockPos pos) {
        return player.level().dimension().identifier() + "@" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }
}
