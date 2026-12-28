package com.storynpcs.lite;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.ArgumentType;
import com.storynpcs.lite.window.Screens;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.execution.ExecutionContext;
import net.minecraft.commands.synchronization.ArgumentTypeInfo;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import org.bukkit.craftbukkit.event.CraftEventFactory;
import org.bukkit.craftbukkit.persistence.CraftPersistentDataContainer;

import java.util.Map;

/** What the mod's code gets from Paper where it would ask NeoForge or a later Minecraft. */
public final class Paper {
    private static final String KEY = "storynpcs:data";

    /** Whose value says that a command is running, and in which another one would only be queued. */
    public static final ThreadLocal<ExecutionContext<CommandSourceStack>> RUNNING_COMMANDS = runningCommands();

    private Paper() {}

    @SuppressWarnings("unchecked")
    private static ThreadLocal<ExecutionContext<CommandSourceStack>> runningCommands() {
        return (ThreadLocal<ExecutionContext<CommandSourceStack>>) read(Commands.class, "CURRENT_EXECUTION_CONTEXT");
    }

    private static Object read(Class<?> owner, String name) {
        try {
            var field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("This is not the Paper version StoryNPCs Lite was built for", e);
        }
    }

    /** A client is told that a kind of argument is another one, which it knows. */
    @SuppressWarnings("unchecked")
    static void describeToClients(Class<? extends ArgumentType<?>> kind, ArgumentType<?> known) {
        ((Map<Class<?>, ArgumentTypeInfo<?, ?>>) read(ArgumentTypeInfos.class, "BY_CLASS")).put(kind, new Alias(known));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private record Alias(ArgumentType known) implements ArgumentTypeInfo {
        @Override public Template unpack(ArgumentType argument) { return ArgumentTypeInfos.unpack(known); }

        @Override public void serializeToNetwork(Template template, FriendlyByteBuf buffer) { throw new IllegalStateException(); }

        @Override public Template deserializeFromNetwork(FriendlyByteBuf buffer) { throw new IllegalStateException(); }

        @Override public void serializeToJson(Template template, JsonObject json) { throw new IllegalStateException(); }
    }

    /** Notes on an entity that are saved with it. They live in its Bukkit data. */
    public static CompoundTag data(Entity entity) {
        var kept = (CraftPersistentDataContainer) entity.getBukkitEntity().getPersistentDataContainer();
        if (kept.getTag(KEY) instanceof CompoundTag found) return found;
        CompoundTag fresh = new CompoundTag();
        kept.put(KEY, fresh);
        return fresh;
    }

    /** Whether the plugin shows this to a player. */
    public static boolean shows(Object payloadOrType) {
        var type = payloadOrType instanceof CustomPacketPayload payload ? payload.type() : payloadOrType;
        return Screens.shows((CustomPacketPayload.Type<?>) type);
    }

    /** Any player as somebody to write to; on Minecraft 26.1 they all are. */
    public record Chat(Player player) {
        public void sendSystemMessage(Component text) { player.displayClientMessage(text, false); }

        public void sendSystemMessage(Component text, boolean overHotbar) { player.displayClientMessage(text, overHotbar); }

        public void sendOverlayMessage(Component text) { player.displayClientMessage(text, true); }
    }

    public static Chat chat(Player player) { return new Chat(player); }

    /** Asks the other plugins whether an NPC may break a block, for example inside a protected region. */
    public static boolean mayBreak(ServerLevel level, BlockPos pos, Entity entity) {
        return level.getGameRules().get(GameRules.MOB_GRIEFING) && CraftEventFactory.callEntityChangeBlockEvent(
                entity, pos, level.getFluidState(pos).createLegacyBlock());
    }

    /** Whether the game of a player has a chunk, so that a change of a block in it means something there. */
    public static boolean hasChunk(ServerPlayer player, ChunkPos chunk) { return player.getBukkitEntity().isChunkSent(chunk.toLong()); }

    public static boolean hasChunk(ServerPlayer player, int x, int z) { return hasChunk(player, new ChunkPos(x, z)); }

    public interface BlockEntityMaker<T extends BlockEntity> {
        T create(BlockPos pos, BlockState state);
    }
}
