package admingui.panel.suite;

import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class BroadcastService implements Listener {
   private final JavaPlugin plugin;
   private final SuiteData data;
   private int idx = 0;
   private int task = -1;
   private boolean joinMsg = true;

   public BroadcastService(JavaPlugin var1, SuiteData var2) {
      this.plugin = var1;
      this.data = var2;
   }

   public void start() {
      if (this.task != -1) {
         Bukkit.getScheduler().cancelTask(this.task);
      }

      if (this.data.broadcastsEnabled()) {
         int var1 = Math.max(30, this.data.broadcastInterval());
         this.task = Bukkit.getScheduler().scheduleSyncRepeatingTask(this.plugin, () -> {
            List var1x = this.data.broadcastMessages();
            if (var1x != null && !var1x.isEmpty()) {
               String var2 = (String)var1x.get(this.idx % var1x.size());
               this.idx++;
               Bukkit.broadcastMessage(StaffService.color("&8[&bBroadcast&8] &r" + var2));
            }
         }, var1 * 20L, var1 * 20L);
      }
   }

   public void broadcast(Player var1, String var2) {
      if (!var1.isOp() && !var1.hasPermission("adminpanel.broadcast")) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&cNo permission."));
      } else {
         Bukkit.broadcastMessage(StaffService.color("&8[&cBroadcast&8] &f" + var2));
      }
   }

   public void setJoinMsg(boolean var1) {
      this.joinMsg = var1;
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent var1) {
      if (!this.joinMsg) {
         var1.setJoinMessage(null);
      } else {
         var1.setJoinMessage(StaffService.color("&a+ &f" + var1.getPlayer().getName() + " &7joined."));
      }
   }
}
