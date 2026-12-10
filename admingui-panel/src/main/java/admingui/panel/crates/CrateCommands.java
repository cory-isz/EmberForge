package admingui.panel.crates;

import admingui.panel.text.Messages;
import admingui.panel.text.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * {@code /crates} opens the crate menu. {@code /crate <preview|history|keys|deposit|claim|open|buy>} for players, and
 * {@code /crate <give|take|balance|set|remove|reload|admin>} for staff with {@code adminpanel.tools.crates}.
 */
public final class CrateCommands implements TabExecutor {
   private static final List<String> PLAYER = List.of("preview", "history", "keys", "deposit", "claim", "open", "buy");
   private static final List<String> ADMIN = List.of("give", "take", "balance", "set", "remove", "reload", "admin");
   private final CrateService service;

   public CrateCommands(CrateService service) {
      this.service = service;
   }

   public void register(JavaPlugin plugin) {
      for (String name : List.of("crates", "crate")) {
         PluginCommand command = plugin.getCommand(name);
         if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
         }
      }
   }

   @Override
   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
      boolean admin = CrateService.isAdmin(sender);
      if (ADMIN.contains(sub)) {
         if (!admin) {
            Messages.send(sender, "no-permission");
            return true;
         }
         this.admin(sender, sub, args);
         return true;
      }
      if (!(sender instanceof Player player)) {
         Messages.send(sender, "players-only");
         return true;
      }
      if (!player.hasPermission("adminpanel.crates.use") && !admin) {
         Messages.send(player, "no-permission");
         return true;
      }
      switch (sub) {
         case "" -> new PlayerMenus.CratesMenu(this.service, player, null).open();
         case "preview" -> {
            Crate crate = this.crateArg(player, args, 1);
            if (crate != null) {
               new PlayerMenus.PreviewMenu(this.service, player, crate, null).open();
            }
         }
         case "history" -> {
            if (args.length >= 2 && admin) {
               OfflinePlayer target = AdminMenus.findPlayer(this.service, args[1]);
               if (target == null) {
                  Messages.send(player, "crates.unknown-player", "player", args[1]);
               } else {
                  new PlayerMenus.HistoryMenu(this.service, player, target.getUniqueId(), target.getName() == null ? args[1] : target.getName(), null).open();
               }
            } else {
               new PlayerMenus.HistoryMenu(this.service, player, player.getUniqueId(), player.getName(), null).open();
            }
         }
         case "keys" -> new PlayerMenus.KeysMenu(this.service, player, null).open();
         case "deposit" -> {
            // /crate deposit [key]: turns carried key items into virtual keys
            CrateKey key = null;
            if (args.length >= 2 && !args[1].equalsIgnoreCase("all")) {
               key = this.service.keyOrCrateKey(args[1]);
               if (key == null) {
                  Messages.send(player, "crates.unknown-key", "key", args[1]);
                  return true;
               }
            }
            this.service.depositKeys(player, key, Integer.MAX_VALUE);
         }
         case "claim" -> this.service.claim(player);
         case "open" -> {
            Crate crate = this.crateArg(player, args, 1);
            if (crate != null) {
               this.service.open(player, crate, false);
            }
         }
         case "buy" -> {
            if (!this.service.shopEnabled) {
               Messages.send(player, "crates.shop-disabled");
            } else {
               new PlayerMenus.BuyKeysMenu(this.service, player, null).open();
            }
         }
         default -> Messages.send(player, admin ? "crates.usage-admin" : "crates.usage");
      }
      return true;
   }

   private void admin(CommandSender sender, String sub, String[] args) {
      switch (sub) {
         case "reload" -> {
            this.service.reload();
            Messages.send(sender, "crates.admin.reloaded");
         }
         case "admin" -> {
            if (sender instanceof Player player) {
               new AdminMenus.Hub(this.service, player, null).open();
            } else {
               Messages.send(sender, "players-only");
            }
         }
         case "give", "take" -> {
            if (args.length < 3) {
               Messages.send(sender, "crates.usage-admin");
               return;
            }
            OfflinePlayer target = AdminMenus.findPlayer(this.service, args[1]);
            if (target == null) {
               Messages.send(sender, "crates.unknown-player", "player", args[1]);
               return;
            }
            CrateKey key = this.service.keyOrCrateKey(args[2]);
            if (key == null) {
               Messages.send(sender, "crates.unknown-key", "key", args[2]);
               return;
            }
            int amount = 1;
            if (args.length >= 4) {
               try {
                  amount = Integer.parseInt(args[3]);
               } catch (NumberFormatException e) {
                  amount = -1;
               }
               if (amount < 1 || amount > 100_000) {
                  Messages.send(sender, "crates.bad-amount");
                  return;
               }
            }
            String name = target.getName() == null ? args[1] : target.getName();
            if (sub.equals("give")) {
               this.service.giveKeys(target, key, amount, sender.getName());
               Messages.send(sender, "crates.admin.gave", "amount", String.valueOf(amount), "!key", Text.legacyToMini(key.name), "player", name);
            } else {
               int taken = this.service.takeKeys(target, key, amount, sender.getName());
               Messages.send(sender, "crates.admin.took", "amount", String.valueOf(taken), "!key", Text.legacyToMini(key.name), "player", name);
            }
         }
         case "balance" -> {
            OfflinePlayer target = args.length >= 2 ? AdminMenus.findPlayer(this.service, args[1]) : sender instanceof Player p ? p : null;
            if (target == null) {
               Messages.send(sender, args.length >= 2 ? "crates.unknown-player" : "crates.usage-admin", "player", args.length >= 2 ? args[1] : "");
               return;
            }
            Messages.send(sender, "crates.balance-header", "player", target.getName() == null ? args[1] : target.getName());
            Player online = target.getPlayer();
            for (CrateKey key : this.service.keys.values()) {
               Messages.send(sender, "crates.balance-line", "!key", Text.legacyToMini(key.name),
                  "stored", String.valueOf(this.service.storedKeys(target.getUniqueId(), key.id)),
                  "carried", online == null ? "?" : String.valueOf(this.service.carriedKeys(online, key.id)));
            }
         }
         case "set", "remove" -> {
            if (!(sender instanceof Player player)) {
               Messages.send(sender, "players-only");
               return;
            }
            Block block = CrateService.targetBlock(player);
            if (block == null || block.getType().isAir()) {
               Messages.send(player, "crates.admin.look-at-block");
               return;
            }
            if (sub.equals("remove")) {
               Crate crate = this.service.crateAt(block);
               if (crate == null) {
                  Messages.send(player, "crates.admin.not-a-crate");
               } else {
                  this.service.unlink(crate, Crate.Spot.of(block));
                  Messages.send(player, "crates.admin.unlinked");
               }
               return;
            }
            Crate crate = this.crateArg(player, args, 1);
            if (crate == null) {
               return;
            }
            if (this.service.link(block, crate)) {
               Messages.send(player, "crates.admin.linked", "location", Crate.Spot.of(block).toString());
            } else {
               Messages.send(player, "crates.admin.block-taken");
            }
         }
         default -> Messages.send(sender, "crates.usage-admin");
      }
   }

   private Crate crateArg(CommandSender sender, String[] args, int index) {
      if (args.length <= index) {
         Messages.send(sender, CrateService.isAdmin(sender) ? "crates.usage-admin" : "crates.usage");
         return null;
      }
      Crate crate = this.service.crate(args[index]);
      if (crate == null) {
         Messages.send(sender, "crates.unknown-crate", "crate", args[index]);
      }
      return crate;
   }

   @Override
   public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
      if (command.getName().equalsIgnoreCase("crates")) {
         return List.of();
      }
      boolean admin = CrateService.isAdmin(sender);
      List<String> options = new ArrayList<>();
      if (args.length == 1) {
         options.addAll(PLAYER);
         if (admin) {
            options.addAll(ADMIN);
         }
      } else {
         String sub = args[0].toLowerCase(Locale.ROOT);
         if (args.length == 2 && Stream.of("preview", "open", "set").anyMatch(sub::equals)) {
            options.addAll(this.service.crates.keySet());
         } else if (args.length == 2 && sub.equals("deposit")) {
            options.add("all");
            options.addAll(this.service.keys.keySet());
         } else if (args.length == 2 && admin && Stream.of("give", "take", "balance", "history").anyMatch(sub::equals)) {
            Bukkit.getOnlinePlayers().forEach(p -> options.add(p.getName()));
         } else if (args.length == 3 && admin && (sub.equals("give") || sub.equals("take"))) {
            options.addAll(this.service.keys.keySet());
            options.addAll(this.service.crates.keySet());
         } else if (args.length == 4 && admin && (sub.equals("give") || sub.equals("take"))) {
            options.addAll(List.of("1", "5", "10", "64"));
         }
      }
      String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
      return options.stream().distinct().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
   }
}
