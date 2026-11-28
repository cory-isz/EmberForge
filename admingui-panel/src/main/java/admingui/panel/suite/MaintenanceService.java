package admingui.panel.suite;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerLoginEvent.Result;
import org.bukkit.plugin.java.JavaPlugin;

public class MaintenanceService implements Listener {
   private final JavaPlugin plugin;
   private final SuiteData data;
   private boolean enabled;

   public MaintenanceService(JavaPlugin var1, SuiteData var2) {
      this.plugin = var1;
      this.data = var2;
      this.enabled = var2.yaml().getBoolean("maintenance.enabled", false);
   }

   public boolean isEnabled() {
      return this.enabled;
   }

   public void setEnabled(boolean var1) {
      this.enabled = var1;
      this.data.yaml().set("maintenance.enabled", var1);
      this.data.save();
      Bukkit.broadcastMessage(StaffService.color("&8[&cMaintenance&8] &f" + (var1 ? "ON — only staff can join." : "OFF")));
   }

   @EventHandler
   public void onLogin(PlayerLoginEvent var1) {
      if (this.enabled) {
         Player var2 = var1.getPlayer();
         if (!var2.isOp()
            && !var2.hasPermission("adminpanel.staff")
            && !var2.hasPermission("adminpanel.admin")
            && !var2.hasPermission("adminpanel.maintenance.bypass")) {
            var1.disallow(Result.KICK_OTHER, StaffService.color("&cServer is in maintenance mode.\n&7Please try again later."));
         }
      }
   }
}
