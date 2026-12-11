package admingui.panel.suite;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public final class SuiteBootstrap {
   private static boolean started;
   private static JavaPlugin host;
   private static SuiteData data;
   private static StaffService staff;
   private static WarpService warps;
   private static JailService jail;
   private static KitService kits;
   private static ModService mod;
   private static UtilityService util;
   private static BroadcastService broadcasts;
   private static RulesService rules;
   private static AntiStealService antiSteal;
   private static DiscordService discord;
   private static MaintenanceService maintenance;
   private static CaseService cases;
   private static LiveService live;

   private SuiteBootstrap() {
   }

   /** Called when the plugin is disabled, so the next enable starts the suite again. */
   public static void disabled() {
      started = false;
   }

   public static void enable(JavaPlugin var0) {
      if (!started) {
         started = true;
         host = var0;

         try {
            data = new SuiteData(var0);
            data.load();
            staff = new StaffService(var0, data);
            warps = new WarpService(var0, data);
            jail = new JailService(var0, data);
            kits = new KitService(var0, data);
            kits.migrateFrom(admingui.panel.extras.ExtrasBootstrap.locations());
            mod = new ModService(var0, data, staff, jail);
            util = new UtilityService(var0);
            broadcasts = new BroadcastService(var0, data);
            rules = new RulesService(var0, data);
            antiSteal = new AntiStealService(var0, data);
            discord = new DiscordService(var0, data);
            maintenance = new MaintenanceService(var0, data);
            cases = new CaseService(data);
            live = new LiveService(data);
            SuiteCommands var1 = new SuiteCommands(var0, staff, warps, jail, kits, mod, util, broadcasts, rules, antiSteal, discord, maintenance, cases, live);
            var1.register();
            Bukkit.getPluginManager().registerEvents(staff, var0);
            StaffModeLock.register(var0);
            Bukkit.getPluginManager().registerEvents(jail, var0);
            Bukkit.getPluginManager().registerEvents(mod, var0);
            Bukkit.getPluginManager().registerEvents(antiSteal, var0);
            Bukkit.getPluginManager().registerEvents(broadcasts, var0);
            Bukkit.getPluginManager().registerEvents(maintenance, var0);
            broadcasts.start();
            var0.getLogger()
               .info("Admin GUI Panel Suite: staff, warps, jail, kits, mod, utils, rules, broadcasts, antisteal, discord, maintenance, cases, live.");
         } catch (Throwable var2) {
            var0.getLogger().severe("Suite bootstrap failed: " + var2.getMessage());
            var2.printStackTrace();
         }
      }
   }

   public static JavaPlugin host() {
      return host;
   }

   public static SuiteData data() {
      return data;
   }

   public static StaffService staff() {
      return staff;
   }

   public static WarpService warps() {
      return warps;
   }

   public static JailService jail() {
      return jail;
   }

   public static KitService kits() {
      return kits;
   }

   public static MaintenanceService maintenance() {
      return maintenance;
   }
}
