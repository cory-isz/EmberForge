package admingui.panel.essentials;

import admingui.panel.extras.Teleports;
import admingui.panel.text.Messages;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * {@code /spawn} and {@code /setspawn}. New players start at spawn and players without a bed or respawn anchor
 * respawn there (both configurable under {@code spawn:}).
 */
public final class SpawnService implements Listener {
   private final JavaPlugin plugin;
   private final EssentialsData data;
   private final Warmup warmup;

   public SpawnService(JavaPlugin plugin, EssentialsData data, Warmup warmup) {
      this.plugin = plugin;
      this.data = data;
      this.warmup = warmup;
   }

   /** The spawn set with /setspawn, or the first world's spawn point. */
   public Location spawn() {
      Location set = this.data.spawn();
      if (set != null) {
         return set;
      }
      World world = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
      return world == null ? null : world.getSpawnLocation().add(0.5, 0, 0.5);
   }

   public boolean isSet() {
      return this.data.spawn() != null;
   }

   public void setSpawn(Player player) {
      Location here = player.getLocation();
      this.data.setSpawn(here);
      if (this.plugin.getConfig().getBoolean("spawn.set-world-spawn", true)) {
         try {
            here.getWorld().setSpawnLocation(here);
         } catch (RuntimeException ignored) {
            // some servers refuse spawn points outside the world border; the /spawn point is still saved
         }
      }
      Messages.send(player, "spawn.set", "world", here.getWorld().getName(),
         "x", String.valueOf(here.getBlockX()), "y", String.valueOf(here.getBlockY()), "z", String.valueOf(here.getBlockZ()));
   }

   /** Sends {@code player} to spawn after the warmup. */
   public void teleport(Player player) {
      Location spawn = this.spawn();
      if (spawn == null) {
         Messages.send(player, "spawn.not-set");
         return;
      }
      this.warmup.teleport(player, spawn, "spawn", "spawn.teleported");
   }

   /** Sends {@code player} to spawn right away (staff sending someone else). */
   public boolean teleportNow(Player player) {
      Location spawn = this.spawn();
      if (spawn == null) {
         return false;
      }
      Teleports.async(player, spawn).thenAccept(ok -> {
         if (ok) {
            Messages.send(player, "spawn.teleported", "place", "spawn");
         }
      });
      return true;
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onJoin(PlayerJoinEvent event) {
      Player player = event.getPlayer();
      if (player.hasPlayedBefore() || !this.isSet() || !Features.enabled(Features.Module.SPAWN)
         || !this.plugin.getConfig().getBoolean("spawn.teleport-on-first-join", true)) {
         return;
      }
      // a tick later, so other join handlers (and the client) have settled
      Bukkit.getScheduler().runTask(this.plugin, () -> {
         if (player.isOnline()) {
            Location spawn = this.data.spawn();
            if (spawn != null) {
               Teleports.async(player, spawn);
            }
         }
      });
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onRespawn(PlayerRespawnEvent event) {
      if (event.isBedSpawn() || event.isAnchorSpawn() || !Features.enabled(Features.Module.SPAWN)
         || !this.plugin.getConfig().getBoolean("spawn.teleport-on-respawn", true)) {
         return;
      }
      Location spawn = this.data.spawn();
      if (spawn != null) {
         event.setRespawnLocation(spawn);
      }
   }
}
