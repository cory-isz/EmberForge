package admingui.panel.extras;

import admingui.panel.rtp.RtpCommand;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class ExtraCommands implements CommandExecutor {
   private final CombinedPlugin plugin;
   private final LocationsStore store;

   public ExtraCommands(CombinedPlugin var1, LocationsStore var2) {
      this.plugin = var1;
      this.store = var2;
   }

   public void register() {
      this.bindAll();
      JavaPlugin var2 = CombinedPlugin.hostPlugin();
      if (var2 != null) {
         Bukkit.getScheduler().runTaskLater(var2, this::bindAll, 5L);
         Bukkit.getScheduler().runTaskLater(var2, this::bindAll, 40L);
      }
   }

   private void bindAll() {
      for (String var2 : List.of("lobby", "setlobby")) {
         try {
            PluginCommand var3 = this.plugin.getCommand(var2);
            if (var3 != null) {
               var3.setExecutor(this);
            }
         } catch (Throwable var4) {
            this.plugin.getLogger().warning("Bind /" + var2 + ": " + var4.getMessage());
         }
      }
   }

   public LocationsStore store() {
      return this.store;
   }

   @Override
   public boolean onCommand(CommandSender var1, Command var2, String var3, String[] var4) {
      String var5 = var2.getName().toLowerCase(Locale.ROOT);
      if (var1 instanceof Player var6) {
         try {
            return switch (var5) {
               case "lobby" -> this.lobby(var6);
               case "setlobby" -> this.setLobby(var6);
               default -> false;
            };
         } catch (Throwable var9) {
            this.plugin.getLogger().warning("Command /" + var5 + " error: " + var9);
            var6.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cCommand error. Check console."));
            return true;
         }
      } else {
         var1.sendMessage("Players only.");
         return true;
      }
   }

   private boolean lobby(Player var1) {
      Location var2 = this.store.getLobby();
      if (var2 == null) {
         var2 = var1.getWorld().getSpawnLocation();
         var1.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&eNo lobby set — world spawn. Staff: &f/setlobby"));
      } else {
         var1.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&aTeleporting to lobby..."));
      }

      var1.teleport(var2);
      return true;
   }

   private boolean setLobby(Player var1) {
      if (!var1.isOp() && !var1.hasPermission("adminpanel.setlobby") && !var1.hasPermission("adminpanel.admin")) {
         var1.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cNo permission."));
         return true;
      } else {
         this.store.setLobby(var1.getLocation());
         var1.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&aLobby set."));
         return true;
      }
   }

   public boolean rtpGui(Player var1) {
      RtpCommand.openMenu(var1);
      return true;
   }
}
