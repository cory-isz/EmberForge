package admingui.panel.admin;

import admingui.panel.text.Messages;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import java.util.Locale;

/** God mode (no damage, no hunger, mobs ignore you) and muted chat (including /msg and similar commands). */
final class AdminListener implements Listener {
   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onDamage(EntityDamageEvent event) {
      if (event.getEntity() instanceof Player player && Tools.god(player)) {
         event.setCancelled(true);
         player.setFireTicks(0);
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onHunger(FoodLevelChangeEvent event) {
      if (event.getEntity() instanceof Player player && Tools.god(player) && event.getFoodLevel() < player.getFoodLevel()) {
         event.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onTarget(EntityTargetLivingEntityEvent event) {
      if (event.getTarget() instanceof Player player && Tools.god(player)) {
         event.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
   public void onChat(AsyncChatEvent event) {
      Player player = event.getPlayer();
      if (Tools.muted(player.getUniqueId())) {
         event.setCancelled(true);
         long left = Tools.muteMinutesLeft(player.getUniqueId());
         Messages.send(player, left < 0 ? "tools.muted-forever" : "tools.muted", "minutes", String.valueOf(left));
      }
   }

   @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
   public void onMutedCommand(PlayerCommandPreprocessEvent event) {
      Player player = event.getPlayer();
      if (!Tools.muted(player.getUniqueId())) {
         return;
      }
      String label = event.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
      label = label.substring(label.indexOf(':') + 1);
      if (Tools.plugin() != null && Tools.plugin().getConfig().getStringList("moderation.muted-blocked-commands").contains(label)) {
         event.setCancelled(true);
         long left = Tools.muteMinutesLeft(player.getUniqueId());
         Messages.send(player, left < 0 ? "tools.muted-forever" : "tools.muted", "minutes", String.valueOf(left));
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent event) {
      Tools.forgetGod(event.getPlayer().getUniqueId());
   }
}
