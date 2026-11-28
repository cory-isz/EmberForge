package admingui.panel.rewards;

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

/** {@code /daily [claim]}, {@code /quests}, and admin {@code /quests reset <player>}. */
public final class RewardsCommands implements TabExecutor {
   private final DailyRewards daily;
   private final QuestService quests;

   public RewardsCommands(DailyRewards daily, QuestService quests) {
      this.daily = daily;
      this.quests = quests;
   }

   public void register(JavaPlugin plugin) {
      for (String name : List.of("daily", "quests")) {
         PluginCommand command = plugin.getCommand(name);
         if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
         }
      }
   }

   @Override
   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      String name = command.getName().toLowerCase(Locale.ROOT);
      if (name.equals("quests") && args.length >= 2 && args[0].equalsIgnoreCase("reset")) {
         if (!sender.hasPermission("adminpanel.quests.admin")) {
            Messages.send(sender, "no-permission");
            return true;
         }
         Player target = Bukkit.getPlayerExact(args[1]);
         if (target == null) {
            Messages.send(sender, "player-offline");
         } else {
            this.quests.reset(target);
            Messages.send(sender, "quests.reset", "player", target.getName());
         }
         return true;
      }
      if (!(sender instanceof Player player)) {
         Messages.send(sender, "players-only");
         return true;
      }
      if (name.equals("daily")) {
         if (args.length >= 1 && args[0].equalsIgnoreCase("claim")) {
            this.daily.claim(player);
         } else {
            this.daily.open(player);
         }
      } else {
         this.quests.open(player);
      }
      return true;
   }

   @Override
   public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
      List<String> options = new ArrayList<>();
      if (args.length == 1) {
         if (command.getName().equalsIgnoreCase("daily")) {
            options.add("claim");
         } else if (sender.hasPermission("adminpanel.quests.admin")) {
            options.add("reset");
         }
      } else if (args.length == 2 && args[0].equalsIgnoreCase("reset")) {
         Bukkit.getOnlinePlayers().forEach(player -> options.add(player.getName()));
      }
      String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
      options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
      return options;
   }
}
