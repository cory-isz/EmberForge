package admingui.panel.admin;

import admingui.panel.text.Messages;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import io.papermc.paper.ban.BanListType;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.ban.ProfileBanList;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

/** Every admin tool as a command. Each command checks {@code adminpanel.tools.<tool>}. */
final class AdminCommands implements CommandExecutor, TabCompleter {
   static final List<String> NAMES = List.of(
      "admintools", "worldmanager", "god", "fly", "speed", "player", "repair", "workbench", "kickall", "effects", "timeweather",
      "servermanager", "mobspawn", "top", "tppos", "tpw", "tptome", "exp", "clearinv", "clearchat", "cleararrows",
      "showinv", "ban", "unban", "mute", "unmute", "enderchest", "gamerules", "tempban", "tempmute");

   @Override
   public boolean onCommand(CommandSender s, Command command, String label, String[] a) {
      String name = command.getName().toLowerCase(Locale.ROOT);
      if (vanillaForm(name, a)) {
         // selectors, coordinates and other vanilla syntax: let the vanilla command handle it
         return Bukkit.dispatchCommand(s, "minecraft:" + name + (a.length == 0 ? "" : " " + String.join(" ", a)));
      }
      switch (name) {
         case "admintools" -> {
            if (!(s instanceof Player p)) {
               Messages.send(s, "players-only");
            } else {
               try {
                  new AdminMenu(p).open();
               } catch (Throwable e) {
                  Tools.plugin().getLogger().log(java.util.logging.Level.SEVERE, "The admin panel couldn't open for " + p.getName(), e);
                  Messages.send(p, "panel-failed", "error", e.getClass().getSimpleName());
               }
            }
         }
         case "worldmanager" -> menu(s, "worlds", p -> new WorldsMenu(p, null).open());
         case "servermanager" -> menu(s, "server", p -> new ServerMenu(p, new AdminMenu(p)).open());
         case "gamerules" -> menu(s, "gamerules", p -> new GameRulesMenu(p, null, p.getWorld()).open());
         case "timeweather" -> menu(s, "timeweather", p -> new TimeWeatherMenu(p, new AdminMenu(p)).open());
         case "effects" -> menu(s, "effects", p -> new EffectsMenu(p, null, a.length > 0 && Bukkit.getPlayerExact(a[0]) != null ? Bukkit.getPlayerExact(a[0]) : p).open());
         case "workbench" -> menu(s, "workbench", p -> p.openWorkbench(null, true));
         case "player" -> menu(s, "players", p -> {
            Player t = a.length > 0 ? Bukkit.getPlayerExact(a[0]) : null;
            if (a.length > 0 && t == null) {
               Messages.send(p, "player-offline");
            } else if (t != null) {
               new PlayerMenu(p, new PlayersMenu(p, null), t).open();
            } else {
               new PlayersMenu(p, null).open();
            }
         });
         case "god" -> this.toggle(s, a, "god", t -> Tools.toggleGod(t), "God mode");
         case "fly" -> this.toggle(s, a, "fly", t -> Tools.toggleFly(t), "Flying");
         case "speed" -> this.speed(s, a);
         case "repair" -> self(s, "repair", p -> {
            int n = repair(p, a.length > 0 && a[0].equalsIgnoreCase("all"));
            Tools.ok(p, "Repaired " + n + " item" + (n == 1 ? "" : "s") + ".");
         });
         case "kickall" -> {
            if (Tools.check(s, "kickall")) {
               kickAll(s, a.length > 0 ? String.join(" ", a) : "Kicked by staff");
            }
         }
         case "mobspawn" -> this.mobspawn(s, a);
         case "top" -> self(s, "top", AdminCommands::top);
         case "tppos" -> this.tppos(s, a);
         case "tpw" -> this.tpw(s, a);
         case "tptome" -> self(s, "tptome", p -> {
            Player t = target(s, a, 0, false);
            if (t != null) {
               t.teleport(p);
               Tools.ok(p, t.getName() + " was teleported to you.");
            }
         });
         case "exp" -> this.exp(s, a);
         case "clearinv" -> this.onTarget(s, a, "clearinv", t -> {
            t.getInventory().clear();
            Tools.ok(s, t.getName() + "'s inventory was cleared.");
         });
         case "clearchat" -> {
            if (Tools.check(s, "clearchat")) {
               clearChat(s.getName());
            }
         }
         case "cleararrows" -> this.onTarget(s, a, "cleararrows", t -> {
            t.setArrowsInBody(0);
            Tools.ok(s, "Arrows removed from " + t.getName() + ".");
         });
         case "showinv" -> self(s, "showinv", p -> {
            Player t = target(s, a, 0, false);
            if (t != null) {
               p.openInventory(t.getInventory());
            }
         });
         case "enderchest" -> self(s, "enderchest", p -> {
            Player t = a.length > 0 ? target(s, a, 0, false) : p;
            if (t != null) {
               p.openInventory(t.getEnderChest());
            }
         });
         case "ban" -> this.ban(s, a, false);
         case "tempban" -> this.ban(s, a, true);
         case "unban" -> this.unban(s, a);
         case "mute" -> this.mute(s, a, false);
         case "tempmute" -> this.mute(s, a, true);
         case "unmute" -> {
            if (Tools.check(s, "mute")) {
               if (a.length < 1) {
                  Tools.usage(s, "/unmute <player>");
               } else {
                  Tools.applyUnmute(s, Bukkit.getOfflinePlayer(a[0]));
               }
            }
         }
         default -> {
            return false;
         }
      }
      return true;
   }

   // ------------------------------------------------------------------ helpers

   /** Commands that share a name with a vanilla one, used the vanilla way (selectors, coordinates, ~). */
   static boolean vanillaForm(String name, String[] a) {
      // /tp, /kill and /gamemode are left to vanilla entirely (the panel buttons cover them); /ban adds temp bans
      if (!List.of("ban").contains(name)) {
         return false;
      }
      for (String arg : a) {
         boolean selector = arg.startsWith("@");
         boolean coordinate = arg.startsWith("~") || arg.startsWith("^") || arg.matches("-?\\d+(\\.\\d+)?");
         if (selector || (coordinate && name.equals("tp"))) {
            return true;
         }
      }
      return name.equals("tp") && a.length >= 3;
   }

   private interface PlayerAction {
      void run(Player player);
   }

   private static void self(CommandSender s, String tool, PlayerAction action) {
      if (!(s instanceof Player p)) {
         Messages.send(s, "players-only");
      } else if (Tools.check(p, tool)) {
         action.run(p);
      }
   }

   private static void menu(CommandSender s, String tool, PlayerAction open) {
      self(s, tool, open);
   }

   /** The online player named in {@code a[index]}, or the sender when allowed and no name was given. */
   private static Player target(CommandSender s, String[] a, int index, boolean selfIfMissing) {
      if (a.length > index) {
         Player t = Bukkit.getPlayerExact(a[index]);
         if (t == null) {
            t = Bukkit.getPlayer(a[index]);
         }
         if (t == null) {
            Messages.send(s, "player-offline");
         }
         return t;
      }
      if (selfIfMissing && s instanceof Player p) {
         return p;
      }
      Tools.usage(s, "<player>");
      return null;
   }

   /** Runs on the named player, or the sender. Acting on someone else needs {@code adminpanel.tools.<tool>.others}. */
   private void onTarget(CommandSender s, String[] a, String tool, PlayerAction action) {
      if (!Tools.check(s, tool)) {
         return;
      }
      Player t = target(s, a, 0, true);
      if (t == null) {
         return;
      }
      if (t != s && !Tools.can(s, tool + ".others")) {
         Messages.send(s, "no-permission");
         return;
      }
      action.run(t);
   }

   private interface Toggle {
      boolean flip(Player player);
   }

   private void toggle(CommandSender s, String[] a, String tool, Toggle toggle, String what) {
      this.onTarget(s, a, tool, t -> {
         boolean on = toggle.flip(t);
         Tools.ok(t, what + (on ? " on." : " off."));
         if (t != s) {
            Tools.ok(s, what + (on ? " on" : " off") + " for " + t.getName() + ".");
         }
      });
   }

   // ------------------------------------------------------------------ shared actions (also used by the menus)

   static int repair(Player p, boolean all) {
      List<ItemStack> items = all ? Arrays.asList(p.getInventory().getContents()) : List.of(p.getInventory().getItemInMainHand());
      int fixed = 0;
      for (ItemStack item : items) {
         if (item == null || item.getType() == Material.AIR) {
            continue;
         }
         ItemMeta meta = item.getItemMeta();
         if (meta instanceof Damageable d && d.hasDamage()) {
            d.setDamage(0);
            item.setItemMeta(meta);
            fixed++;
         }
      }
      return fixed;
   }

   static void top(Player p) {
      Location at = p.getLocation();
      Block highest = at.getWorld().getHighestBlockAt(at);
      if (highest.getY() + 1 <= at.getBlockY()) {
         Tools.error(p, "You're already at the top.");
         return;
      }
      Location to = highest.getLocation().add(0.5, 1, 0.5);
      to.setYaw(at.getYaw());
      to.setPitch(at.getPitch());
      p.teleport(to);
      Tools.ok(p, "Teleported to the top.");
   }

   static void clearChat(String by) {
      for (Player p : Bukkit.getOnlinePlayers()) {
         if (!Tools.can(p, "clearchat")) {
            for (int i = 0; i < 120; i++) {
               p.sendMessage(" ");
            }
         }
      }
      Bukkit.broadcast(Messages.get("tools.chat-cleared", "player", by));
   }

   static void kickAll(CommandSender by, String reason) {
      int kicked = 0;
      for (Player p : new ArrayList<>(Bukkit.getOnlinePlayers())) {
         if (p != by && !Tools.can(p, "kickall")) {
            p.kick(Messages.get("tools.kick-screen", "reason", reason));
            kicked++;
         }
      }
      Tools.ok(by, "Kicked " + kicked + " player" + (kicked == 1 ? "" : "s") + ".");
   }

   static void kick(CommandSender by, Player t, String reason) {
      if (Tools.exempt(by, t)) {
         Tools.error(by, t.getName() + " can't be kicked.");
         return;
      }
      t.kick(Messages.get("tools.kick-screen", "reason", reason));
      Tools.history(t.getName(), "KICK: " + reason + " by " + by.getName());
      Tools.ok(by, t.getName() + " was kicked.");
   }

   /** Bans (null time = for good). Exempt players are refused. */
   static void ban(CommandSender by, OfflinePlayer t, String reason, Duration time) {
      String name = t.getName() == null ? "That player" : t.getName();
      if (Tools.exempt(by, t)) {
         Tools.error(by, name + " can't be banned.");
         return;
      }
      ProfileBanList bans = Bukkit.getBanList(BanListType.PROFILE);
      bans.addBan(t.getPlayerProfile(), reason, time, by.getName());
      if (t.getPlayer() != null) {
         t.getPlayer().kick(time == null
            ? Messages.get("tools.ban-screen", "reason", reason)
            : Messages.get("tools.tempban-screen", "reason", reason, "time", Tools.describe(time)));
      }
      Tools.history(t.getName(), (time == null ? "BAN: " : "TEMPBAN " + Tools.describe(time) + ": ") + reason + " by " + by.getName());
      Tools.ok(by, name + " was banned" + (time == null ? "." : " for " + Tools.describe(time) + "."));
   }

   /** The named player if they're online or have joined before; otherwise tells {@code s} and returns null. */
   private static OfflinePlayer known(CommandSender s, String name) {
      Player online = Bukkit.getPlayerExact(name);
      if (online != null) {
         return online;
      }
      OfflinePlayer t = Bukkit.getOfflinePlayer(name);
      if (!t.hasPlayedBefore()) {
         Tools.error(s, name + " has never joined this server.");
         return null;
      }
      return t;
   }

   static int spawn(Player p, EntityType type, int count) {
      int n = 0;
      for (int i = 0; i < Math.max(1, Math.min(50, count)); i++) {
         try {
            p.getWorld().spawnEntity(p.getLocation(), type);
            n++;
         } catch (RuntimeException e) {
            break;
         }
      }
      return n;
   }

   // ------------------------------------------------------------------ commands with arguments

   private void speed(CommandSender s, String[] a) {
      if (a.length < 1) {
         Tools.usage(s, "/speed <1-10> [fly|walk] [player]");
         return;
      }
      int level;
      try {
         level = Integer.parseInt(a[0]);
      } catch (NumberFormatException e) {
         Tools.usage(s, "/speed <1-10> [fly|walk] [player]");
         return;
      }
      String kind = a.length > 1 && (a[1].equalsIgnoreCase("fly") || a[1].equalsIgnoreCase("walk")) ? a[1].toLowerCase(Locale.ROOT) : null;
      String[] rest = Arrays.copyOfRange(a, kind == null ? 1 : 2, a.length);
      this.onTarget(s, rest, "speed", t -> {
         boolean fly = kind == null ? t.isFlying() : kind.equals("fly");
         if (fly) {
            t.setFlySpeed(Tools.speedValue(level));
         } else {
            t.setWalkSpeed(Tools.speedValue(level));
         }
         Tools.ok(s, (fly ? "Fly" : "Walk") + " speed set to " + Math.max(1, Math.min(10, level)) + (t != s ? " for " + t.getName() : "") + ".");
      });
   }

   private void mobspawn(CommandSender s, String[] a) {
      self(s, "mobspawn", p -> {
         if (a.length < 1) {
            new MobMenu(p, null).open();
            return;
         }
         EntityType type = null;
         for (EntityType e : EntityType.values()) {
            if (e != EntityType.UNKNOWN && e.getKey().getKey().equalsIgnoreCase(a[0])) {
               type = e;
            }
         }
         if (type == null || !type.isSpawnable()) {
            Tools.error(p, "Unknown mob: " + a[0]);
            return;
         }
         int count = 1;
         if (a.length > 1) {
            try {
               count = Integer.parseInt(a[1]);
            } catch (NumberFormatException ignored) {
               // keep 1
            }
         }
         Tools.ok(p, "Spawned " + spawn(p, type, count) + " " + Tools.pretty(type.getKey().getKey()) + ".");
      });
   }

   private void tppos(CommandSender s, String[] a) {
      self(s, "tppos", p -> {
         if (a.length < 3) {
            Tools.usage(p, "/tppos <x> <y> <z> [world]");
            return;
         }
         try {
            Location at = p.getLocation();
            World world = a.length > 3 ? Bukkit.getWorld(a[3]) : at.getWorld();
            if (world == null) {
               Tools.error(p, "No world called " + a[3] + ".");
               return;
            }
            double x = coord(a[0], at.getX());
            double y = coord(a[1], at.getY());
            double z = coord(a[2], at.getZ());
            p.teleport(new Location(world, x, y, z, at.getYaw(), at.getPitch()));
            Tools.ok(p, "Teleported to " + Math.round(x) + ", " + Math.round(y) + ", " + Math.round(z) + ".");
         } catch (NumberFormatException e) {
            Tools.usage(p, "/tppos <x> <y> <z> [world]");
         }
      });
   }

   /** A coordinate, with ~ meaning "relative to where I am". */
   static double coord(String in, double current) {
      if (in.startsWith("~")) {
         return current + (in.length() == 1 ? 0 : Double.parseDouble(in.substring(1)));
      }
      double v = Double.parseDouble(in);
      return in.contains(".") ? v : v + 0.5;
   }

   private void tpw(CommandSender s, String[] a) {
      self(s, "tpw", p -> {
         if (a.length < 1) {
            new WorldsMenu(p, null).open();
            return;
         }
         World w = Bukkit.getWorld(a[0]);
         if (w == null) {
            Tools.error(p, "No world called " + a[0] + ".");
         } else {
            p.teleport(w.getSpawnLocation());
            Tools.ok(p, "Teleported to " + w.getName() + ".");
         }
      });
   }

   private void exp(CommandSender s, String[] a) {
      if (!Tools.check(s, "exp")) {
         return;
      }
      if (a.length < 2) {
         Tools.usage(s, "/exp <show|set|give> <player> [levels]");
         return;
      }
      Player t = target(s, a, 1, false);
      if (t == null) {
         return;
      }
      String what = a[0].toLowerCase(Locale.ROOT);
      if (what.equals("show")) {
         Tools.ok(s, t.getName() + " has " + t.getLevel() + " levels (" + t.getTotalExperience() + " XP).");
         return;
      }
      int amount;
      try {
         amount = Integer.parseInt(a.length > 2 ? a[2] : "x");
      } catch (NumberFormatException e) {
         Tools.usage(s, "/exp <show|set|give> <player> <levels>");
         return;
      }
      if (what.equals("set")) {
         t.setLevel(Math.max(0, amount));
         t.setExp(0f);
      } else if (what.equals("give")) {
         t.giveExpLevels(amount);
      } else {
         Tools.usage(s, "/exp <show|set|give> <player> [levels]");
         return;
      }
      Tools.ok(s, t.getName() + " now has " + t.getLevel() + " levels.");
   }

   /** Time like 30m, 2h, 7d (or a plain number of minutes). Null when it isn't a time. */
   static Duration parseTime(String in) {
      try {
         char unit = Character.toLowerCase(in.charAt(in.length() - 1));
         long n = Character.isDigit(unit) ? Long.parseLong(in) : Long.parseLong(in.substring(0, in.length() - 1));
         return switch (unit) {
            case 's' -> Duration.ofSeconds(n);
            case 'h' -> Duration.ofHours(n);
            case 'd' -> Duration.ofDays(n);
            case 'w' -> Duration.ofDays(n * 7);
            default -> Duration.ofMinutes(n);
         };
      } catch (RuntimeException e) {
         return null;
      }
   }

   private void ban(CommandSender s, String[] a, boolean temp) {
      if (!Tools.check(s, "ban")) {
         return;
      }
      if (a.length < 1 || (temp && (a.length < 2 || parseTime(a[1]) == null))) {
         Tools.usage(s, temp ? "/tempban <player> <time like 1h, 7d> [reason]" : "/ban <player> [time like 1h, 7d] [reason]");
         return;
      }
      OfflinePlayer t = known(s, a[0]);
      if (t == null) {
         return;
      }
      Duration time = a.length > 1 ? parseTime(a[1]) : null;
      int reasonStart = time == null ? 1 : 2;
      String reason = a.length > reasonStart ? String.join(" ", Arrays.copyOfRange(a, reasonStart, a.length)) : "Banned by staff";
      ban(s, t, reason, time);
   }

   private void unban(CommandSender s, String[] a) {
      if (!Tools.check(s, "ban")) {
         return;
      }
      if (a.length < 1) {
         Tools.usage(s, "/unban <player>");
         return;
      }
      ProfileBanList bans = Bukkit.getBanList(BanListType.PROFILE);
      OfflinePlayer t = Bukkit.getOfflinePlayer(a[0]);
      if (!bans.isBanned(t.getPlayerProfile())) {
         Tools.error(s, a[0] + " isn't banned.");
         return;
      }
      bans.pardon(t.getPlayerProfile());
      Tools.history(a[0], "UNBAN by " + s.getName());
      Tools.ok(s, a[0] + " was unbanned.");
   }

   private void mute(CommandSender s, String[] a, boolean temp) {
      if (!Tools.check(s, "mute")) {
         return;
      }
      if (a.length < 1 || (temp && (a.length < 2 || parseTime(a[1]) == null))) {
         Tools.usage(s, temp ? "/tempmute <player> <time like 10m, 1h>" : "/mute <player> [time like 10m, 1h]");
         return;
      }
      OfflinePlayer t = known(s, a[0]);
      if (t == null) {
         return;
      }
      if (!temp && Tools.muted(t.getUniqueId()) && a.length == 1) {
         Tools.applyUnmute(s, t);
         return;
      }
      Duration time = a.length > 1 ? parseTime(a[1]) : null;
      Tools.applyMute(s, t, time == null ? 0 : Math.max(1, time.toMinutes()));
   }

   // ------------------------------------------------------------------ tab completion

   @Override
   public List<String> onTabComplete(CommandSender s, Command command, String label, String[] a) {
      String name = command.getName().toLowerCase(Locale.ROOT);
      String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
      List<String> options = switch (name) {
         case "speed" -> a.length == 1 ? List.of("1", "2", "3", "4", "5", "6", "7", "8", "9", "10") : a.length == 2 ? List.of("fly", "walk") : players();
         case "exp" -> a.length == 1 ? List.of("show", "set", "give") : a.length == 2 ? players() : List.of();
         case "tpw" -> Bukkit.getWorlds().stream().map(World::getName).toList();
         case "tppos" -> a.length == 4 ? Bukkit.getWorlds().stream().map(World::getName).toList() : List.of("~");
         case "repair" -> List.of("all");
         case "mobspawn" -> a.length == 1 ? Stream.of(EntityType.values()).filter(e -> e != EntityType.UNKNOWN && e.isSpawnable() && e.isAlive())
            .map(e -> e.getKey().getKey()).toList() : List.of("1", "5", "10");
         case "ban", "mute", "tempban", "tempmute" -> a.length == 1 ? players() : a.length == 2 ? List.of("30m", "1h", "1d", "7d") : List.of();
         case "unban" -> a.length == 1 ? bannedNames() : List.of();
         case "admintools", "kickall", "clearchat", "workbench", "top", "timeweather", "servermanager", "gamerules", "worldmanager" -> List.of();
         default -> a.length <= 2 ? players() : List.of();
      };
      return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(last)).limit(80).toList();
   }

   private static List<String> bannedNames() {
      List<String> names = new ArrayList<>();
      ProfileBanList bans = Bukkit.getBanList(BanListType.PROFILE);
      for (org.bukkit.BanEntry<com.destroystokyo.paper.profile.PlayerProfile> entry : bans.<org.bukkit.BanEntry<com.destroystokyo.paper.profile.PlayerProfile>>getEntries()) {
         if (entry.getBanTarget().getName() != null) {
            names.add(entry.getBanTarget().getName());
         }
      }
      return names;
   }

   private static List<String> players() {
      return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
   }
}
