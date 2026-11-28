package admingui.panel.extras;

import java.io.File;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public class CombinedPlugin {
   private static CombinedPlugin inst;
   private static JavaPlugin host;
   private AuthManager auth;
   private NameColorManager nameColors;
   private RankManager ranks;
   private DataStore data;
   private LocationsStore locations;
   private ExtraCommands extras;

   public static void bind(JavaPlugin var0) {
      host = var0;
      if (inst == null) {
         inst = new CombinedPlugin();
      }
   }

   public void wire(AuthManager var1, NameColorManager var2, RankManager var3, DataStore var4, LocationsStore var5, ExtraCommands var6) {
      this.auth = var1;
      this.nameColors = var2;
      this.ranks = var3;
      this.data = var4;
      this.locations = var5;
      this.extras = var6;
      inst = this;
   }

   public static CombinedPlugin getExtras() {
      if (inst == null) {
         inst = new CombinedPlugin();
      }

      return inst;
   }

   public static JavaPlugin hostPlugin() {
      return host;
   }

   public AuthManager auth() {
      return this.auth;
   }

   public NameColorManager nameColors() {
      return this.nameColors;
   }

   public RankManager ranks() {
      return this.ranks;
   }

   public DataStore data() {
      return this.data;
   }

   public LocationsStore locations() {
      return this.locations;
   }

   public ExtraCommands extras() {
      return this.extras;
   }

   public String prefix() {
      try {
         return color(this.getConfig().getString("extras-prefix", "&8[&bAdmin GUI Panel&8] &r"));
      } catch (Throwable var2) {
         return color("&8[&bAdmin GUI Panel&8] &r");
      }
   }

   public static String color(String var0) {
      return var0 == null ? "" : var0.replace('&', '§');
   }

   public FileConfiguration getConfig() {
      return host.getConfig();
   }

   public File getDataFolder() {
      return host.getDataFolder();
   }

   public Logger getLogger() {
      return host.getLogger();
   }

   public PluginCommand getCommand(String var1) {
      return host.getCommand(var1);
   }

   public Server getServer() {
      return host.getServer();
   }

   public boolean isEnabled() {
      return host != null && host.isEnabled();
   }

   public boolean onCommand(CommandSender var1, Command var2, String var3, String[] var4) {
      String var5 = var2.getName().toLowerCase();
      if (this.extras == null
         || !var5.equals("lobby")
            && !var5.equals("setlobby")
            && !var5.equals("kit")
            && !var5.equals("kits")) {
         if (this.auth != null) {
            return switch (var5) {
               case "login" -> this.auth.handleLogin(var1, var4);
               case "register" -> this.auth.handleRegister(var1, var4);
               case "logout" -> this.auth.handleLogout(var1);
               case "changepassword" -> this.auth.handleChangePassword(var1, var4);
               default -> false;
            };
         } else {
            return false;
         }
      } else {
         return this.extras.onCommand(var1, var2, var3, var4);
      }
   }
}
