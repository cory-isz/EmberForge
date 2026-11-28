package admingui.panel.economy;

import admingui.panel.hooks.VaultHook;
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
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.server.ServiceRegisterEvent;
import org.bukkit.event.server.ServiceUnregisterEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * {@code /balance}, {@code /pay}, {@code /baltop}, {@code /eco}. These go through {@link VaultHook}, so they work with
 * the built-in economy or any Vault economy plugin. {@code /baltop} needs the built-in one.
 */
public final class EconomyCommands implements TabExecutor, Listener {
   private final EconomyStore store;

   public EconomyCommands(EconomyStore store) {
      this.store = store;
   }

   public void register(JavaPlugin plugin) {
      for (String name : List.of("balance", "pay", "baltop", "eco")) {
         PluginCommand command = plugin.getCommand(name);
         if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
         }
      }
      Bukkit.getPluginManager().registerEvents(this, plugin);
      if (plugin.getConfig().getBoolean("economy.take-over-pay-command", true)) {
         // once every plugin has loaded, point /pay at ours even if another plugin registered it too
         Bukkit.getScheduler().runTask(plugin, () -> claimPay(plugin));
      }
   }

   static void claimPay(JavaPlugin plugin) {
      PluginCommand ours = plugin.getCommand("pay");
      if (ours == null) {
         return;
      }
      java.util.Map<String, Command> known = Bukkit.getCommandMap().getKnownCommands();
      Command current = known.get("pay");
      if (current != ours) {
         known.put("pay", ours);
         plugin.getLogger().info("/pay now uses AdminGUIPanel's (amounts like 100m work)" + (current instanceof PluginCommand other
            ? "; " + other.getPlugin().getName() + "'s is still /" + other.getPlugin().getName().toLowerCase(Locale.ROOT) + ":pay" : ""));
         for (Player online : Bukkit.getOnlinePlayers()) {
            online.updateCommands();
         }
      }
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent event) {
      if (this.store != null) {
         this.store.ensureAccount(event.getPlayer());
      }
   }

   /** Another plugin registered or removed an economy: look it up again next time. */
   @EventHandler
   public void onServiceRegister(ServiceRegisterEvent event) {
      VaultHook.reset();
   }

   @EventHandler
   public void onServiceUnregister(ServiceUnregisterEvent event) {
      VaultHook.reset();
   }

   /** A player by name, online or offline (only ones that have joined before). */
   private static OfflinePlayer find(String name) {
      Player online = Bukkit.getPlayerExact(name);
      if (online != null) {
         return online;
      }
      OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
      return cached != null && cached.hasPlayedBefore() ? cached : null;
   }

   static double parseAmount(String text) {
      return Amounts.parse(text);
   }

   @Override
   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      if (!VaultHook.available()) {
         Messages.send(sender, "economy.unavailable");
         return true;
      }
      switch (command.getName().toLowerCase(Locale.ROOT)) {
         case "balance" -> this.balance(sender, args);
         case "pay" -> this.pay(sender, args);
         case "baltop" -> this.top(sender, args);
         case "eco" -> this.admin(sender, args);
         default -> {
            return false;
         }
      }
      return true;
   }

   private void balance(CommandSender sender, String[] args) {
      if (args.length >= 1 && sender.hasPermission("adminpanel.economy.balance.others")) {
         OfflinePlayer target = find(args[0]);
         if (target == null) {
            Messages.send(sender, "economy.unknown-player", "player", args[0]);
         } else {
            Messages.send(sender, "economy.balance-other", "player", target.getName(), "balance", VaultHook.format(VaultHook.balance(target)));
         }
      } else if (sender instanceof Player player) {
         Messages.send(player, "economy.balance", "balance", VaultHook.format(VaultHook.balance(player)));
      } else {
         Messages.send(sender, "economy.usage-balance");
      }
   }

   private void pay(CommandSender sender, String[] args) {
      if (!(sender instanceof Player player)) {
         Messages.send(sender, "players-only");
         return;
      }
      if (args.length < 2) {
         Messages.send(player, "economy.usage-pay");
         return;
      }
      OfflinePlayer target = find(args[0]);
      double amount = parseAmount(args[1]);
      double minimum = this.store == null ? 0.01 : this.store.config().getDouble("economy.min-payment", 1.0);
      if (target == null) {
         Messages.send(player, "economy.unknown-player", "player", args[0]);
      } else if (target.getUniqueId().equals(player.getUniqueId())) {
         Messages.send(player, "economy.pay-self");
      } else if (amount < 0.0) {
         Messages.send(player, "economy.invalid-amount");
      } else if (amount < minimum) {
         Messages.send(player, "economy.pay-minimum", "amount", VaultHook.format(minimum));
      } else if (!VaultHook.withdraw(player, amount)) {
         Messages.send(player, "economy.not-enough", "balance", VaultHook.format(VaultHook.balance(player)));
      } else if (!VaultHook.deposit(target, amount)) {
         VaultHook.deposit(player, amount); // give it back
         Messages.send(player, "economy.pay-failed");
      } else {
         Messages.send(player, "economy.paid", "player", target.getName(), "amount", VaultHook.format(amount));
         if (target.getPlayer() != null) {
            Messages.send(target.getPlayer(), "economy.received", "player", player.getName(), "amount", VaultHook.format(amount));
         }
      }
   }

   private void top(CommandSender sender, String[] args) {
      if (this.store == null || Bukkit.getPluginManager().isPluginEnabled("Vault") && !VaultProvider.ours()) {
         Messages.send(sender, "economy.baltop-unavailable");
         return;
      }
      int page = 1;
      if (args.length >= 1) {
         try {
            page = Math.max(1, Integer.parseInt(args[0]));
         } catch (NumberFormatException ignored) {
         }
      }
      List<EconomyStore.Entry> top = this.store.top();
      int pages = Math.max(1, (top.size() + 9) / 10);
      page = Math.min(page, pages);
      Messages.send(sender, "economy.baltop-header", "page", String.valueOf(page), "pages", String.valueOf(pages));
      for (int i = (page - 1) * 10; i < Math.min(top.size(), page * 10); i++) {
         EconomyStore.Entry entry = top.get(i);
         Messages.send(sender, "economy.baltop-line", "place", String.valueOf(i + 1), "player", entry.name(), "balance", VaultHook.format(entry.balance()));
      }
   }

   private void admin(CommandSender sender, String[] args) {
      if (!sender.hasPermission("adminpanel.economy.admin")) {
         Messages.send(sender, "no-permission");
         return;
      }
      if (args.length < 3) {
         Messages.send(sender, "economy.usage-eco");
         return;
      }
      OfflinePlayer target = find(args[1]);
      double amount = parseAmount(args[2]);
      if (target == null) {
         Messages.send(sender, "economy.unknown-player", "player", args[1]);
         return;
      }
      if (amount < 0.0) {
         Messages.send(sender, "economy.invalid-amount");
         return;
      }
      boolean ok = switch (args[0].toLowerCase(Locale.ROOT)) {
         case "give" -> VaultHook.deposit(target, amount);
         case "take" -> VaultHook.withdraw(target, Math.min(amount, VaultHook.balance(target)));
         case "set" -> {
            double current = VaultHook.balance(target);
            yield current > amount ? VaultHook.withdraw(target, current - amount) : VaultHook.deposit(target, amount - current);
         }
         default -> {
            Messages.send(sender, "economy.usage-eco");
            yield false;
         }
      };
      if (ok) {
         Messages.send(sender, "economy.admin-done", "player", target.getName(), "balance", VaultHook.format(VaultHook.balance(target)));
      }
   }

   @Override
   public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
      List<String> options = new ArrayList<>();
      String name = command.getName().toLowerCase(Locale.ROOT);
      if (name.equals("eco") && args.length == 1) {
         options.addAll(List.of("give", "take", "set"));
      } else if (name.equals("pay") && args.length == 1 || name.equals("balance") && args.length == 1 || name.equals("eco") && args.length == 2) {
         Bukkit.getOnlinePlayers().forEach(player -> options.add(player.getName()));
      }
      String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
      options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
      return options;
   }
}
