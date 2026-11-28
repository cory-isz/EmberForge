package admingui.panel.rtp;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Cancels countdowns on move/damage and keeps players safe for a few seconds after landing. */
public final class RtpListener implements Listener {
   private final RtpService rtp;

   public RtpListener(RtpService rtp) {
      this.rtp = rtp;
   }

   @EventHandler(ignoreCancelled = true)
   public void onMove(PlayerMoveEvent event) {
      if (!this.rtp.settings().cancelOnMove) {
         return;
      }
      RtpService.Countdown countdown = this.rtp.countdownOf(event.getPlayer().getUniqueId());
      if (countdown == null) {
         return;
      }
      Location start = countdown.group.get(event.getPlayer().getUniqueId());
      Location to = event.getTo();
      if (start != null && (to.getWorld() != start.getWorld() || to.getBlockX() != start.getBlockX() || to.getBlockY() != start.getBlockY() || to.getBlockZ() != start.getBlockZ())) {
         this.rtp.cancel(event.getPlayer().getUniqueId(), "rtp.cancelled-move");
      }
   }

   @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
   public void onDamage(EntityDamageEvent event) {
      if (!(event.getEntity() instanceof Player player)) {
         return;
      }
      if (this.rtp.invulnerable(player.getUniqueId())) {
         event.setCancelled(true);
         return;
      }
      if (this.rtp.settings().cancelOnDamage && this.rtp.countdownOf(player.getUniqueId()) != null) {
         this.rtp.cancel(player.getUniqueId(), "rtp.cancelled-damage");
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent event) {
      this.rtp.forget(event.getPlayer().getUniqueId());
   }
}
