package emberforge.endReset;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.boss.DragonBattle;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.util.Vector;

public class EndListener implements Listener {
    private final EndReset plugin;
    private final Map<UUID, Long> lastLockMessage = new HashMap<>();
    private final Map<UUID, Long> lastReservedMessage = new HashMap<>();

    public EndListener(EndReset plugin) {
        this.plugin = plugin;
    }

    // ================= End lock =================

    private boolean blocked(Player player, Location to) {
        return to != null && to.getWorld() != null
            && to.getWorld().getEnvironment() == Environment.THE_END
            && player.getWorld().getEnvironment() != Environment.THE_END
            && !plugin.mayEnter(player);
    }

    private void deny(Player player) {
        long now = System.currentTimeMillis();
        long cooldown = plugin.getConfig().getLong("lock.message-cooldown", 3) * 1000L;
        Long last = lastLockMessage.get(player.getUniqueId());
        if (last == null || now - last >= cooldown) {
            lastLockMessage.put(player.getUniqueId(), now);
            player.sendMessage(plugin.lockedMessage());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        Player player = event.getPlayer();
        if (blocked(player, event.getTo())) {
            event.setCancelled(true);
            deny(player);
            if (plugin.getConfig().getBoolean("lock.knockback", true)) {
                Vector back = player.getLocation().getDirection().setY(0);
                if (back.lengthSquared() < 0.01) {
                    back = new Vector(1, 0, 0);
                }
                player.setVelocity(back.normalize().multiply(-0.7).setY(0.6));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (blocked(event.getPlayer(), event.getTo())) {
            event.setCancelled(true);
            deny(event.getPlayer());
        }
    }

    @EventHandler
    public void onChangedWorld(PlayerChangedWorldEvent event) {
        kickOutIfLocked(event.getPlayer());
    }

    public void kickOutIfLocked(Player player) {
        if (player.getWorld().getEnvironment() == Environment.THE_END && !plugin.mayEnter(player)) {
            Location dest = player.getRespawnLocation();
            if (dest == null || dest.getWorld().getEnvironment() == Environment.THE_END) {
                dest = Bukkit.getWorlds().get(0).getSpawnLocation();
            }
            Location finalDest = dest;
            Bukkit.getScheduler().runTask(plugin, () -> {
                player.teleport(finalDest, TeleportCause.PLUGIN);
                player.sendMessage(plugin.lockedMessage());
            });
        }
    }

    // ================= join: lock + egg hunt =================

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        kickOutIfLocked(player);
        if (plugin.isHuntActive() && !plugin.wasChecked(player.getUniqueId())) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    List<EggScanner.Found> found = EggScanner.scanPlayer(player, true);
                    plugin.markChecked(player.getUniqueId());
                    for (EggScanner.Found f : found) {
                        plugin.alert("&cConfiscated &f" + f.text());
                    }
                    if (!found.isEmpty()) {
                        plugin.setLastHolder(player.getName());
                    }
                }
            }, 20L);
        }
    }

    // ================= dragon =================

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDragonDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof EnderDragon dragon)) {
            return;
        }
        Player killer = dragon.getKiller();
        if (plugin.getConfig().getBoolean("fight.announce-kill", true)) {
            Bukkit.broadcast(killer != null
                ? plugin.prefixed("dragon-killed", "player", killer.getName())
                : plugin.prefixed("dragon-killed-unknown"));
        }
        DragonBattle battle = dragon.getWorld().getEnderDragonBattle();
        boolean newEgg = battle != null && !battle.hasBeenPreviouslyKilled();
        plugin.log("Dragon killed by " + (killer != null ? killer.getName() : "unknown")
            + (newEgg ? " - a new egg will appear on the exit portal" : ""));
        if (newEgg && plugin.isHuntActive() && plugin.getConfig().getBoolean("egg.stop-hunt-on-new-egg", true)) {
            plugin.stopHunt();
            plugin.alert("&aA new dragon egg is being made, so the egg hunt (join check) was turned off automatically.");
        }
    }

    // ================= egg reservation =================

    /** True if a reservation exists and this player may not take the egg. */
    private boolean reservedAgainst(Player player) {
        UUID reserved = plugin.getReservedFor();
        return reserved != null && !reserved.equals(player.getUniqueId()) && !player.hasPermission("endreset.bypass");
    }

    private void tellReserved(Player player) {
        long now = System.currentTimeMillis();
        Long last = lastReservedMessage.get(player.getUniqueId());
        if (last == null || now - last > 2000) {
            lastReservedMessage.put(player.getUniqueId(), now);
            player.sendMessage(plugin.prefixed("egg-reserved", "player", plugin.reservedName()));
        }
    }

    /** Clicking the egg makes it teleport. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onEggClick(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block != null && block.getType() == Material.DRAGON_EGG
            && (event.getAction() == Action.LEFT_CLICK_BLOCK || event.getAction() == Action.RIGHT_CLICK_BLOCK)
            && reservedAgainst(event.getPlayer())) {
            event.setCancelled(true);
            tellReserved(event.getPlayer());
        }
    }

    /** Breaking the egg, or the block under it (the torch trick). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        boolean egg = block.getType() == Material.DRAGON_EGG || block.getRelative(BlockFace.UP).getType() == Material.DRAGON_EGG;
        if (egg && reservedAgainst(event.getPlayer())) {
            event.setCancelled(true);
            tellReserved(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonPush(BlockPistonExtendEvent event) {
        if (plugin.getReservedFor() != null && event.getBlocks().stream().anyMatch(b -> b.getType() == Material.DRAGON_EGG)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonPull(BlockPistonRetractEvent event) {
        if (plugin.getReservedFor() != null && event.getBlocks().stream().anyMatch(b -> b.getType() == Material.DRAGON_EGG)) {
            event.setCancelled(true);
        }
    }

    /** The egg starting to fall (it becomes a falling block). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEggFall(EntityChangeBlockEvent event) {
        if (plugin.getReservedFor() != null && event.getBlock().getType() == Material.DRAGON_EGG && event.getTo() == Material.AIR) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getItem().getItemStack().getType() != Material.DRAGON_EGG) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            if (plugin.getReservedFor() != null) {
                event.setCancelled(true); // foxes, allays, etc.
            }
            return;
        }
        if (reservedAgainst(player)) {
            event.setCancelled(true);
            tellReserved(player);
            return;
        }
        if (plugin.getReservedFor() != null && plugin.getReservedFor().equals(player.getUniqueId())) {
            plugin.setReservedFor(null);
            Bukkit.broadcast(plugin.prefixed("egg-claimed", "player", player.getName()));
        }
        plugin.setLastHolder(player.getName());
        plugin.alert("&e" + player.getName() + " &fpicked up a dragon egg at &7" + EggScanner.loc(event.getItem().getLocation()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopperPickup(InventoryPickupItemEvent event) {
        if (plugin.getReservedFor() != null && event.getItem().getItemStack().getType() == Material.DRAGON_EGG) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (event.getBlockPlaced().getType() == Material.DRAGON_EGG) {
            plugin.setLastHolder(event.getPlayer().getName());
            plugin.alert("&e" + event.getPlayer().getName() + " &fplaced a dragon egg at &7" + EggScanner.loc(event.getBlockPlaced().getLocation()));
        }
    }

    // ================= dropped egg protection =================

    private boolean protectedEgg(org.bukkit.entity.Entity entity) {
        return entity instanceof Item item && item.getItemStack().getType() == Material.DRAGON_EGG
            && plugin.getConfig().getBoolean("egg.protect-dropped", true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDespawn(ItemDespawnEvent event) {
        if (protectedEgg(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (protectedEgg(event.getEntity()) && event.getCause() != EntityDamageEvent.DamageCause.VOID) {
            event.setCancelled(true);
            if (event.getCause() == EntityDamageEvent.DamageCause.LAVA || event.getCause() == EntityDamageEvent.DamageCause.FIRE) {
                event.getEntity().setFireTicks(0);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCombust(EntityCombustEvent event) {
        if (protectedEgg(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    /** Finds the egg block sitting on the exit portal, if any. */
    static Block portalEgg(World end) {
        DragonBattle battle = end.getEnderDragonBattle();
        Location portal = battle == null ? null : battle.getEndPortalLocation();
        if (portal == null) {
            return null;
        }
        for (int y = portal.getBlockY(); y <= portal.getBlockY() + 12; y++) {
            Block b = end.getBlockAt(portal.getBlockX(), y, portal.getBlockZ());
            if (b.getType() == Material.DRAGON_EGG) {
                return b;
            }
        }
        return null;
    }
}
