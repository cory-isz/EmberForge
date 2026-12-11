package admingui.panel.suite;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class SuiteCommands implements CommandExecutor {
   private final JavaPlugin plugin;
   private final StaffService staff;
   private final WarpService warps;
   private final JailService jail;
   private final KitService kits;
   private final ModService mod;
   private final UtilityService util;
   private final BroadcastService broadcasts;
   private final RulesService rules;
   private final AntiStealService antiSteal;
   private final DiscordService discord;
   private final MaintenanceService maintenance;
   private final CaseService cases;
   private final LiveService live;

   public SuiteCommands(
      JavaPlugin var1,
      StaffService var2,
      WarpService var3,
      JailService var4,
      KitService var5,
      ModService var6,
      UtilityService var7,
      BroadcastService var8,
      RulesService var9,
      AntiStealService var10,
      DiscordService var11,
      MaintenanceService var12,
      CaseService var13,
      LiveService var14
   ) {
      this.plugin = var1;
      this.staff = var2;
      this.warps = var3;
      this.jail = var4;
      this.kits = var5;
      this.mod = var6;
      this.util = var7;
      this.broadcasts = var8;
      this.rules = var9;
      this.antiSteal = var10;
      this.discord = var11;
      this.maintenance = var12;
      this.cases = var13;
      this.live = var14;
   }

   public void register() {
      final List<String> var1 = Arrays.asList(
         "staffmode",
         "staffchat",
         "stafftp",
         "watch",
         "invsee",
         "warp",
         "setwarp",
         "delwarp",
         "jail",
         "unjail",
         "setjail",
         "skit",
         "suitekit",
         "kick",
         "clear",
         "history",
         "echest",
         "craft",
         "anvil",
         "heal",
         "hat",
         "flyspeed",
         "repairitems",
         "gm",
         "broadcast",
         "rules",
         "discord",
         "steal",
         "deepscan",
         "resetseason",
         "maintenance",
         "case",
         "timeline",
         "trust",
         "live"
      );

      for (String var3 : var1) {
         try {
            PluginCommand var4 = this.plugin.getCommand(var3);
            if (var4 != null) {
               var4.setExecutor(this);
            }
         } catch (Throwable var5) {
            this.plugin.getLogger().warning("Suite bind /" + var3 + ": " + var5.getMessage());
         }
      }

      Bukkit.getPluginManager().registerEvents(new Listener() {
         @EventHandler(
            priority = EventPriority.LOWEST
         )
         public void onCmd(PlayerCommandPreprocessEvent var1x) {
            if (var1x.isCancelled()) {
               return; // already blocked (staff mode lock, login, jail, ...)
            }
            String var2 = var1x.getMessage().substring(1).trim();
            String[] var3 = var2.split("\\s+");
            if (var3.length != 0) {
               String var4 = var3[0].toLowerCase(Locale.ROOT);
               if (var4.contains(":")) {
                  var4 = var4.substring(var4.indexOf(58) + 1);
               }

               if (var1.contains(var4) || var4.equals("kit")) {
                  if (SuiteCommands.this.plugin.getCommand(var4) == null) {
                     var1x.setCancelled(true);
                     String[] var5x = var3.length > 1 ? Arrays.copyOfRange(var3, 1, var3.length) : new String[0];
                     SuiteCommands.this.handle(var1x.getPlayer(), var4, var5x);
                  }
               }
            }
         }
      }, this.plugin);
   }

   @Override
   public boolean onCommand(CommandSender var1, Command var2, String var3, String[] var4) {
      if (var1 instanceof Player var5) {
         return this.handle(var5, var2.getName().toLowerCase(Locale.ROOT), var4);
      } else {
         var1.sendMessage("Players only.");
         return true;
      }
   }

   /**
    * Who may use each command that used to have no check at all. Commands not listed here
    * either check inside their service (jail, warps, kits, ...) or are open to everyone (rules, discord, live).
    */
   static boolean allowed(Player p, String command, String[] args) {
      boolean staff = p.isOp() || p.hasPermission("adminpanel.staff") || p.hasPermission("adminpanel.admin");
      return switch (command) {
         case "stafftp", "history", "case", "timeline", "trust" -> staff;
         case "heal" -> admingui.panel.admin.Tools.can(p, "heal");
         case "gm" -> p.hasPermission("adminpanel.gm")
            || admingui.panel.admin.Tools.can(p, "gamemode")
               && (args.length < 2 || args[1].equalsIgnoreCase(p.getName()) || admingui.panel.admin.Tools.can(p, "gamemode.others"));
         case "repairitems" -> admingui.panel.admin.Tools.can(p, "repair");
         case "flyspeed" -> admingui.panel.admin.Tools.can(p, "speed");
         case "echest" -> admingui.panel.admin.Tools.can(p, "enderchest");
         case "craft" -> admingui.panel.admin.Tools.can(p, "workbench");
         case "hat", "anvil" -> staff || p.hasPermission("adminpanel." + command);
         case "unjail" -> p.isOp() || p.hasPermission("adminpanel.jail");
         // clearing your own inventory stays open; clearing someone else's is checked in ModService,
         // but an offline target skipped that check
         case "clear" -> args.length == 0 || args[0].equalsIgnoreCase(p.getName()) || p.isOp() || p.hasPermission("adminpanel.clear");
         default -> true;
      };
   }

   private boolean handle(Player var1, String var2, String[] var3) {
      if (!allowed(var1, var2, var3)) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&cNo permission."));
         return true;
      }
      if (StaffModeLock.blocksCommand(var1, var2 + " " + String.join(" ", var3))) {
         admingui.panel.text.Messages.send(var1, "staff-mode-only");
         return true;
      }

      switch (var2) {
         case "staffmode":
            this.staff.toggleStaffMode(var1);
            break;
         case "staffchat":
            if (var3.length > 0) {
               this.staff.sendStaffChat(var1, String.join(" ", var3));
            } else {
               this.staff.toggleStaffChat(var1);
            }
            break;
         case "stafftp":
            if (var3.length < 1) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&e/stafftp <player>"));
               return true;
            }

            Player var24 = Bukkit.getPlayerExact(var3[0]);
            if (var24 == null) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&cOffline."));
               return true;
            }

            for (Player var30 : Bukkit.getOnlinePlayers()) {
               if (this.staff.isStaff(var30)) {
                  var30.sendMessage(StaffService.prefix() + StaffService.color("&cEmergency from &f" + var1.getName() + " &cat &f" + var24.getName()));
                  var30.teleport(var24);
               }
            }
            break;
         case "watch":
            if (var3.length < 1) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&e/watch <player>"));
               return true;
            }

            Player var23 = Bukkit.getPlayerExact(var3[0]);
            if (var23 == null) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&cOffline."));
               return true;
            }

            this.staff.watch(var1, var23);
            break;
         case "invsee":
            if (var3.length < 1) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&e/invsee <player> [ender]"));
               return true;
            }

            Player var22 = Bukkit.getPlayerExact(var3[0]);
            if (var22 == null) {
               var1.sendMessage(
                  StaffService.prefix() + StaffService.color("&cPlayer offline. Inventory view requires them online. Use &f/clear <name> &cto queue clear.")
               );
               return true;
            }

            if (var3.length >= 2 && var3[1].equalsIgnoreCase("ender")) {
               this.staff.invseeEnder(var1, var22);
            } else {
               this.staff.invsee(var1, var22);
            }
            break;
         case "warp":
            if (var3.length == 0) {
               this.warps.openGui(var1);
            } else {
               this.warps.warp(var1, var3[0]);
            }
            break;
         case "setwarp":
            if (var3.length < 1) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&e/setwarp <name>"));
               return true;
            }

            this.warps.setWarp(var1, var3[0]);
            break;
         case "delwarp":
            if (var3.length < 1) {
               return true;
            }

            this.warps.delWarp(var1, var3[0]);
            break;
         case "setjail":
            this.jail.setJailLoc(var1);
            break;
         case "jail":
            if (var3.length < 1) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&e/jail <player> [minutes] [reason...]"));
               return true;
            }

            Player var21 = Bukkit.getPlayerExact(var3[0]);
            if (var21 == null) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&cOffline."));
               return true;
            }

            long var27 = 10L;
            if (var3.length >= 2) {
               try {
                  var27 = Long.parseLong(var3[1]);
               } catch (Exception var12) {
               }
            }

            String var31 = var3.length >= 3 ? String.join(" ", Arrays.copyOfRange(var3, 2, var3.length)) : "Jailed";
            this.jail.jail(var1, var21, var27, var31);
            break;
         case "unjail":
            if (var3.length < 1) {
               return true;
            }

            Player var20 = Bukkit.getPlayerExact(var3[0]);
            if (var20 == null) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&cOffline."));
               return true;
            }

            this.jail.unjail(var1, var20);
            break;
         case "skit":
         case "suitekit":
            if (var3.length == 0) {
               this.kits.openGui(var1);
               return true;
            }

            if (var3[0].equalsIgnoreCase("create") && var3.length >= 2) {
               long var19 = 60L;
               if (var3.length >= 3) {
                  try {
                     var19 = Long.parseLong(var3[2]);
                  } catch (Exception var11) {
                  }
               }

               this.kits.create(var1, var3[1], var19, var3.length >= 4 ? var3[3] : "");
            } else if (var3[0].equalsIgnoreCase("delete") && var3.length >= 2) {
               this.kits.delete(var1, var3[1]);
            } else {
               this.kits.claim(var1, var3[0]);
            }
            break;
         case "kick":
            if (var3.length < 1) {
               admingui.panel.admin.Tools.usage(var1, "/kick <player> [reason]");
               return true;
            }

            Player var18 = Bukkit.getPlayerExact(var3[0]);
            if (var18 == null || admingui.panel.essentials.VanishService.hiddenFrom(var1, var18)) {
               admingui.panel.text.Messages.send(var1, "player-offline");
               return true;
            }

            String var26 = var3.length >= 2 ? String.join(" ", Arrays.copyOfRange(var3, 1, var3.length)) : "Kicked";
            this.mod.kick(var1, var18, var26);
            break;
         case "clear":
            if (var3.length == 0) {
               this.mod.clearInv(var1, var1);
            } else {
               Player var17 = Bukkit.getPlayerExact(var3[0]);
               if (var17 != null) {
                  this.mod.clearInv(var1, var17);
               } else {
                  this.mod.clearOffline(var1, var3[0]);
               }
            }
            break;
         case "history":
            if (var3.length < 1) {
               return true;
            }

            this.mod.showHistory(var1, var3[0]);
            break;
         case "echest":
            this.util.echest(var1);
            break;
         case "craft":
            this.util.craft(var1);
            break;
         case "anvil":
            this.util.anvil(var1);
            break;
         case "heal":
            Player var16 = var3.length >= 1 ? Bukkit.getPlayerExact(var3[0]) : var1;
            if (var16 == null) {
               return true;
            }

            this.util.heal(var1, var16);
            break;
         case "hat":
            this.util.hat(var1);
            break;
         case "flyspeed":
            float var15 = 0.2F;
            if (var3.length >= 1) {
               try {
                  var15 = Float.parseFloat(var3[0]);
               } catch (Exception var10) {
               }
            }

            this.util.flySpeed(var1, var15);
            break;
         case "repairitems":
            this.util.repair(var1);
            break;
         case "gm":
            if (var3.length < 1) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&e/gm <survival|creative|adventure|spectator> [player]"));
               return true;
            }

            GameMode var14;
            try {
               var14 = GameMode.valueOf(var3[0].toUpperCase(Locale.ROOT));
            } catch (Exception var13) {
               String var29 = var3[0].toLowerCase(Locale.ROOT);

               var14 = switch (var29) {
                  case "0", "s", "survival" -> GameMode.SURVIVAL;
                  case "1", "c", "creative" -> GameMode.CREATIVE;
                  case "2", "a", "adventure" -> GameMode.ADVENTURE;
                  case "3", "sp", "spectator" -> GameMode.SPECTATOR;
                  default -> null;
               };
            }

            if (var14 == null) {
               return true;
            }

            Player var25 = var3.length >= 2 ? Bukkit.getPlayerExact(var3[1]) : var1;
            if (var25 == null) {
               return true;
            }

            this.util.gm(var1, var25, var14);
            break;
         case "broadcast":
            if (var3.length == 0) {
               return true;
            }

            this.broadcasts.broadcast(var1, String.join(" ", var3));
            break;
         case "rules":
            if (var3.length >= 1 && var3[0].equalsIgnoreCase("add") && var3.length >= 2) {
               this.rules.add(var1, String.join(" ", Arrays.copyOfRange(var3, 1, var3.length)));
            } else if (var3.length >= 1 && var3[0].equalsIgnoreCase("clear")) {
               this.rules.clear(var1);
            } else {
               this.rules.show(var1);
            }
            break;
         case "discord":
            if (var3.length >= 2 && var3[0].equalsIgnoreCase("set")) {
               this.discord.setInvite(var1, var3[1]);
            } else if (var3.length >= 1 && var3[0].equalsIgnoreCase("status")) {
               this.discord.status(var1);
            } else {
               this.discord.showInvite(var1);
            }
            break;
         case "steal":
            if (var3.length >= 2 && var3[0].equalsIgnoreCase("setpin")) {
               this.antiSteal.setPin(var1, var3[1]);
            } else if (var3.length >= 2 && var3[0].equalsIgnoreCase("unlock")) {
               this.antiSteal.unlock(var1, var3[1]);
            } else if (var3.length >= 1 && var3[0].equalsIgnoreCase("clearpin")) {
               this.antiSteal.clearPin(var1);
            } else if (var3.length >= 1 && var3[0].equalsIgnoreCase("claim")) {
               this.antiSteal.toggleClaim(var1);
            } else {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&e/steal setpin|unlock|clearpin|claim"));
            }
            break;
         case "deepscan":
            if (!var1.isOp() && !var1.hasPermission("adminpanel.admin")) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&cNo permission."));
               return true;
            }

            var1.sendMessage(StaffService.prefix() + StaffService.color("&eDeep scan:"));
            var1.sendMessage(StaffService.color("&7Online: &f" + Bukkit.getOnlinePlayers().size()));
            var1.sendMessage(StaffService.color("&7Warps: &f" + SuiteBootstrap.data().listWarps().size()));
            var1.sendMessage(StaffService.color("&7Kits: &f" + SuiteBootstrap.data().listKits().size()));
            int var6 = 0;

            for (Player var8 : Bukkit.getOnlinePlayers()) {
               if (SuiteBootstrap.data().isJailed(var8.getUniqueId())) {
                  var6++;
               }
            }

            var1.sendMessage(StaffService.color("&7Jailed online: &f" + var6));
            var1.sendMessage(StaffService.color("&7Plugins: &f" + Bukkit.getPluginManager().getPlugins().length));
            var1.sendMessage(StaffService.prefix() + StaffService.color("&aScan complete."));
            break;
         case "maintenance":
            if (!var1.isOp() && !var1.hasPermission("adminpanel.admin")) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&cNo permission."));
               return true;
            }

            if (var3.length >= 1 && var3[0].equalsIgnoreCase("on")) {
               this.maintenance.setEnabled(true);
            } else if (var3.length >= 1 && var3[0].equalsIgnoreCase("off")) {
               this.maintenance.setEnabled(false);
            } else {
               this.maintenance.setEnabled(!this.maintenance.isEnabled());
            }
            break;
         case "case":
            if (var3.length < 2) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&e/case <player> <note...> &7or &e/case view <player>"));
               return true;
            }

            if (var3[0].equalsIgnoreCase("view") && var3.length >= 2) {
               this.cases.show(var1, var3[1]);
            } else {
               this.cases.add(var1, var3[0], String.join(" ", Arrays.copyOfRange(var3, 1, var3.length)));
            }
            break;
         case "timeline":
            if (var3.length < 1) {
               return true;
            }

            this.cases.timeline(var1, var3[0]);
            break;
         case "trust":
            var1.sendMessage(StaffService.prefix() + StaffService.color("&eTrust snapshot:"));
            var1.sendMessage(StaffService.color("&7Online staff: &f" + Bukkit.getOnlinePlayers().stream().filter(this.staff::isStaff).count()));
            var1.sendMessage(StaffService.color("&7Use &f/timeline <player> &7and &f/history <player>"));
            break;
         case "live":
            this.live.toggle(var1);
            break;
         case "resetseason":
            if (!var1.isOp()) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&cOwner only."));
               return true;
            }

            if (var3.length < 1 || !var3[0].equalsIgnoreCase("confirm")) {
               var1.sendMessage(StaffService.prefix() + StaffService.color("&cThis clears warps, kits, jail, history. Type &f/resetseason confirm"));
               return true;
            }

            SuiteBootstrap.data().listWarps().forEach(var0 -> SuiteBootstrap.data().delWarp(var0));
            SuiteBootstrap.data().listKits().forEach(var0 -> SuiteBootstrap.data().deleteKit(var0));
            var1.sendMessage(StaffService.prefix() + StaffService.color("&aSeason data wiped (warps/kits). Restart recommended."));
            break;
         default:
            return false;
      }

      return true;
   }
}
