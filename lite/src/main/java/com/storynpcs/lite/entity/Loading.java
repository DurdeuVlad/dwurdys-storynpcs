package com.storynpcs.lite.entity;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.storynpcs.dungeon.DungeonLand;
import com.storynpcs.entity.StoryNpcRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.storage.TagValueInput;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.persistence.CraftPersistentDataContainer;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

/** Makes NPCs again out of what {@link Saved} left in a chunk. */
public final class Loading implements Listener {
    private final Plugin plugin;
    private boolean fromDisk;
    /** Who woke before the mod had read its definitions, in chunks that are always loaded. Null once it has. */
    private List<NpcBody> early = new ArrayList<>();

    public Loading(Plugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.LOWEST) public void on(EntitiesLoadEvent event) {
        for (var loaded : event.getEntities()) {
            Entity entity = ((CraftEntity) loaded).getHandle();
            if (loaded instanceof Mannequin && saved(entity) != null) {
                wake(entity);
            } else if (!(entity instanceof NpcBody)
                    && NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(entity, entity.level(), true)).isCanceled()) {
                entity.discard(null);
            }
        }
    }

    /** After {@code Bridge}. The mod looks for them too, but Paper has them not in the list of the world yet. */
    @EventHandler(priority = EventPriority.MONITOR) public void on(ServerLoadEvent event) {
        if (early == null) return;
        var npcs = early;
        early = null;
        for (NpcBody npc : npcs) {
            if (!npc.isRemoved()) NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(npc, npc.level(), false));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST) public void on(EntityAddToWorldEvent event) {
        Entity entity = ((CraftEntity) event.getEntity()).getHandle();
        if (entity instanceof NpcBody npc) {
            if (early != null) early.add(npc);
            if (NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(npc, npc.level(), fromDisk)).isCanceled()) {
                plugin.getServer().getScheduler().runTask(plugin, () -> npc.discard(null));
            }
        } else if (entity instanceof Mob && DungeonLand.isDungeon(entity.level())) {
            NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(entity, entity.level(), false));
        } else if (event.getEntity() instanceof Mannequin) {
            // One that came another way than with its chunk, such as from a command or another plugin.
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!entity.isRemoved() && saved(entity) != null) wake(entity);
            });
        }
    }

    private static CompoundTag saved(Entity entity) {
        var data = (CraftPersistentDataContainer) entity.getBukkitEntity().getPersistentDataContainer();
        return data.getTag(Saved.KEY) instanceof CompoundTag tag ? tag : null;
    }

    private void wake(Entity shell) {
        CompoundTag tag = saved(shell);
        ServerLevel level = (ServerLevel) shell.level();
        NpcBody npc = StoryNpcRegistry.STORY_NPC.get().create(level, EntitySpawnReason.LOAD);
        npc.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
        npc.snapTo(shell.getX(), shell.getY(), shell.getZ(), shell.getYRot(), shell.getXRot());
        npc.setUUID(shell.getUUID());
        var riders = java.util.List.copyOf(shell.getPassengers());
        Entity vehicle = shell.getVehicle();
        shell.discard(null);
        fromDisk = true;
        try {
            level.addFreshEntity(npc, CreatureSpawnEvent.SpawnReason.DEFAULT);
        } finally {
            fromDisk = false;
        }
        for (Entity rider : riders) rider.startRiding(npc, true, false);
        if (vehicle != null) npc.startRiding(vehicle, true, false);
    }
}
