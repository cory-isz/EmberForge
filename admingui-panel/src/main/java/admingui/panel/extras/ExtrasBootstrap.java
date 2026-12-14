package admingui.panel.extras;

import admingui.panel.gui.ChatPrompt;
import admingui.panel.gui.MenuListener;
import admingui.panel.gui.MenuRegistry;
import admingui.panel.hooks.PanelExpansion;
import admingui.panel.teams.TeamCommand;
import admingui.panel.teams.TeamListener;
import admingui.panel.teams.TeamManager;
import admingui.panel.rtp.RtpCommand;
import admingui.panel.rtp.RtpListener;
import admingui.panel.rtp.RtpService;
import admingui.panel.text.Messages;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.java.JavaPlugin;

public final class ExtrasBootstrap {
   private static boolean started;
   private static JavaPlugin host;
   private static AuthManager auth;
   private static NameColorManager nameColors;
   private static RankManager ranks;
   private static DataStore data;
   private static LocationsStore locations;
   private static ExtraCommands extras;

   private ExtrasBootstrap() {
   }

   /** Called when the plugin is disabled, so the next enable (a reload, or the next test) starts everything again. */
   public static void disabled() {
      started = false;
      try {
         admingui.panel.suite.SuiteBootstrap.disabled();
      } catch (Throwable ignored) {
         // suite not in this build
      }
   }

   public static void enable(JavaPlugin var0) {
      if (!started) {
         started = true;
         host = var0;

         try {
            CombinedPlugin.bind(var0);
            addMissingConfigSettings(var0);
            Messages.load(var0);
            MenuListener.register(var0);
            data = new DataStore(var0);
            data.load();
            locations = new LocationsStore(var0);
            locations.load();
            CombinedPlugin var12 = CombinedPlugin.getExtras();
            auth = new AuthManager(var12, data);
            nameColors = new NameColorManager(var12, data);
            ranks = new RankManager(var12, data);

            extras = new ExtraCommands(var12, locations);
            var12.wire(auth, nameColors, ranks, data, locations, extras);
            auth.registerCommands();
            extras.register();

            for (String var5 : new String[]{"admintools"}) {
               try {
                  PluginCommand var6 = var0.getCommand(var5);
                  if (var6 != null) {
                     var6.setExecutor((var0x, var1x, var2x, var3) -> {
                        if (var0x instanceof Player var4) {
                           // Open the admin panel directly. (This used to fall back to running /admintools, which is
                           // this same command, so any error looped until the server threw a StackOverflowError.)
                           try {
                              new admingui.panel.admin.AdminMenu(var4).open();
                           } catch (Throwable var7x) {
                              var0.getLogger().log(java.util.logging.Level.SEVERE, "The admin panel couldn't open for " + var4.getName(), var7x);
                              Messages.send(var4, "panel-failed", "error", var7x.getClass().getSimpleName());
                           }

                           return true;
                        } else {
                           var0x.sendMessage("Players only.");
                           return true;
                        }
                     });
                  }
               } catch (Throwable var9) {
               }
            }

            Bukkit.getPluginManager().registerEvents(auth, var0);
            Bukkit.getPluginManager().registerEvents(nameColors, var0);
            Bukkit.getPluginManager().registerEvents(new MainMenuInjector(var12), var0);
            Bukkit.getPluginManager().registerEvents(new ChatPrefixListener(var12), var0);

            try {
               Class var14 = Class.forName("admingui.panel.suite.SuiteBootstrap");
               var14.getMethod("enable", JavaPlugin.class).invoke(null, var0);
            } catch (Throwable var8) {
               var0.getLogger().warning("Suite not loaded: " + var8.getMessage());
            }

            MenuRegistry.load(var0);
            new CoreCommands(var0, var12).register();
            ChatPrompt.register(var0);
            startTeams(var0);
            startRtp(var0);
            Modules.start(var0);
            var0.getLogger().info("Admin GUI Panel extras online (lobby, rtp, kits, auth, colors, ranks).");
         } catch (Throwable var11) {
            Throwable var1 = var11;

            try {
               var0.getLogger().severe("Extras bootstrap failed: " + var1.getMessage());
            } catch (Throwable var7) {
            }

            var11.printStackTrace();
         }
      }
   }

   /**
    * Bukkit never adds new settings to an existing config.yml, so after an update the file would be missing
    * whole sections (teams, economy, auction...). Copy any missing ones in; values the owner set are untouched.
    */
   public static void addMissingConfigSettings(JavaPlugin var0) {
      try {
         org.bukkit.configuration.file.FileConfiguration var1 = var0.getConfig();
         org.bukkit.configuration.Configuration var2 = var1.getDefaults();
         if (var2 == null) {
            return;
         }
         boolean var3 = false;
         for (String var4 : var2.getKeys(true)) {
            if (!var2.isConfigurationSection(var4) && !var1.isSet(var4)) {
               var1.set(var4, var2.get(var4));
               var3 = true;
            }
         }
         if (var3) {
            var0.saveConfig();
            var0.getLogger().info("Added new settings to config.yml.");
         }
      } catch (Throwable var5) {
         var0.getLogger().warning("Could not add new settings to config.yml: " + var5.getMessage());
      }
   }

   private static void startRtp(JavaPlugin var0) {
      try {
         RtpService var1 = new RtpService(var0);
         var1.start();
         Bukkit.getPluginManager().registerEvents(new RtpListener(var1), var0);
         new RtpCommand(var1).register(var0);
      } catch (Throwable var2) {
         var0.getLogger().log(java.util.logging.Level.SEVERE, "RTP failed to start", var2);
      }
   }

   /** Team system, unless turned off with {@code teams.enabled: false}. */
   private static void startTeams(JavaPlugin var0) {
      if (!var0.getConfig().getBoolean("teams.enabled", true)) {
         return;
      }
      try {
         TeamManager var1 = new TeamManager(var0);
         var1.load();
         var1.start();
         Bukkit.getPluginManager().registerEvents(new TeamListener(var1), var0);
         new TeamCommand(var1).register(var0);
         if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            PanelExpansion.register(var0);
         }
      } catch (Throwable var2) {
         var0.getLogger().log(java.util.logging.Level.SEVERE, "Teams failed to start", var2);
      }
   }

   public static JavaPlugin host() {
      return host;
   }

   public static AuthManager auth() {
      return auth;
   }

   public static ExtraCommands extras() {
      return extras;
   }

   public static LocationsStore locations() {
      return locations;
   }
}
