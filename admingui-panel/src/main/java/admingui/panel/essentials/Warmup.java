package admingui.panel.essentials;

import admingui.panel.extras.Teleports;
import admingui.panel.text.Messages;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * The countdown before /home, /spawn and /back teleport. Moving to another block or taking damage cancels it
 * (both configurable under {@code essentials:}); {@code adminpanel.essentials.warmup.bypass} skips it.
 */
public final class Warmup implements Listener {
   private record Pending(BukkitTask task, Location start) {
   }

   private final JavaPlugin plugin;
   private final Map<UUID, Pending> pending = new HashMap<>();

   public Warmup(JavaPlugin plugin) {
      this.plugin = plugin;
   }

   private int seconds() {
      return Math.max(0, this.plugin.getConfig().getInt("essentials.warmup-seconds", 3));
   }

   /**
    * Teleports {@code player} to {@code target} after the warmup and then sends {@code doneKey} with
    * {@code place} filled in. Starting a new warmup replaces the old one.
    */
   public void teleport(Player player, Location target, String place, String doneKey) {
      this.teleport(player, target, place, doneKey, null);
   }

   /** As above; {@code onDone} (may be null) runs only if the teleport went through. */
   public void teleport(Player player, Location target, String place, String doneKey, Runnable onDone) {
      this.cancel(player.getUniqueId());
      int seconds = this.seconds();
      if (seconds <= 0 || player.hasPermission("adminpanel.essentials.warmup.bypass")) {
         go(player, target, place, doneKey, onDone);
         return;
      }
      Messages.send(player, "essentials.warmup", "place", place, "time", String.valueOf(seconds));
      UUID id = player.getUniqueId();
      BukkitTask task = Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
         this.pending.remove(id);
         if (player.isOnline()) {
            go(player, target, place, doneKey, onDone);
         }
      }, seconds * 20L);
      this.pending.put(id, new Pending(task, player.getLocation()));
   }

   private static void go(Player player, Location target, String place, String doneKey, Runnable onDone) {
      Teleports.async(player, target).thenAccept(ok -> {
         if (ok) {
            Messages.send(player, doneKey, "place", place);
            if (onDone != null) {
               onDone.run();
            }
         }
      });
   }

   public boolean waiting(Player player) {
      return this.pending.containsKey(player.getUniqueId());
   }

   private boolean cancel(UUID id) {
      Pending old = this.pending.remove(id);
      if (old == null) {
         return false;
      }
      old.task().cancel();
      return true;
   }

   public void shutdown() {
      this.pending.values().forEach(p -> p.task().cancel());
      this.pending.clear();
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onMove(PlayerMoveEvent event) {
      Pending waiting = this.pending.get(event.getPlayer().getUniqueId());
      if (waiting == null || !this.plugin.getConfig().getBoolean("essentials.cancel-warmup-on-move", true)) {
         return;
      }
      Location to = event.getTo();
      Location from = waiting.start();
      if (to.getWorld() != from.getWorld() || to.getBlockX() != from.getBlockX() || to.getBlockY() != from.getBlockY()
         || to.getBlockZ() != from.getBlockZ()) {
         this.cancel(event.getPlayer().getUniqueId());
         Messages.send(event.getPlayer(), "essentials.warmup-moved");
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onDamage(EntityDamageEvent event) {
      if (event.getEntity() instanceof Player player && this.pending.containsKey(player.getUniqueId())
         && this.plugin.getConfig().getBoolean("essentials.cancel-warmup-on-damage", true)) {
         this.cancel(player.getUniqueId());
         Messages.send(player, "essentials.warmup-damaged");
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent event) {
      this.cancel(event.getPlayer().getUniqueId());
   }
}
