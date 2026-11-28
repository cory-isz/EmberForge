package admingui.panel.extras;

import admingui.panel.rtp.RtpCommand;
import admingui.panel.suite.KitService;
import admingui.panel.suite.SuiteBootstrap;
import admingui.panel.text.Messages;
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
      for (String var2 : List.of("lobby", "setlobby", "kit", "kits")) {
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
               case "kit", "kits" -> this.kits(var6, var4);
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

   private boolean kits(Player var1, String[] var2) {
      KitService var3 = SuiteBootstrap.kits();
      if (var3 == null) {
         Messages.send(var1, "kits.not-ready");
         return true;
      }

      if (var2.length == 0) {
         var3.openGui(var1);
         return true;
      }

      String var4 = var2[0].toLowerCase(Locale.ROOT);
      if (var4.equals("create") || var4.equals("save")) {
         if (var2.length < 2) {
            Messages.send(var1, "kits.usage-create");
            return true;
         }
         long var5 = 60L;
         if (var2.length >= 3) {
            try {
               var5 = Long.parseLong(var2[2]);
            } catch (NumberFormatException var7) {
               Messages.send(var1, "kits.usage-create");
               return true;
            }
         }
         var3.create(var1, var2[1], var5, var2.length >= 4 ? var2[3] : "");
      } else if (var4.equals("delete") || var4.equals("remove")) {
         if (var2.length < 2) {
            Messages.send(var1, "kits.usage-delete");
            return true;
         }
         var3.delete(var1, var2[1]);
      } else {
         var3.claim(var1, var4);
      }
      return true;
   }

   public void claimKit(Player var1, String var2) {
      if (SuiteBootstrap.kits() != null) {
         SuiteBootstrap.kits().claim(var1, var2);
      }
   }

   public void openKitsGui(Player var1, boolean var2) {
      if (SuiteBootstrap.kits() != null) {
         SuiteBootstrap.kits().openGui(var1);
      }
   }

}
