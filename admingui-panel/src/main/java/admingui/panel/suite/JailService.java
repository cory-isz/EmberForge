package admingui.panel.suite;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class JailService implements Listener {
   private final JavaPlugin plugin;
   private final SuiteData data;

   public JailService(JavaPlugin var1, SuiteData var2) {
      this.plugin = var1;
      this.data = var2;
   }

   public void setJailLoc(Player var1) {
      if (!var1.isOp() && !var1.hasPermission("adminpanel.jail.admin")) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&cNo permission."));
      } else {
         this.data.setJail(var1.getLocation());
         var1.sendMessage(StaffService.prefix() + StaffService.color("&aJail location set."));
      }
   }

   public void jail(Player var1, Player var2, long var3, String var5) {
      if (!var1.isOp() && !var1.hasPermission("adminpanel.jail")) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&cNo permission."));
      } else {
         Location var6 = this.data.getJail();
         if (var6 == null) {
            var1.sendMessage(StaffService.prefix() + StaffService.color("&cSet jail first: &f/setjail"));
         } else {
            long var7 = var3 <= 0L ? -1L : System.currentTimeMillis() + var3 * 60000L;
            this.data.setJailed(var2.getUniqueId(), var7, var5 == null ? "Jailed" : var5);
            var2.teleport(var6);
            var2.sendMessage(StaffService.prefix() + StaffService.color("&cYou have been jailed: &f" + var5));
            var1.sendMessage(StaffService.prefix() + StaffService.color("&aJailed &f" + var2.getName()));
            this.data.addHistory(var2.getName(), "JAIL " + var3 + "m: " + var5 + " by " + var1.getName());
         }
      }
   }

   public void unjail(Player var1, Player var2) {
      this.data.unjail(var2.getUniqueId());
      var2.sendMessage(StaffService.prefix() + StaffService.color("&aYou have been unjailed."));
      if (var1 != null) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&aUnjailed &f" + var2.getName()));
      }

      this.data.addHistory(var2.getName(), "UNJAIL by " + (var1 == null ? "console" : var1.getName()));
   }

   @EventHandler
   public void onMove(PlayerMoveEvent var1) {
      if (this.data.isJailed(var1.getPlayer().getUniqueId())) {
         if (var1.getTo() != null && (var1.getFrom().getX() != var1.getTo().getX() || var1.getFrom().getZ() != var1.getTo().getZ())) {
            Location var2 = this.data.getJail();
            if (var2 != null) {
               var1.setTo(var2);
            } else {
               var1.setTo(var1.getFrom());
            }
         }
      }
   }

   @EventHandler
   public void onCmd(PlayerCommandPreprocessEvent var1) {
      if (this.data.isJailed(var1.getPlayer().getUniqueId())) {
         String var2 = var1.getMessage().substring(1).split(" ")[0].toLowerCase();
         if (!var2.equals("msg") && !var2.equals("tell") && !var2.equals("r") && !var2.equals("reply")) {
            var1.setCancelled(true);
            var1.getPlayer().sendMessage(StaffService.prefix() + StaffService.color("&cYou are jailed."));
         }
      }
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent var1) {
      if (this.data.isJailed(var1.getPlayer().getUniqueId())) {
         Location var2 = this.data.getJail();
         if (var2 != null) {
            Bukkit.getScheduler().runTaskLater(this.plugin, () -> var1.getPlayer().teleport(var2), 10L);
         }

         var1.getPlayer()
            .sendMessage(StaffService.prefix() + StaffService.color("&cYou are still jailed: &f" + this.data.jailReason(var1.getPlayer().getUniqueId())));
      }
   }
}
