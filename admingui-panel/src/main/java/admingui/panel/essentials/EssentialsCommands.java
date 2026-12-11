package admingui.panel.essentials;

import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** /home, /homes, /sethome, /delhome, /spawn, /setspawn, /back and /vanish. */
public final class EssentialsCommands implements CommandExecutor, TabCompleter {
   static final List<String> NAMES = List.of("home", "homes", "sethome", "delhome", "spawn", "setspawn", "back", "vanish");

   private final HomeService homes;
   private final SpawnService spawn;
   private final BackService back;
   private final VanishService vanish;

   public EssentialsCommands(HomeService homes, SpawnService spawn, BackService back, VanishService vanish) {
      this.homes = homes;
      this.spawn = spawn;
      this.back = back;
      this.vanish = vanish;
   }

   public void register(JavaPlugin plugin) {
      for (String name : NAMES) {
         PluginCommand command = plugin.getCommand(name);
         if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
         }
      }
   }

   private static boolean allowed(CommandSender sender, String permission) {
      if (sender.hasPermission(permission)) {
         return true;
      }
      Messages.send(sender, "no-permission");
      return false;
   }

   @Override
   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      String name = command.getName().toLowerCase(Locale.ROOT);
      switch (name) {
         case "spawn" -> this.spawn(sender, args);
         case "vanish" -> this.vanish(sender, args);
         default -> {
            if (!(sender instanceof Player player)) {
               Messages.send(sender, "players-only");
               return true;
            }
            switch (name) {
               case "home" -> this.home(player, args);
               case "homes" -> this.homesMenu(player, args);
               case "sethome" -> {
                  if (allowed(player, "adminpanel.homes")) {
                     this.homes.set(player, args.length == 0 ? null : args[0]);
                  }
               }
               case "delhome" -> this.delhome(player, args);
               case "setspawn" -> {
                  if (allowed(player, "adminpanel.spawn.set")) {
                     this.spawn.setSpawn(player);
                  }
               }
               case "back" -> {
                  if (allowed(player, "adminpanel.back")) {
                     this.back.back(player);
                  }
               }
               default -> {
                  return false;
               }
            }
         }
      }
      return true;
   }

   /** A home reference: "name" (your own) or "player:name" (staff). Null when the owner isn't known. */
   private record HomeRef(UUID owner, String ownerName, String home) {
   }

   private HomeRef resolve(Player player, String arg) {
      int colon = arg.indexOf(':');
      if (colon < 0) {
         return new HomeRef(player.getUniqueId(), player.getName(), arg);
      }
      if (!player.hasPermission("adminpanel.homes.others")) {
         Messages.send(player, "no-permission");
         return null;
      }
      String ownerName = arg.substring(0, colon);
      UUID owner = this.homes.findOwner(ownerName);
      if (owner == null) {
         Messages.send(player, "homes.unknown-player", "player", ownerName);
         return null;
      }
      String home = arg.substring(colon + 1);
      return new HomeRef(owner, this.homes.ownerName(owner, ownerName), home.isEmpty() ? HomeService.DEFAULT_NAME : home);
   }

   private void home(Player player, String[] args) {
      if (!allowed(player, "adminpanel.homes")) {
         return;
      }
      if (args.length == 0) {
         this.homes.goDefault(player);
         return;
      }
      HomeRef ref = this.resolve(player, args[0]);
      if (ref != null) {
         this.homes.go(player, ref.owner(), ref.home());
      }
   }

   private void homesMenu(Player player, String[] args) {
      if (!allowed(player, "adminpanel.homes")) {
         return;
      }
      if (args.length == 0) {
         this.homes.openMenu(player, player.getUniqueId(), player.getName());
         return;
      }
      HomeRef ref = this.resolve(player, args[0].contains(":") ? args[0] : args[0] + ":");
      if (ref != null) {
         this.homes.openMenu(player, ref.owner(), ref.ownerName());
      }
   }

   private void delhome(Player player, String[] args) {
      if (!allowed(player, "adminpanel.homes")) {
         return;
      }
      if (args.length == 0) {
         Messages.send(player, "tools.usage", "usage", "/delhome <name>");
         return;
      }
      HomeRef ref = this.resolve(player, args[0]);
      if (ref != null) {
         this.homes.delete(player, ref.owner(), ref.home());
      }
   }

   private void spawn(CommandSender sender, String[] args) {
      if (args.length > 0) {
         if (!allowed(sender, "adminpanel.spawn.others")) {
            return;
         }
         Player target = Bukkit.getPlayerExact(args[0]);
         if (target == null || VanishService.hiddenFrom(sender, target)) {
            Messages.send(sender, "player-offline");
         } else if (this.spawn.teleportNow(target)) {
            Messages.send(sender, "spawn.sent", "player", target.getName());
         } else {
            Messages.send(sender, "spawn.not-set");
         }
         return;
      }
      if (!(sender instanceof Player player)) {
         Messages.send(sender, "tools.usage", "usage", "spawn <player>");
         return;
      }
      if (allowed(player, "adminpanel.spawn")) {
         this.spawn.teleport(player);
      }
   }

   private void vanish(CommandSender sender, String[] args) {
      if (args.length > 0) {
         if (!allowed(sender, "adminpanel.vanish.others")) {
            return;
         }
         Player target = Bukkit.getPlayerExact(args[0]);
         if (target == null || VanishService.hiddenFrom(sender, target)) {
            Messages.send(sender, "player-offline");
            return;
         }
         boolean on = this.vanish.toggle(target);
         if (sender != target) {
            Messages.send(sender, on ? "vanish.other-on" : "vanish.other-off", "player", target.getName());
         }
         return;
      }
      if (!(sender instanceof Player player)) {
         Messages.send(sender, "tools.usage", "usage", "vanish <player>");
         return;
      }
      if (allowed(player, "adminpanel.vanish")) {
         this.vanish.toggle(player);
      }
   }

   @Override
   public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
      if (args.length != 1) {
         return List.of();
      }
      String name = command.getName().toLowerCase(Locale.ROOT);
      String typed = args[0].toLowerCase(Locale.ROOT);
      List<String> options = new ArrayList<>();
      switch (name) {
         case "home", "delhome" -> {
            if (sender instanceof Player player) {
               int colon = typed.indexOf(':');
               if (colon >= 0 && player.hasPermission("adminpanel.homes.others")) {
                  String ownerName = args[0].substring(0, colon);
                  UUID owner = this.homes.findOwner(ownerName);
                  if (owner != null) {
                     this.homes.homes(owner).forEach(home -> options.add(ownerName + ":" + home));
                  }
               } else {
                  options.addAll(this.homes.homes(player.getUniqueId()));
               }
            }
         }
         case "homes" -> {
            if (sender.hasPermission("adminpanel.homes.others")) {
               options.addAll(visiblePlayers(sender));
            }
         }
         case "spawn" -> {
            if (sender.hasPermission("adminpanel.spawn.others")) {
               options.addAll(visiblePlayers(sender));
            }
         }
         case "vanish" -> {
            if (sender.hasPermission("adminpanel.vanish.others")) {
               options.addAll(visiblePlayers(sender));
            }
         }
         default -> {
         }
      }
      return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(typed)).limit(80).toList();
   }

   private static List<String> visiblePlayers(CommandSender viewer) {
      return Bukkit.getOnlinePlayers().stream().filter(p -> !VanishService.hiddenFrom(viewer, p)).map(Player::getName).toList();
   }
}
