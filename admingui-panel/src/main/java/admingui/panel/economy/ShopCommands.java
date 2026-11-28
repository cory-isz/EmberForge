package admingui.panel.economy;

import admingui.panel.hooks.VaultHook;
import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** {@code /shop [category]}, {@code /sell [hand|all]}, {@code /worth}. */
public final class ShopCommands implements TabExecutor {
   private final ShopService shop;

   public ShopCommands(ShopService shop) {
      this.shop = shop;
   }

   public void register(JavaPlugin plugin) {
      for (String name : List.of("shop", "sell", "worth")) {
         PluginCommand command = plugin.getCommand(name);
         if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
         }
      }
   }

   @Override
   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      if (!(sender instanceof Player player)) {
         Messages.send(sender, "players-only");
         return true;
      }
      if (!VaultHook.available()) {
         Messages.send(player, "economy.unavailable");
         return true;
      }
      switch (command.getName().toLowerCase(Locale.ROOT)) {
         case "shop" -> {
            if (args.length >= 1) {
               this.shop.openCategory(player, args[0]);
            } else {
               this.shop.openShop(player);
            }
         }
         case "sell" -> {
            if (args.length >= 1 && args[0].equalsIgnoreCase("hand")) {
               this.shop.sellHand(player);
            } else if (args.length >= 1 && args[0].equalsIgnoreCase("all")) {
               this.shop.sellAll(player);
            } else {
               this.shop.openSellMenu(player);
            }
         }
         case "worth" -> this.shop.worth(player);
         default -> {
            return false;
         }
      }
      return true;
   }

   @Override
   public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
      List<String> options = new ArrayList<>();
      if (args.length == 1) {
         if (command.getName().equalsIgnoreCase("shop")) {
            options.addAll(this.shop.categories().keySet());
         } else if (command.getName().equalsIgnoreCase("sell")) {
            options.addAll(List.of("hand", "all"));
         }
      }
      String typed = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
      options.removeIf(option -> !option.startsWith(typed));
      return options;
   }
}
