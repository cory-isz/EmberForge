package admingui.panel.essentials;

import java.util.List;
import java.util.Locale;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Whole features that can be turned off in config.yml ({@code modules.<name>: false}) or from the admin panel.
 * A turned-off command is handed to another plugin with the same command (EssentialsX, LiteBans...) when one is
 * installed, otherwise the player is told the feature is off. See {@link FeatureGate}.
 */
public final class Features {
   public enum Module {
      HOMES("homes", "Homes", List.of("home", "homes", "sethome", "delhome")),
      SPAWN("spawn", "Spawn", List.of("spawn", "setspawn")),
      BACK("back", "/back", List.of("back")),
      WARPS("warps", "Warps", List.of("warp", "setwarp", "delwarp")),
      TPA("tpa", "Teleport requests", List.of("tpa", "tpahere", "tpaccept", "tpdeny", "tpacancel", "tpatoggle")),
      DAILY("daily", "Daily rewards", List.of("daily")),
      MODERATION("moderation", "Bans, mutes and kicks", List.of("ban", "unban", "tempban", "mute", "unmute", "tempmute", "kick", "history")),
      VANISH("vanish", "Vanish", List.of("vanish")),
      STAFFCHAT("staffchat", "Staff chat", List.of("staffchat")),
      ENDERCHEST("enderchest", "6-row ender chest", List.of());

      private final String key;
      private final String title;
      private final List<String> commands;

      Module(String key, String title, List<String> commands) {
         this.key = key;
         this.title = title;
         this.commands = commands;
      }

      public String key() {
         return this.key;
      }

      public String title() {
         return this.title;
      }

      /** The plugin.yml command names (not aliases) that belong to this feature. */
      public List<String> commands() {
         return this.commands;
      }

      /** The feature that owns plugin.yml command {@code name}, or null. */
      public static Module forCommand(String name) {
         String lower = name.toLowerCase(Locale.ROOT);
         for (Module module : values()) {
            if (module.commands.contains(lower)) {
               return module;
            }
         }
         return null;
      }
   }

   private static JavaPlugin plugin;

   private Features() {
   }

   public static void init(JavaPlugin owner) {
      plugin = owner;
   }

   /** True unless {@code modules.<name>} is false. Everything is on before the plugin has started. */
   public static boolean enabled(Module module) {
      return plugin == null || plugin.getConfig().getBoolean("modules." + module.key(), true);
   }

   /** Turns a feature on or off and saves config.yml. */
   public static void set(Module module, boolean on) {
      if (plugin == null) {
         return;
      }
      plugin.getConfig().set("modules." + module.key(), on);
      plugin.saveConfig();
   }
}
