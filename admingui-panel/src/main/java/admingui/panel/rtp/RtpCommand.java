package admingui.panel.rtp;

import admingui.panel.extras.FeatureManager;
import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** {@code /rtp}, {@code /rtp <destination>}, {@code /rtp team [destination]}, {@code /rtp player <name> [destination]}. */
public final class RtpCommand implements TabExecutor {
   private final RtpService rtp;

   public RtpCommand(RtpService rtp) {
      this.rtp = rtp;
   }

   public void register(JavaPlugin plugin) {
      PluginCommand command = plugin.getCommand("rtp");
      if (command != null) {
         command.setExecutor(this);
         command.setTabCompleter(this);
      }
   }

   /** Opens the menu (used by /rtp and other plugins' buttons). */
   public static void openMenu(Player player) {
      RtpService rtp = RtpService.get();
      if (rtp == null) {
         Messages.send(player, "rtp.not-ready");
         return;
      }
      if (FeatureManager.inCombat(player)) {
         Messages.send(player, "rtp.in-combat", "time", String.valueOf(FeatureManager.combatSecondsLeft(player)));
         return;
      }
      new RtpMenu(player, rtp).open();
   }

   @Override
   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      if (args.length >= 2 && args[0].equalsIgnoreCase("player")) {
         if (!sender.hasPermission("adminpanel.rtp.others")) {
            Messages.send(sender, "no-permission");
            return true;
         }
         Player target = Bukkit.getPlayerExact(args[1]);
         if (target == null) {
            Messages.send(sender, "player-offline");
            return true;
         }
         this.rtp.sendOther(sender, target, args.length >= 3 ? args[2] : this.defaultDestination());
         return true;
      }
      if (!(sender instanceof Player player)) {
         Messages.send(sender, "rtp.usage-console");
         return true;
      }
      if (!player.hasPermission("adminpanel.rtp.use")) {
         Messages.send(player, "no-permission");
         return true;
      }
      if (args.length == 0) {
         openMenu(player);
      } else if (args[0].equalsIgnoreCase("team")) {
         if (!player.hasPermission("adminpanel.rtp.team")) {
            Messages.send(player, "no-permission");
         } else {
            this.rtp.start(player, args.length >= 2 ? args[1] : this.defaultDestination(), true);
         }
      } else {
         this.rtp.start(player, args[0], false);
      }
      return true;
   }

   private String defaultDestination() {
      List<String> ids = this.rtp.settings().destinationIds();
      return ids.isEmpty() ? "" : ids.get(0);
   }

   @Override
   public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
      List<String> options = new ArrayList<>();
      if (args.length == 1) {
         options.addAll(this.rtp.settings().destinationIds());
         options.add("team");
         if (sender.hasPermission("adminpanel.rtp.others")) {
            options.add("player");
         }
      } else if (args.length == 2 && args[0].equalsIgnoreCase("team")) {
         options.addAll(this.rtp.settings().destinationIds());
      } else if (args.length == 2 && args[0].equalsIgnoreCase("player")) {
         Bukkit.getOnlinePlayers().forEach(player -> options.add(player.getName()));
      } else if (args.length == 3 && args[0].equalsIgnoreCase("player")) {
         options.addAll(this.rtp.settings().destinationIds());
      }
      String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
      options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
      return options;
   }
}
