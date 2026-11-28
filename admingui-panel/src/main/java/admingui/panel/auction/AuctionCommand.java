package admingui.panel.auction;

import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** {@code /ah}, {@code /ah sell <price>}, {@code /ah search <text>}, {@code /ah listings}, {@code /ah collect}. */
public final class AuctionCommand implements TabExecutor {
   private final AuctionHouse house;

   public AuctionCommand(AuctionHouse house) {
      this.house = house;
   }

   public void register(JavaPlugin plugin) {
      PluginCommand command = plugin.getCommand("auction");
      if (command != null) {
         command.setExecutor(this);
         command.setTabCompleter(this);
      }
   }

   /** Prices like 500, 2.5k, 1m (see {@link admingui.panel.economy.Amounts}). -1 if it isn't a number. */
   static double parsePrice(String text) {
      return admingui.panel.economy.Amounts.parse(text);
   }

   @Override
   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      if (!(sender instanceof Player player)) {
         Messages.send(sender, "players-only");
         return true;
      }
      if (!player.hasPermission("adminpanel.auction.use")) {
         Messages.send(player, "no-permission");
         return true;
      }
      if (args.length == 0) {
         AuctionMenus.open(player);
         return true;
      }
      switch (args[0].toLowerCase(Locale.ROOT)) {
         case "sell", "list" -> {
            if (args.length < 2) {
               Messages.send(player, "auction.usage-sell");
            } else if (!player.hasPermission("adminpanel.auction.sell")) {
               Messages.send(player, "no-permission");
            } else {
               this.house.sell(player, parsePrice(args[1]));
            }
         }
         case "search" -> {
            if (args.length < 2) {
               Messages.send(player, "auction.usage-search");
            } else {
               AuctionMenus.openSearch(player, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            }
         }
         case "listings", "mine" -> AuctionMenus.openListings(player);
         case "collect", "bin" -> AuctionMenus.openBin(player);
         default -> Messages.send(player, "auction.help");
      }
      return true;
   }

   @Override
   public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
      List<String> options = new ArrayList<>();
      if (args.length == 1) {
         options.addAll(List.of("sell", "search", "listings", "collect"));
      }
      String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
      options.removeIf(option -> !option.startsWith(typed));
      return options;
   }
}
