package com.storynpcs.lite.window;

import com.storynpcs.client.check.CheckText;
import com.storynpcs.service.CheckRoll;
import net.minecraft.server.level.ServerPlayer;
import org.bukkit.SoundCategory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** How a skill check went. It stays in the chat, and stands above the line of the conversation that follows. */
final class Rolls {
    private record Rolled(CheckRoll roll, int tick) {}

    private final Map<UUID, Rolled> last = new HashMap<>();

    void show(ServerPlayer player, CheckRoll roll) {
        last.put(player.getUUID(), new Rolled(roll, now(player)));
        player.displayClientMessage(CheckText.result(roll), false);
        var bukkit = player.getBukkitEntity();
        if (roll.passed()) bukkit.playSound(bukkit, "minecraft:entity.player.levelup", SoundCategory.PLAYERS, 0.5F, 1.4F);
        else bukkit.playSound(bukkit, "minecraft:block.note_block.bass", SoundCategory.PLAYERS, 0.5F, 0.6F);
    }

    /** The roll that decided on what is said now, or null. */
    CheckRoll take(ServerPlayer player) {
        Rolled rolled = last.remove(player.getUUID());
        return rolled != null && now(player) - rolled.tick() <= 1 ? rolled.roll() : null;
    }

    void forget(ServerPlayer player) { last.remove(player.getUUID()); }

    private static int now(ServerPlayer player) { return player.level().getServer().getTickCount(); }
}
