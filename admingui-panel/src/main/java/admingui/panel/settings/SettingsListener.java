package admingui.panel.settings;

import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.player.PlayerJoinEvent;

/** Applies personal weather/time on join and stops natural hostile spawns near players who turned them off. */
final class SettingsListener implements Listener {
   private final PlayerSettings settings;
   private final double radiusSquared;

   SettingsListener(PlayerSettings settings, int radius) {
      this.settings = settings;
      this.radiusSquared = (double)radius * radius;
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent event) {
      this.settings.apply(event.getPlayer());
   }

   // Only natural spawns of hostile mobs: spawners, eggs, breeding and plugin spawns are left alone.
   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onSpawn(CreatureSpawnEvent event) {
      if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL || !(event.getEntity() instanceof Enemy)
         || this.settings.noMobSpawns().isEmpty()) {
         return;
      }
      Location at = event.getLocation();
      for (UUID id : this.settings.noMobSpawns()) {
         Player player = Bukkit.getPlayer(id);
         if (player != null && player.getWorld() == at.getWorld() && player.getLocation().distanceSquared(at) <= this.radiusSquared
            && player.hasPermission("adminpanel.settings.mobspawn")) {
            event.setCancelled(true);
            return;
         }
      }
   }
}
