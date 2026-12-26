package com.storynpcs.lite;

import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import com.storynpcs.lite.entity.NpcBody;
import com.storynpcs.lite.entity.Viewers;
import com.storynpcs.lite.window.Screens;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.damage.CraftDamageSource;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldSaveEvent;

/** Tells the mod what happens, in the events it knows from NeoForge. */
final class Bridge implements Listener {
    private static final int LOOK_AGAIN_TICKS = 20;

    private final Screens screens;
    private boolean started;

    Bridge(Screens screens) { this.screens = screens; }

    private static MinecraftServer server() { return MinecraftServer.getServer(); }

    // ---- server and worlds ----

    @EventHandler public void on(ServerLoadEvent event) {
        if (started) return;
        started = true;
        NeoForge.EVENT_BUS.post(new ServerStartedEvent(server()));
    }

    @EventHandler public void on(ServerTickEndEvent event) {
        if (!started) return;
        NeoForge.EVENT_BUS.post(new ServerTickEvent.Post(server()));
        for (var player : server().getPlayerList().getPlayers()) screens.tick(player, event.getTickNumber());
        if (event.getTickNumber() % LOOK_AGAIN_TICKS != 0) return;
        for (var level : server().getAllLevels()) {
            if (level.players().isEmpty()) continue;
            for (var entity : level.getAllEntities()) if (entity instanceof NpcBody) Viewers.recheck(entity);
        }
    }

    @EventHandler public void on(WorldLoadEvent event) {
        NeoForge.EVENT_BUS.post(new LevelEvent.Load(((CraftWorld) event.getWorld()).getHandle()));
    }

    @EventHandler public void on(WorldSaveEvent event) {
        NeoForge.EVENT_BUS.post(new LevelEvent.Save(((CraftWorld) event.getWorld()).getHandle()));
    }

    // ---- players ----

    @EventHandler(priority = EventPriority.LOWEST) public void beforeJoin(PlayerJoinEvent event) {
        Viewers.watch(((CraftPlayer) event.getPlayer()).getHandle());
    }

    @EventHandler(priority = EventPriority.HIGHEST) public void on(PlayerJoinEvent event) {
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(((CraftPlayer) event.getPlayer()).getHandle()));
    }

    @EventHandler public void on(PlayerQuitEvent event) {
        screens.left(((CraftPlayer) event.getPlayer()).getHandle());
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(((CraftPlayer) event.getPlayer()).getHandle()));
    }

    @EventHandler public void on(PlayerChangedWorldEvent event) {
        screens.entitiesForgotten(((CraftPlayer) event.getPlayer()).getHandle());
    }

    @EventHandler public void on(PlayerPostRespawnEvent event) {
        screens.entitiesForgotten(((CraftPlayer) event.getPlayer()).getHandle());
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(((CraftPlayer) event.getPlayer()).getHandle()));
    }

    // ---- entities ----

    @EventHandler public void on(EntityRemoveFromWorldEvent event) {
        var entity = ((CraftEntity) event.getEntity()).getHandle();
        if (entity instanceof NpcBody) NeoForge.EVENT_BUS.post(new EntityLeaveLevelEvent(entity, entity.level()));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void on(EntityDamageEvent event) {
        if (!(((CraftEntity) event.getEntity()).getHandle() instanceof LivingEntity hurt)) return;
        var source = ((CraftDamageSource) event.getDamageSource()).getHandle();
        float before = (float) event.getDamage();
        float after = NeoForge.EVENT_BUS.post(new LivingDamageEvent.Pre(hurt, source, before)).getNewDamage();
        if (after != before) event.setDamage(after);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void on(EntityDeathEvent event) {
        var dead = (LivingEntity) ((CraftEntity) event.getEntity()).getHandle();
        NeoForge.EVENT_BUS.post(new LivingDeathEvent(dead, ((CraftDamageSource) event.getDamageSource()).getHandle()));
    }
}
