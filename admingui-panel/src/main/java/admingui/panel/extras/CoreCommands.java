package admingui.panel.extras;

import admingui.panel.gui.MenuRegistry;
import admingui.panel.rtp.RtpService;
import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** {@code /menu [id]}, {@code /agp reload}, {@code /namecolor} and {@code /ranks [player | set <player> <rank>]}. */
public final class CoreCommands implements TabExecutor {
   private final JavaPlugin host;
   private final CombinedPlugin plugin;

   public CoreCommands(JavaPlugin host, CombinedPlugin plugin) {
      this.host = host;
      this.plugin = plugin;
   }

   public void register() {
      for (String name : List.of("menu", "agp", "namecolor", "ranks")) {
         PluginCommand command = this.host.getCommand(name);
         if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
         }
      }
   }

   @Override
   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      switch (command.getName().toLowerCase(Locale.ROOT)) {
         case "menu" -> {
            if (sender instanceof Player player) {
               MenuRegistry.open(player, args.length == 0 ? "main" : args[0]);
            } else {
               Messages.send(sender, "players-only");
            }
         }
         case "agp" -> {
            if (args.length == 0 || !args[0].equalsIgnoreCase("reload")) {
               Messages.send(sender, "admin.usage");
            } else if (!sender.hasPermission("adminpanel.admin") && !sender.isOp()) {
               Messages.send(sender, "no-permission");
            } else {
               this.host.reloadConfig();
               Messages.load(this.host);
               MenuRegistry.load(this.host);
               Modules.reload();
               if (RtpService.get() != null) {
                  RtpService.get().reload();
               }
               Messages.send(sender, "admin.reloaded");
            }
         }
         case "namecolor" -> {
            if (sender instanceof Player player) {
               NameColorGui.open(player, this.plugin);
            } else {
               Messages.send(sender, "players-only");
            }
         }
         case "ranks" -> this.ranks(sender, args);
         default -> {
            return false;
         }
      }
      return true;
   }

   /** {@code /ranks}, {@code /ranks <player>} (picker for anyone, online or not), {@code /ranks set <player> <rank>}. */
   private void ranks(CommandSender sender, String[] args) {
      if (args.length >= 3 && args[0].equalsIgnoreCase("set")) {
         if (sender instanceof Player player && !player.isOp() && !player.hasPermission("adminpanel.ranks")) {
            Messages.send(sender, "no-permission");
            return;
         }
         OfflinePlayer target = known(args[1]);
         if (target == null) {
            Messages.send(sender, "ranks.player-unknown", "player", args[1]);
            return;
         }
         this.plugin.ranks().assign(sender, target.getUniqueId(), nameOf(target, args[1]), args[2], ok -> {
         });
         return;
      }
      if (!(sender instanceof Player player)) {
         Messages.send(sender, "ranks.usage");
         return;
      }
      if (args.length == 0) {
         RankGui.openPlayerList(player, this.plugin);
         return;
      }
      OfflinePlayer target = known(args[0]);
      if (target == null) {
         Messages.send(sender, "ranks.player-unknown", "player", args[0]);
      } else {
         RankGui.openRanks(player, target.getUniqueId(), nameOf(target, args[0]), this.plugin);
      }
   }

   /** An online player, one who has played here before, or a UUID. */
   private static OfflinePlayer known(String name) {
      try {
         return Bukkit.getOfflinePlayer(java.util.UUID.fromString(name));
      } catch (IllegalArgumentException notUuid) {
         // a name
      }
      Player online = Bukkit.getPlayerExact(name);
      if (online != null) {
         return online;
      }
      OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
      return cached != null && (cached.hasPlayedBefore() || cached.isOnline()) ? cached : null;
   }

   private static String nameOf(OfflinePlayer player, String typed) {
      return player.getName() != null ? player.getName() : typed;
   }

   @Override
   public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
      List<String> options = new ArrayList<>();
      if (args.length == 1) {
         if (command.getName().equalsIgnoreCase("menu")) {
            options.addAll(MenuRegistry.ids());
         } else if (command.getName().equalsIgnoreCase("agp")) {
            options.add("reload");
         } else if (command.getName().equalsIgnoreCase("ranks")) {
            options.add("set");
            Bukkit.getOnlinePlayers().forEach(player -> options.add(player.getName()));
         }
      } else if (command.getName().equalsIgnoreCase("ranks") && args[0].equalsIgnoreCase("set")) {
         if (args.length == 2) {
            Bukkit.getOnlinePlayers().forEach(player -> options.add(player.getName()));
         } else if (args.length == 3) {
            options.addAll(this.plugin.ranks().hierarchy());
         }
      }
      String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
      options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
      return options;
   }
}
