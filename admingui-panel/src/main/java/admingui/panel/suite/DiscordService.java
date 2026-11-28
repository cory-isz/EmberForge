package admingui.panel.suite;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public class DiscordService {
   private final JavaPlugin plugin;
   private final SuiteData data;

   public DiscordService(JavaPlugin var1, SuiteData var2) {
      this.plugin = var1;
      this.data = var2;
   }

   public void showInvite(Player var1) {
      String var2 = this.data.discordInvite();
      if (var2 != null && !var2.isEmpty()) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&bDiscord: &f" + var2));
      } else {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&eDiscord invite not set. Staff: &f/discord set <url>"));
      }
   }

   public void setInvite(Player var1, String var2) {
      if (!var1.isOp() && !var1.hasPermission("adminpanel.discord.admin")) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&cNo permission."));
      } else {
         this.data.setDiscordInvite(var2);
         var1.sendMessage(StaffService.prefix() + StaffService.color("&aDiscord invite updated."));
      }
   }

   public void status(Player var1) {
      Plugin var2 = Bukkit.getPluginManager().getPlugin("DiscordSRV");
      var1.sendMessage(StaffService.prefix() + StaffService.color("&eDiscordSRV: &f" + (var2 != null && var2.isEnabled() ? "linked" : "not installed")));
      var1.sendMessage(StaffService.prefix() + StaffService.color("&eInvite: &f" + this.data.discordInvite()));
   }
}
