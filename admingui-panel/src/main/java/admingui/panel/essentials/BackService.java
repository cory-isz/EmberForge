package admingui.panel.essentials;

import admingui.panel.text.Messages;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * {@code /back}: returns to where you were before your last teleport by command or plugin (homes, warps, spawn,
 * TPA, RTP...), or where you died ({@code back.on-death}, needs {@code adminpanel.back.ondeath}). Ender pearls,
 * portals and similar movement don't count. Using /back saves the spot you left, so it works both ways.
 */
public final class BackService implements Listener {
   /** Teleport causes that /back remembers (by name, so newer server versions can't break the list). */
   private static final Set<String> REMEMBERED = Set.of("COMMAND", "PLUGIN", "UNKNOWN");

   private final JavaPlugin plugin;
   private final Warmup warmup;
   private final Map<UUID, Location> last = new HashMap<>();

   public BackService(JavaPlugin plugin, Warmup warmup) {
      this.plugin = plugin;
      this.warmup = warmup;
   }

   public Location last(Player player) {
      return this.last.get(player.getUniqueId());
   }

   public void remember(Player player, Location location) {
      if (location != null && location.getWorld() != null) {
         this.last.put(player.getUniqueId(), location.clone());
      }
   }

   public void back(Player player) {
      Location target = this.last.get(player.getUniqueId());
      if (target == null || target.getWorld() == null) {
         Messages.send(player, "back.nowhere");
         return;
      }
      this.warmup.teleport(player, target, "your last location", "back.teleported");
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onTeleport(PlayerTeleportEvent event) {
      if (!REMEMBERED.contains(event.getCause().name()) || event.getTo() == null) {
         return;
      }
      Location from = event.getFrom();
      Location to = event.getTo();
      // tiny moves (a plugin nudging a player) aren't worth remembering
      if (from.getWorld() == to.getWorld() && from.distanceSquared(to) < 4.0) {
         return;
      }
      this.remember(event.getPlayer(), from);
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onDeath(PlayerDeathEvent event) {
      Player player = event.getEntity();
      if (this.plugin.getConfig().getBoolean("back.on-death", true) && player.hasPermission("adminpanel.back.ondeath")) {
         this.remember(player, player.getLocation());
      }
   }
}
