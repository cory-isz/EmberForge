package emberforge.endReset;

import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

public class EndListener implements Listener {
    private final EndReset plugin;

    public EndListener(EndReset plugin) {
        this.plugin = plugin;
    }

    private boolean blocked(Player player, Location to) {
        return this.plugin.isEndLocked()
            && to != null
            && to.getWorld() != null
            && to.getWorld().getEnvironment() == Environment.THE_END
            && player.getWorld().getEnvironment() != Environment.THE_END
            && !player.hasPermission("endreset.bypass");
    }

    private void deny(Player player) {
        player.sendMessage(EndReset.color(this.plugin.getConfig().getString("locked-message", "&cThe End is locked right now.")));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        if (this.blocked(event.getPlayer(), event.getTo())) {
            event.setCancelled(true);
            this.deny(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (this.blocked(event.getPlayer(), event.getTo())) {
            event.setCancelled(true);
            this.deny(event.getPlayer());
        }
    }

    @EventHandler
    public void onChangedWorld(PlayerChangedWorldEvent event) {
        this.kickOutIfLocked(event.getPlayer());
    }

    public void kickOutIfLocked(Player player) {
        if (this.plugin.isEndLocked() && player.getWorld().getEnvironment() == Environment.THE_END && !player.hasPermission("endreset.bypass")) {
            Location dest = player.getRespawnLocation();
            if (dest == null || dest.getWorld().getEnvironment() == Environment.THE_END) {
                dest = ((World)Bukkit.getWorlds().get(0)).getSpawnLocation();
            }

            Location finalDest = dest;
            Bukkit.getScheduler().runTask(this.plugin, () -> {
                player.teleport(finalDest, TeleportCause.PLUGIN);
                this.deny(player);
            });
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        this.kickOutIfLocked(player);
        if (this.plugin.isHuntActive() && !this.plugin.wasChecked(player.getUniqueId())) {
            Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
                if (player.isOnline()) {
                    List<String> found = EggScanner.scanPlayer(player, true);
                    this.plugin.markChecked(player.getUniqueId());

                    for (String line : found) {
                        this.plugin.alert("&cConfiscated &f" + line);
                    }
                }
            }, 20L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getItem().getItemStack().getType() == Material.DRAGON_EGG && event.getEntity() instanceof Player player) {
            this.plugin.alert("&e" + player.getName() + " &fpicked up a dragon egg at &7" + EggScanner.loc(event.getItem().getLocation()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (event.getBlockPlaced().getType() == Material.DRAGON_EGG) {
            this.plugin.alert("&e" + event.getPlayer().getName() + " &fplaced a dragon egg at &7" + EggScanner.loc(event.getBlockPlaced().getLocation()));
        }
    }
}
