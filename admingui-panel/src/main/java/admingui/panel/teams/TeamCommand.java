package admingui.panel.teams;

import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** {@code /team ...}, {@code /tc} (team chat) and {@code /ac} (ally chat). */
public final class TeamCommand implements TabExecutor {
   private static final List<String> SUBCOMMANDS = List.of(
      "create", "disband", "invite", "accept", "deny", "join", "leave", "kick", "promote", "demote", "transfer",
      "rename", "tag", "color", "desc", "sethome", "home", "chat", "ally", "enemy", "neutral", "ff", "open",
      "chest", "bank", "deposit", "withdraw", "upgrades", "top", "info", "list", "help"
   );
   private final TeamManager teams;

   public TeamCommand(TeamManager teams) {
      this.teams = teams;
   }

   public void register(JavaPlugin plugin) {
      for (String name : List.of("team", "teamchat", "allychat")) {
         PluginCommand command = plugin.getCommand(name);
         if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
         }
      }
      // Vanilla Minecraft has its own /team (scoreboard teams). Once the server has finished starting, point
      // /team, /teams and /clan at ours so players get the team menu instead of the vanilla command.
      Bukkit.getScheduler().runTask(plugin, () -> {
         PluginCommand ours = plugin.getCommand("team");
         if (ours != null) {
            claimLabels(plugin, ours);
         }
      });
   }

   static void claimLabels(org.bukkit.plugin.Plugin plugin, Command ours) {
      java.util.Map<String, Command> known = Bukkit.getCommandMap().getKnownCommands();
      for (String label : List.of("team", "teams", "clan")) {
         Command current = known.get(label);
         if (current != ours) {
            known.put(label, ours);
            plugin.getLogger().info("/" + label + " now opens the AdminGUIPanel team menu" + (current == null ? "" : " (was " + current.getClass().getSimpleName() + ")"));
         }
      }
      for (Player online : Bukkit.getOnlinePlayers()) {
         online.updateCommands();
      }
   }

   @Override
   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      String name = command.getName().toLowerCase(Locale.ROOT);
      if (name.equals("team") && args.length >= 1 && args[0].equalsIgnoreCase("admin")) {
         this.admin(sender, Arrays.copyOfRange(args, 1, args.length));
         return true;
      }
      if (!(sender instanceof Player player)) {
         Messages.send(sender, "players-only");
         return true;
      }
      if (!player.hasPermission("adminpanel.teams.use")) {
         Messages.send(player, "no-permission");
         return true;
      }

      if (name.equals("teamchat") || name.equals("allychat")) {
         boolean ally = name.equals("allychat");
         if (args.length == 0) {
            TeamManager.ChatMode mode = ally ? TeamManager.ChatMode.ALLY : TeamManager.ChatMode.TEAM;
            this.teams.setChatMode(player, this.teams.chatMode(player.getUniqueId()) == mode ? TeamManager.ChatMode.PUBLIC : mode);
         } else {
            this.teams.chat(player, String.join(" ", args), ally);
         }
         return true;
      }

      if (args.length == 0) {
         TeamMenus.open(player);
         return true;
      }

      String sub = args[0].toLowerCase(Locale.ROOT);
      String arg1 = args.length > 1 ? args[1] : null;
      String rest = args.length > 1 ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)) : "";
      switch (sub) {
         case "create" -> {
            if (arg1 == null) {
               Messages.send(player, "teams.usage.create");
            } else {
               this.teams.create(player, arg1, args.length > 2 ? args[2] : null);
            }
         }
         case "disband" -> {
            if (args.length > 1 && args[1].equalsIgnoreCase("confirm")) {
               this.teams.disband(player);
            } else {
               Messages.send(player, "teams.disband-confirm");
            }
         }
         case "invite" -> {
            if (arg1 == null) {
               Messages.send(player, "teams.usage.invite");
            } else {
               this.teams.invite(player, Bukkit.getPlayerExact(arg1));
            }
         }
         case "accept" -> this.teams.accept(player, arg1);
         case "deny" -> {
            if (arg1 == null) {
               Messages.send(player, "teams.usage.deny");
            } else {
               this.teams.deny(player, arg1);
            }
         }
         case "join" -> {
            if (arg1 == null) {
               Messages.send(player, "teams.usage.join");
            } else {
               this.teams.joinOpen(player, arg1);
            }
         }
         case "leave" -> this.teams.leave(player);
         case "kick" -> this.needsArg(player, arg1, "kick", () -> this.teams.kick(player, arg1));
         case "promote" -> this.needsArg(player, arg1, "promote", () -> this.teams.promote(player, arg1, true));
         case "demote" -> this.needsArg(player, arg1, "demote", () -> this.teams.promote(player, arg1, false));
         case "transfer" -> this.needsArg(player, arg1, "transfer", () -> this.teams.transfer(player, arg1));
         case "rename" -> this.needsArg(player, arg1, "rename", () -> this.teams.rename(player, arg1));
         case "tag" -> this.needsArg(player, arg1, "tag", () -> this.teams.setTag(player, arg1));
         case "color" -> this.needsArg(player, arg1, "color", () -> this.teams.setColor(player, arg1));
         case "desc", "description" -> this.teams.setDescription(player, rest);
         case "sethome" -> this.teams.setHome(player);
         case "home" -> this.teams.home(player);
         case "chat", "c" -> {
            if (arg1 == null) {
               TeamManager.ChatMode mode = this.teams.chatMode(player.getUniqueId());
               this.teams.setChatMode(player, mode == TeamManager.ChatMode.PUBLIC ? TeamManager.ChatMode.TEAM : TeamManager.ChatMode.PUBLIC);
            } else {
               this.teams.chat(player, rest, false);
            }
         }
         case "ally" -> this.needsArg(player, arg1, "ally", () -> this.teams.ally(player, arg1));
         case "enemy" -> this.needsArg(player, arg1, "enemy", () -> this.teams.enemy(player, arg1));
         case "neutral", "unally" -> this.needsArg(player, arg1, "neutral", () -> this.teams.neutral(player, arg1));
         case "ff", "friendlyfire" -> this.teams.toggleFriendlyFire(player);
         case "open" -> this.teams.toggleOpen(player);
         case "chest" -> this.teams.openChest(player);
         case "bank" -> {
            if (args.length >= 3 && args[1].equalsIgnoreCase("deposit")) {
               this.teams.deposit(player, TeamMenus.parseAmount(args[2]));
            } else if (args.length >= 3 && args[1].equalsIgnoreCase("withdraw")) {
               this.teams.withdraw(player, TeamMenus.parseAmount(args[2]));
            } else {
               TeamMenus.open(player);
            }
         }
         case "deposit" -> this.needsArg(player, arg1, "deposit", () -> this.teams.deposit(player, TeamMenus.parseAmount(arg1)));
         case "withdraw" -> this.needsArg(player, arg1, "withdraw", () -> this.teams.withdraw(player, TeamMenus.parseAmount(arg1)));
         case "upgrades", "menu" -> TeamMenus.open(player);
         case "top", "list" -> this.list(player);
         case "info" -> this.info(player, arg1);
         default -> this.help(player);
      }
      return true;
   }

   private void needsArg(Player player, String arg, String usage, Runnable action) {
      if (arg == null) {
         Messages.send(player, "teams.usage." + usage);
      } else {
         action.run();
      }
   }

   private void help(CommandSender sender) {
      for (String line : Messages.rawList("teams.help")) {
         sender.sendMessage(admingui.panel.text.Text.parse(line));
      }
   }

   private void list(Player player) {
      Messages.send(player, "teams.top-header");
      List<Team> top = this.teams.top(TeamManager.Ranking.LEVEL);
      for (int i = 0; i < Math.min(10, top.size()); i++) {
         Team team = top.get(i);
         Messages.send(player, "teams.top-line", "place", String.valueOf(i + 1), "!tag", this.teams.tagMini(team), "team", team.name(),
            "level", String.valueOf(this.teams.level(team)), "members", String.valueOf(team.members().size()));
      }
      if (top.isEmpty()) {
         Messages.send(player, "teams.no-teams");
      }
   }

   private void info(Player player, String name) {
      Team team = name == null ? this.teams.teamOf(player.getUniqueId()) : this.teams.byName(name);
      if (team == null) {
         Messages.send(player, name == null ? "teams.not-in-team" : "teams.team-not-found", "team", name == null ? "" : name);
         return;
      }
      List<String> members = new ArrayList<>();
      for (var entry : team.members().entrySet()) {
         members.add((Bukkit.getPlayer(entry.getKey()) != null ? "<green>" : "<gray>") + TeamManager.nameOf(entry.getKey()));
      }
      for (String line : Messages.rawList("teams.info")) {
         player.sendMessage(admingui.panel.text.Text.parse(line, "!tag", this.teams.tagMini(team), "team", team.name(),
            "level", String.valueOf(this.teams.level(team)), "owner", team.owner() == null ? "?" : TeamManager.nameOf(team.owner()),
            "members", String.valueOf(team.members().size()), "max", String.valueOf(this.teams.maxMembers(team)),
            "!member-list", String.join("<dark_gray>, ", members), "kills", String.valueOf(team.kills()), "deaths", String.valueOf(team.deaths()),
            "description", team.description().isEmpty() ? "-" : team.description()));
      }
   }

   private void admin(CommandSender sender, String[] args) {
      if (!sender.hasPermission("adminpanel.teams.admin")) {
         Messages.send(sender, "no-permission");
         return;
      }
      if (args.length >= 2 && args[0].equalsIgnoreCase("disband")) {
         this.teams.adminDisband(sender, args[1]);
      } else if (args.length >= 3 && args[0].equalsIgnoreCase("addxp")) {
         Team team = this.teams.byName(args[1]);
         if (team == null) {
            Messages.send(sender, "teams.team-not-found", "team", args[1]);
            return;
         }
         try {
            this.teams.addXp(team, Long.parseLong(args[2]));
            Messages.send(sender, "teams.admin-xp-added", "team", team.name(), "amount", args[2]);
         } catch (NumberFormatException e) {
            Messages.send(sender, "teams.invalid-amount");
         }
      } else {
         Messages.send(sender, "teams.usage.admin");
      }
   }

   @Override
   public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
      List<String> options = new ArrayList<>();
      if (!command.getName().equalsIgnoreCase("team") || args.length == 0) {
         return options;
      }
      String sub = args[0].toLowerCase(Locale.ROOT);
      if (args.length == 1) {
         options.addAll(SUBCOMMANDS);
         if (sender.hasPermission("adminpanel.teams.admin")) {
            options.add("admin");
         }
      } else if (args.length == 2) {
         Team own = sender instanceof Player player ? this.teams.teamOf(player.getUniqueId()) : null;
         switch (sub) {
            case "invite" -> Bukkit.getOnlinePlayers().forEach(player -> {
               if (this.teams.teamOf(player.getUniqueId()) == null) {
                  options.add(player.getName());
               }
            });
            case "kick", "promote", "demote", "transfer" -> {
               if (own != null) {
                  own.members().keySet().forEach(id -> options.add(TeamManager.nameOf(id)));
               }
            }
            case "join", "info", "ally", "enemy", "neutral", "unally", "accept", "deny" -> this.teams.all().forEach(team -> options.add(team.name()));
            case "color" -> options.addAll(List.of("red", "gold", "yellow", "green", "aqua", "blue", "light_purple", "white", "gray", "dark_red", "dark_green", "dark_aqua", "dark_blue", "dark_purple", "dark_gray", "black"));
            case "bank" -> options.addAll(List.of("deposit", "withdraw"));
            case "disband" -> options.add("confirm");
            case "admin" -> options.addAll(List.of("disband", "addxp"));
            default -> {
            }
         }
      } else if (args.length == 3 && sub.equals("admin")) {
         this.teams.all().forEach(team -> options.add(team.name()));
      }
      String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
      options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
      return options;
   }
}
