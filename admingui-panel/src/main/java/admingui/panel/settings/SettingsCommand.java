package admingui.panel.settings;

import admingui.panel.text.Messages;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Starts player settings and handles {@code /settings}. */
public final class SettingsCommand implements CommandExecutor {
   private final PlayerSettings settings;

   private SettingsCommand(PlayerSettings settings) {
      this.settings = settings;
   }

   public static PlayerSettings start(JavaPlugin plugin) {
      PlayerSettings settings = new PlayerSettings(plugin);
      settings.start();
      int radius = Math.max(8, plugin.getConfig().getInt("settings.mob-spawn-radius", 64));
      Bukkit.getPluginManager().registerEvents(new SettingsListener(settings, radius), plugin);
      PluginCommand command = plugin.getCommand("settings");
      if (command != null) {
         command.setExecutor(new SettingsCommand(settings));
      }
      return settings;
   }

   @Override
   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      if (!(sender instanceof Player player)) {
         Messages.send(sender, "players-only");
      } else if (!player.hasPermission("adminpanel.settings")) {
         Messages.send(player, "no-permission");
      } else {
         new SettingsMenu(player, this.settings).open();
      }
      return true;
   }
}
