package admingui.panel.suite;

import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class ModService implements Listener {
   private final JavaPlugin plugin;
   private final SuiteData data;
   private final StaffService staff;
   private final JailService jail;

   public ModService(JavaPlugin var1, SuiteData var2, StaffService var3, JailService var4) {
      this.plugin = var1;
      this.data = var2;
      this.staff = var3;
      this.jail = var4;
   }

   public void kick(Player var1, Player var2, String var3) {
      if (!var1.isOp() && !var1.hasPermission("adminpanel.kick") && !admingui.panel.admin.Tools.can(var1, "kick")) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&cNo permission."));
      } else if (admingui.panel.admin.Tools.exempt(var1, var2)) {
         admingui.panel.admin.Tools.error(var1, var2.getName() + " can't be kicked.");
      } else {
         String var4 = var3 != null && !var3.isEmpty() ? var3 : "Kicked by staff";
         this.data.addHistory(var2.getName(), "KICK: " + var4 + " by " + var1.getName());
         var2.kick(admingui.panel.text.Messages.get("tools.kick-screen", "reason", var4));
         var1.sendMessage(StaffService.prefix() + StaffService.color("&aKicked &f" + var2.getName()));
      }
   }

   public void clearInv(Player var1, Player var2) {
      if (!var1.isOp() && !var1.hasPermission("adminpanel.clear") && var1 != var2) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&cNo permission."));
      } else {
         var2.getInventory().clear();
         var2.getInventory().setArmorContents(null);
         var2.getInventory().setItemInOffHand(null);
         this.data.addHistory(var2.getName(), "CLEAR by " + var1.getName());
         var1.sendMessage(StaffService.prefix() + StaffService.color("&aCleared inventory of &f" + var2.getName()));
         if (var1 != var2) {
            var2.sendMessage(StaffService.prefix() + StaffService.color("&cYour inventory was cleared."));
         }
      }
   }

   public void clearOffline(Player var1, String var2) {
      OfflinePlayer var3 = Bukkit.getOfflinePlayer(var2);
      if (var3.getUniqueId() == null) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&cUnknown player."));
      } else {
         this.data.queueClear(var3.getUniqueId());
         this.data.addHistory(var2, "CLEAR-QUEUED by " + var1.getName());
         var1.sendMessage(StaffService.prefix() + StaffService.color("&aClear queued for &f" + var2 + " &7(on next join)"));
      }
   }

   public void showHistory(Player var1, String var2) {
      List var3 = this.data.history(var2);
      var1.sendMessage(StaffService.prefix() + StaffService.color("&eHistory for &f" + var2 + "&e:"));
      if (var3.isEmpty()) {
         var1.sendMessage(StaffService.color("&7None."));
      } else {
         for (int var4 = 0; var4 < Math.min(15, var3.size()); var4++) {
            String var5 = (String)var3.get(var4);
            String[] var6 = var5.split("\\|", 2);
            var1.sendMessage(StaffService.color("&8- &f" + (var6.length > 1 ? var6[1] : var5)));
         }
      }
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent var1) {
      if (this.data.consumeClear(var1.getPlayer().getUniqueId())) {
         var1.getPlayer().getInventory().clear();
         var1.getPlayer().getInventory().setArmorContents(null);
         var1.getPlayer().sendMessage(StaffService.prefix() + StaffService.color("&cYour inventory was cleared by staff."));
      }
   }
}
