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

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@code /spawn} and {@code /setspawn}. New players start at spawn and players without a bed or respawn anchor
 * respawn there (both configurable under {@code spawn:}).
 */
public final class SpawnService implements Listener {
   private final JavaPlugin plugin;
   private final EssentialsData data;
   private final Warmup warmup;
   /** When each player can use /spawn again (epoch millis). Starts after a teleport that went through. */
   private final Map<UUID, Long> readyAt = new ConcurrentHashMap<>();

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

   /** Sends {@code player} to spawn after the warmup, unless they're on cooldown. */
   public void teleport(Player player) {
      Location spawn = this.spawn();
      if (spawn == null) {
         Messages.send(player, "spawn.not-set");
         return;
      }
      long left = this.cooldownLeft(player);
      if (left > 0) {
         Messages.send(player, "spawn.cooldown", "time", String.valueOf(left));
         return;
      }
      UUID id = player.getUniqueId();
      this.warmup.teleport(player, spawn, "spawn", "spawn.teleported", () -> {
         long seconds = this.cooldownSeconds();
         if (seconds > 0 && !player.hasPermission("adminpanel.spawn.bypass.cooldown")) {
            this.readyAt.put(id, System.currentTimeMillis() + seconds * 1000L);
         }
      });
   }

   /** Seconds left before {@code player} can use /spawn again, or 0. */
   public long cooldownLeft(Player player) {
      if (player.hasPermission("adminpanel.spawn.bypass.cooldown")) {
         return 0;
      }
      Long until = this.readyAt.get(player.getUniqueId());
      if (until == null) {
         return 0;
      }
      long ms = until - System.currentTimeMillis();
      if (ms <= 0) {
         this.readyAt.remove(player.getUniqueId());
         return 0;
      }
      return (ms + 999) / 1000;
   }

   private long cooldownSeconds() {
      return Math.max(0, this.plugin.getConfig().getLong("spawn.cooldown-seconds", 60));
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
