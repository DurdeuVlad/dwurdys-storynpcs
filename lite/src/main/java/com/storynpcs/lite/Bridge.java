package com.storynpcs.lite;

import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import com.destroystokyo.paper.event.inventory.PrepareResultEvent;
import com.destroystokyo.paper.event.player.PlayerSetSpawnEvent;
import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import com.storynpcs.creator.recipe.AuthoredCraftingRecipe;
import com.storynpcs.dungeon.DungeonLand;
import com.storynpcs.lite.entity.NpcBody;
import com.storynpcs.lite.entity.Viewers;
import com.storynpcs.lite.window.Screens;
import com.storynpcs.runtime.smith.UpgradeBonus;
import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import io.papermc.paper.event.player.PlayerUntrackEntityEvent;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.stats.Stats;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.StatAwardEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.bukkit.Location;
import org.bukkit.Statistic;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.block.CraftBlock;
import org.bukkit.craftbukkit.damage.CraftDamageSource;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.craftbukkit.potion.CraftPotionUtil;
import org.bukkit.craftbukkit.util.CraftMagicNumbers;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerStatisticIncrementEvent;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldSaveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.PotionEffect;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Tells the mod what happens, in the events it knows from NeoForge. */
final class Bridge implements Listener {
    private static final int LOOK_AGAIN_TICKS = 20;

    private final Screens screens;
    private boolean started;
    /** Whose death the mod has heard of already. */
    private LivingEntity told;

    Bridge(Screens screens) { this.screens = screens; }

    private static MinecraftServer server() { return MinecraftServer.getServer(); }

    // ---- server and worlds ----

    @EventHandler public void on(ServerLoadEvent event) {
        if (started) return;
        started = true;
        NeoForge.EVENT_BUS.post(new ServerStartedEvent(server()));
        AuthoredCraftingRecipe.addTo(server());
    }

    @EventHandler public void on(ServerResourcesReloadedEvent event) {
        if (started) AuthoredCraftingRecipe.addTo(server());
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

    @EventHandler public void on(ChunkUnloadEvent event) {
        var level = ((CraftWorld) event.getWorld()).getHandle();
        if (!DungeonLand.isDungeon(level)) return;
        var chunk = level.getChunkIfLoaded(event.getChunk().getX(), event.getChunk().getZ());
        if (chunk != null) NeoForge.EVENT_BUS.post(new ChunkEvent.Unload(chunk, level));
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
        NameTitles.forget(event.getPlayer().getUniqueId());
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(((CraftPlayer) event.getPlayer()).getHandle()));
    }

    @EventHandler public void on(PlayerChangedWorldEvent event) {
        screens.startsAnew(((CraftPlayer) event.getPlayer()).getHandle());
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(((CraftPlayer) event.getPlayer()).getHandle()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void on(PlayerBedEnterEvent event) {
        if (NeoForge.EVENT_BUS.post(new CanPlayerSleepEvent(((CraftPlayer) event.getPlayer()).getHandle())).getProblem() != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void on(PlayerSetSpawnEvent event) {
        if (event.getLocation() == null || event.getLocation().getWorld() == null) return;
        var level = ((CraftWorld) event.getLocation().getWorld()).getHandle().dimension();
        if (NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerSetSpawnEvent(
                ((CraftPlayer) event.getPlayer()).getHandle(), level)).isCanceled()) event.setCancelled(true);
    }

    @EventHandler public void on(PlayerPostRespawnEvent event) {
        screens.startsAnew(((CraftPlayer) event.getPlayer()).getHandle());
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(((CraftPlayer) event.getPlayer()).getHandle()));
    }

    @EventHandler(priority = EventPriority.MONITOR) public void on(PlayerExpChangeEvent event) {
        NeoForge.EVENT_BUS.post(new PlayerXpEvent.XpChange(((CraftPlayer) event.getPlayer()).getHandle(), event.getAmount()));
    }

    @EventHandler public void on(PlayerTrackEntityEvent event) {
        if (!(event.getEntity() instanceof Player seen)) return;
        NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(((CraftPlayer) event.getPlayer()).getHandle(), ((CraftPlayer) seen).getHandle()));
    }

    @EventHandler public void on(PlayerUntrackEntityEvent event) {
        if (!(event.getEntity() instanceof Player seen)) return;
        var player = ((CraftPlayer) event.getPlayer()).getHandle();
        screens.lostSight(player, ((CraftPlayer) seen).getHandle());
        NeoForge.EVENT_BUS.post(new PlayerEvent.StopTracking(player, ((CraftPlayer) seen).getHandle()));
    }

    // ---- what players do ----

    /** The only statistic the mod looks at. Paper asks before it counts, as NeoForge does. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void on(PlayerStatisticIncrementEvent event) {
        if (event.getStatistic() != Statistic.CRAFT_ITEM || event.getMaterial() == null) return;
        NeoForge.EVENT_BUS.post(new StatAwardEvent(((CraftPlayer) event.getPlayer()).getHandle(),
                Stats.ITEM_CRAFTED.get(CraftMagicNumbers.getItem(event.getMaterial())), event.getNewValue()));
    }

    /** Comes once for each thing on the hook. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void on(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH || event.getCaught() == null
                || !(((CraftEntity) event.getCaught()).getHandle() instanceof ItemEntity caught)) return;
        NeoForge.EVENT_BUS.post(new ItemFishedEvent(((CraftPlayer) event.getPlayer()).getHandle(), List.of(caught.getItem())));
    }

    /** Before the game asks whether there is room, so coins go into the wallet of a player with full bags. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void on(PlayerAttemptPickupItemEvent event) {
        var touched = new ItemEntityPickupEvent.Pre(((CraftPlayer) event.getPlayer()).getHandle(),
                (ItemEntity) ((CraftEntity) event.getItem()).getHandle());
        if (NeoForge.EVENT_BUS.post(touched).canPickup() == TriState.FALSE) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void on(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        ItemEntity item = (ItemEntity) ((CraftEntity) event.getItem()).getHandle();
        // While Paper asks, the item is as large as what the player takes.
        NeoForge.EVENT_BUS.post(new ItemEntityPickupEvent.Post(((CraftPlayer) player).getHandle(), item,
                item.getItem().copy(), ItemStack.EMPTY));
    }

    @EventHandler(priority = EventPriority.HIGHEST) public void on(org.bukkit.event.player.PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null
                || event.useInteractedBlock() == Event.Result.DENY) return;
        var click = NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(((CraftPlayer) event.getPlayer()).getHandle(),
                event.getHand() == EquipmentSlot.HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND,
                ((CraftBlock) event.getClickedBlock()).getPosition()));
        if (click.isCanceled()) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void on(BlockPlaceEvent event) {
        var block = (CraftBlock) event.getBlockPlaced();
        if (NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(((CraftWorld) block.getWorld()).getHandle(), block.getPosition(),
                ((CraftPlayer) event.getPlayer()).getHandle())).isCanceled()) event.setCancelled(true);
    }

    @EventHandler public void on(PrepareResultEvent event) { event.setResult(UpgradeBonus.renewed(event.getResult())); }

    // ---- entities ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void on(EntityPortalEvent event) { travel(event); }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void on(EntityTeleportEvent event) { travel(event); }

    private static void travel(EntityTeleportEvent event) {
        Location to = event.getTo();
        if (to == null || to.getWorld() == null || to.getWorld().equals(event.getFrom().getWorld())) return;
        var travel = NeoForge.EVENT_BUS.post(new EntityTravelToDimensionEvent(
                ((CraftEntity) event.getEntity()).getHandle(), ((CraftWorld) to.getWorld()).getHandle().dimension()));
        if (travel.isCanceled()) event.setCancelled(true);
    }

    @EventHandler public void on(EntityRemoveFromWorldEvent event) {
        var entity = ((CraftEntity) event.getEntity()).getHandle();
        if (entity instanceof NpcBody || entity instanceof Creeper) NeoForge.EVENT_BUS.post(new EntityLeaveLevelEvent(entity, entity.level()));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void on(EntityDamageEvent event) {
        if (!(((CraftEntity) event.getEntity()).getHandle() instanceof LivingEntity hurt)) return;
        var source = ((CraftDamageSource) event.getDamageSource()).getHandle();
        float blow = (float) event.getDamage();
        var incoming = NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(hurt, source, blow));
        if (incoming.isCanceled()) {
            event.setCancelled(true);
            return;
        }
        if (incoming.getAmount() != blow) event.setDamage(incoming.getAmount());
        float before = (float) event.getFinalDamage();
        float after = NeoForge.EVENT_BUS.post(new LivingDamageEvent.Pre(hurt, source, before)).getNewDamage();
        // Armor takes its share of what is set here, so ask for as much more.
        if (after != before && before > 0) event.setDamage(event.getDamage() * after / before);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void after(EntityDamageEvent event) {
        if (!(((CraftEntity) event.getEntity()).getHandle() instanceof LivingEntity hurt)) return;
        NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(hurt,
                ((CraftDamageSource) event.getDamageSource()).getHandle(), (float) event.getFinalDamage()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void on(PotionSplashEvent event) {
        var potion = ((CraftEntity) event.getEntity()).getHandle();
        NeoForge.EVENT_BUS.post(new ProjectileImpactEvent((Projectile) potion));
        for (var reached : event.getAffectedEntities()) {
            tellEffects(reached, event.getPotion().getEffects(), potion);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void on(AreaEffectCloudApplyEvent event) {
        var cloud = event.getEntity();
        var effects = new ArrayList<>(cloud.getCustomEffects());
        if (cloud.getBasePotionType() != null) effects.addAll(cloud.getBasePotionType().getPotionEffects());
        for (var reached : event.getAffectedEntities()) tellEffects(reached, effects, ((CraftEntity) cloud).getHandle());
    }

    private static void tellEffects(org.bukkit.entity.LivingEntity reached, Collection<PotionEffect> effects, Entity source) {
        var entity = ((CraftLivingEntity) reached).getHandle();
        for (var effect : effects) {
            NeoForge.EVENT_BUS.post(new MobEffectEvent.Added(entity, CraftPotionUtil.fromBukkit(effect), source));
        }
    }

    @EventHandler(ignoreCancelled = true) public void on(PlayerInteractEntityEvent event) {
        var click = NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(
                ((CraftPlayer) event.getPlayer()).getHandle(),
                event.getHand() == EquipmentSlot.HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND,
                ((CraftEntity) event.getRightClicked()).getHandle()));
        if (click.isCanceled()) event.setCancelled(true);
    }

    /** Nobody is beaten for good in a dungeon, and no other plugin should see a death that is none. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true) public void inDungeon(PlayerDeathEvent event) {
        var player = ((CraftPlayer) event.getEntity()).getHandle();
        told = DungeonLand.isDungeon(player.level()) ? player : null;
        if (told == null) return;
        if (NeoForge.EVENT_BUS.post(new LivingDeathEvent(player, ((CraftDamageSource) event.getDamageSource()).getHandle())).isCanceled()) {
            event.setCancelled(true);
        }
    }

    /** As a drop, so that plugins which keep the things of the dead in a grave keep the coins too. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true) public void drops(PlayerDeathEvent event) {
        if (event.getKeepInventory()) return;
        List<ItemEntity> added = new ArrayList<>();
        NeoForge.EVENT_BUS.post(new LivingDropsEvent(((CraftPlayer) event.getEntity()).getHandle(), added));
        for (ItemEntity drop : added) event.getDrops().add(CraftItemStack.asBukkitCopy(drop.getItem()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void on(EntityDeathEvent event) {
        var dead = (LivingEntity) ((CraftEntity) event.getEntity()).getHandle();
        if (dead == told) {
            told = null;
            return;
        }
        NeoForge.EVENT_BUS.post(new LivingDeathEvent(dead, ((CraftDamageSource) event.getDamageSource()).getHandle()));
    }
}
