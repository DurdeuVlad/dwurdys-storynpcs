package com.storynpcs.runtime.block;

import com.storynpcs.command.OpLevel;
import com.storynpcs.block.DoorBlockEntity;
import com.storynpcs.block.ScriptBlockEntity;
import com.storynpcs.block.ScriptedBlock;
import com.storynpcs.block.ScriptedBlockEntity;
import com.storynpcs.runtime.ScriptMemory;
import com.storynpcs.runtime.ScriptNpcs;
import com.storynpcs.script.api.ScriptContext;
import com.storynpcs.script.api.ScriptHostApi;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/** What scripts make their block or door do. Each call looks the block up again: it may be gone by now. */
public final class ScriptBlocks {

    private static final int COMMAND_PERMISSION = 2;
    /** Blocks from which a player reads what a block says. */
    private static final double HEARD_FROM = 16;

    private final Supplier<MinecraftServer> server;

    public ScriptBlocks(Supplier<MinecraftServer> server) { this.server = server; }

    /** How a context names a block; the opposite of {@link #at}. */
    public static String name(BlockPos pos) { return pos.getX() + " " + pos.getY() + " " + pos.getZ(); }

    @Nullable
    private ScriptBlockEntity<?> at(ScriptContext context) {
        MinecraftServer running = server.get();
        Identifier dimension = Identifier.tryParse(context.levelKey());
        ServerLevel level = running == null || dimension == null ? null
                : running.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (level == null) return null;
        String[] at = context.block().split(" ");
        BlockPos pos = new BlockPos(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]));
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof ScriptBlockEntity<?> block ? block : null;
    }

    // ---- as an NPC would ----

    public int say(ScriptContext context, String text) {
        ScriptBlockEntity<?> block = at(context);
        if (block == null) return 0;
        String line = context.playerName() == null ? text : text.replace("@player", context.playerName());
        int heard = 0;
        for (ServerPlayer player : ((ServerLevel) block.getLevel()).players()) {
            if (distance(block, player) <= HEARD_FROM) {
                player.sendSystemMessage(Component.literal(line));
                heard++;
            }
        }
        return heard;
    }

    public boolean sayTo(ScriptContext context, @Nullable ServerPlayer player, String text) {
        ScriptBlockEntity<?> block = at(context);
        if (block == null || player == null || player.level() != block.getLevel()
                || distance(block, player) > HEARD_FROM) {
            return false;
        }
        player.sendSystemMessage(Component.literal(text.replace("@player", player.getName().getString())));
        return true;
    }

    @Nullable
    public double[] position(ScriptContext context) {
        ScriptBlockEntity<?> block = at(context);
        if (block == null) return null;
        Vec3 middle = Vec3.atBottomCenterOf(block.getBlockPos());
        return new double[] {middle.x, middle.y, middle.z};
    }

    public double distanceTo(ScriptContext context, @Nullable ServerPlayer player) {
        ScriptBlockEntity<?> block = at(context);
        return block == null || player == null || player.level() != block.getLevel() ? -1 : distance(block, player);
    }

    private static double distance(ScriptBlockEntity<?> block, ServerPlayer player) {
        return Math.sqrt(player.distanceToSqr(Vec3.atCenterOf(block.getBlockPos())));
    }

    public boolean remember(ScriptContext context, String key, @Nullable Object value, boolean saved) {
        ScriptBlockEntity<?> block = at(context);
        if (block == null) return false;
        if (!saved) return ScriptNpcs.remember(block.memory(), key, value);
        block.setChanged();
        return ScriptMemory.write(block.data(), key, value, ScriptHostApi.MAX_DATA_KEYS);
    }

    @Nullable
    public Object recall(ScriptContext context, String key, boolean saved) {
        ScriptBlockEntity<?> block = at(context);
        return block == null ? null : saved ? ScriptMemory.read(block.data(), key) : block.memory().get(key);
    }

    /** Runs a command from the middle of the block, with the rights of a command block. */
    public ScriptHostApi.CommandResult runCommand(MinecraftServer running, ScriptContext context, String command) {
        ScriptBlockEntity<?> block = at(context);
        if (block == null) return new ScriptHostApi.CommandResult(0, "", false);
        Component name = block.getBlockState().getBlock().getName();
        return ScriptNpcs.runCommand(running, answer -> new CommandSourceStack(answer,
                Vec3.atCenterOf(block.getBlockPos()), Vec2.ZERO, (ServerLevel) block.getLevel(),
                OpLevel.permissions(COMMAND_PERMISSION), name.getString(), name, running, null), context.playerName(), command);
    }

    // ---- as only a block can ----

    @Nullable
    private ScriptedBlockEntity block(ScriptContext context) {
        return at(context) instanceof ScriptedBlockEntity block ? block : null;
    }

    public boolean setPower(ScriptContext context, int signal) {
        ScriptedBlockEntity block = block(context);
        return block != null && block.change(state -> state.setValue(ScriptedBlock.POWER, signal));
    }

    public boolean setLight(ScriptContext context, int light) {
        ScriptedBlockEntity block = block(context);
        return block != null && block.change(state -> state.setValue(ScriptedBlock.LIGHT, light));
    }

    public boolean setSolid(ScriptContext context, boolean solid) {
        ScriptedBlockEntity block = block(context);
        return block != null && block.change(state -> state.setValue(ScriptedBlock.SOLID, solid));
    }

    public boolean setLook(ScriptContext context, String look) {
        ScriptBlockEntity<?> block = at(context);
        return block != null && block.setLook(look);
    }

    public boolean openDoor(ScriptContext context, boolean open) {
        return at(context) instanceof DoorBlockEntity door && door.open(open);
    }

    public boolean isDoorOpen(ScriptContext context) {
        return at(context) instanceof DoorBlockEntity door && door.isOpen();
    }

    public int receivedPower(ScriptContext context) {
        ScriptBlockEntity<?> block = at(context);
        return block == null ? 0 : block.receivedPower();
    }

    public int power(ScriptContext context) {
        ScriptedBlockEntity block = block(context);
        return block == null ? 0 : block.getBlockState().getValue(ScriptedBlock.POWER);
    }

    public int light(ScriptContext context) {
        ScriptedBlockEntity block = block(context);
        return block == null ? 0 : block.getBlockState().getValue(ScriptedBlock.LIGHT);
    }

    public boolean isSolid(ScriptContext context) {
        ScriptedBlockEntity block = block(context);
        return block != null && block.getBlockState().getValue(ScriptedBlock.SOLID);
    }
}
