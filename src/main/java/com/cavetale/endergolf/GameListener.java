package com.cavetale.endergolf;

import com.cavetale.core.event.hud.PlayerHudEvent;
import com.cavetale.magicmap.event.MagicMapCursorEvent;
import io.papermc.paper.event.entity.EntityCollideWithEntityEvent;
import io.papermc.paper.event.entity.EntityIgniteEvent;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.GameEvent;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.entity.SulfurCube;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockShearEntityEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.GenericGameEvent;
import org.bukkit.inventory.EquipmentSlot;

@RequiredArgsConstructor
public final class GameListener implements Listener {
    private final EndergolfPlugin plugin;

    public void enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onPlayerChangedWorld(final PlayerChangedWorldEvent event) {
        final Game game = Game.in(event.getFrom());
        if (game != null) game.leaveBallCamera(event.getPlayer(), false);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onPlayerQuit(final PlayerQuitEvent event) {
        final Game game = Game.in(event.getPlayer().getWorld());
        if (game != null) game.leaveBallCamera(event.getPlayer(), true);
    }

    @EventHandler(ignoreCancelled = false, priority = EventPriority.LOWEST)
    private void onPlayerInteract(PlayerInteractEvent event) {
        final Game game = Game.in(event.getPlayer().getWorld());
        if (game != null) game.onPlayerInteract(event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onPlayerInteractEntity(final PlayerInteractEntityEvent event) {
        final Game game = Game.in(event.getPlayer().getWorld());
        if (game == null) return;
        if ((event.getHand() == EquipmentSlot.HAND && game.onClubRightClick(event.getPlayer())) || game.isGolfBall(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onPrePlayerAttackEntity(final PrePlayerAttackEntityEvent event) {
        final Game game = Game.in(event.getPlayer().getWorld());
        if (game == null) return;
        if (game.hitBall(event.getPlayer(), event.getAttacked()) || game.isGolfBall(event.getAttacked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    private void onEntityCollideWithEntity(final EntityCollideWithEntityEvent event) {
        for (Entity entity : event.getEntities()) {
            if (isGolfBall(entity)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    private void onEntityKnockback(final EntityKnockbackEvent event) {
        if (isGolfBall(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    private void onBounce(final GenericGameEvent event) {
        if (event.isAsynchronous() || event.getEvent() != GameEvent.BOUNCE || !(event.getEntity() instanceof SulfurCube ball)) return;
        final Game game = Game.in(event.getWorld());
        if (game != null) game.recordBounce(ball);
    }

    @EventHandler
    private void onEntityIgnite(final EntityIgniteEvent event) {
        if (isGolfBall(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler
    private void onBlockShearEntity(final BlockShearEntityEvent event) {
        if (isGolfBall(event.getEntity())) event.setCancelled(true);
    }

    private boolean isGolfBall(final Entity entity) {
        if (!(entity instanceof SulfurCube)) return false;
        final Game game = Game.in(entity.getWorld());
        return game != null && game.isGolfBall(entity);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.LOWEST)
    private void onEntityChangeBlock(final EntityChangeBlockEvent event) {
        if (event.getEntity() instanceof FallingBlock && event.getTo().isAir() && Game.in(event.getEntity().getWorld()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.LOWEST)
    private void onEntitySpawn(final EntitySpawnEvent event) {
        if (event.getEntity() instanceof FallingBlock && Game.in(event.getEntity().getWorld()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    private void onPlayerHud(PlayerHudEvent event) {
        final Game game = Game.in(event.getPlayer().getWorld());
        if (game == null) return;
        game.onPlayerHud(event);
    }

    @EventHandler
    private void onMagicMapCursor(MagicMapCursorEvent event) {
        final Game game = Game.in(event.getPlayer().getWorld());
        if (game == null) return;
        game.onMagicMapCursor(event);
    }

    @EventHandler
    private void onChunkLoad(ChunkLoadEvent event) {
        final Game game = Game.in(event.getWorld());
        if (game == null) return;
        game.scanChunk(event.getChunk());
    }

    @EventHandler
    private void onEntityDamage(EntityDamageEvent event) {
        if (isGolfBall(event.getEntity())) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getEntity() instanceof Player player)) return;
        final Game game = Game.in(event.getEntity().getWorld());
        if (game == null) return;
        event.setCancelled(true);
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID) {
            Bukkit.getScheduler().runTask(plugin, () -> game.teleport(player, game.getWorld().getSpawnLocation()));
        }
    }

    @EventHandler
    private void onEntityExhaustion(EntityExhaustionEvent event) {
        final Game game = Game.in(event.getEntity().getWorld());
        if (game == null) return;
        event.setCancelled(true);
    }

    @EventHandler
    private void onPlayerDropItem(PlayerDropItemEvent event) {
        if (event.getPlayer().isOp()) return;
        final Game game = Game.in(event.getPlayer().getWorld());
        if (game == null) return;
        event.setCancelled(true);
    }
}
