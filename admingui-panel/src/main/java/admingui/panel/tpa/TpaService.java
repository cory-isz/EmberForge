package admingui.panel.tpa;

import admingui.panel.extras.CombinedPlugin;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.ClickEvent.Action;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class TpaService implements CommandExecutor, TabCompleter, Listener {
   private static final String DEFAULT_PREFIX = "&8[&bAdmin GUI Panel&8] &r";
   private static final String PERM_USE = "adminpanel.tpa";
   private static final String PERM_HERE = "adminpanel.tpa.here";
   private static final String PERM_BYPASS = "adminpanel.tpa.bypass";
   private final JavaPlugin plugin;
   private final File configFile;
   private final File toggleFile;
   private final Map<UUID, LinkedHashMap<UUID, TpaService.Request>> incoming = new HashMap<>();
   private final Map<UUID, TpaService.Warmup> warmups = new HashMap<>();
   private final Map<UUID, Long> cooldownUntil = new HashMap<>();
   private final Set<UUID> toggledOff = new HashSet<>();
   private int timeoutSeconds = 60;
   private int warmupSeconds = 3;
   private int cooldownSeconds = 30;
   private boolean cancelOnMove = true;
   private boolean cancelOnDamage = true;
   private BukkitTask expiryTask;
   private static TpaService instance;

   public static TpaService get() {
      return instance;
   }

   /** Whether this player accepts teleport requests (/tpatoggle). */
   public boolean accepting(UUID player) {
      return !this.toggledOff.contains(player);
   }

   public TpaService(JavaPlugin var1) {
      this.plugin = var1;
      this.configFile = new File(var1.getDataFolder(), "tpa.yml");
      this.toggleFile = new File(var1.getDataFolder(), "tpa-toggles.yml");
   }

   public void enable() {
      instance = this;
      this.loadConfig();
      this.loadToggles();
      String[] var1 = new String[]{"tpa", "tpahere", "tpaccept", "tpdeny", "tpacancel", "tpatoggle"};

      for (String var5 : var1) {
         PluginCommand var6 = this.plugin.getCommand(var5);
         if (var6 == null) {
            this.plugin.getLogger().warning("TPA: command /" + var5 + " is missing from plugin.yml");
         } else {
            var6.setExecutor(this);
            var6.setTabCompleter(this);
         }
      }

      Bukkit.getPluginManager().registerEvents(this, this.plugin);
      this.expiryTask = Bukkit.getScheduler().runTaskTimer(this.plugin, this::expireRequests, 20L, 20L);
   }

   public void disable() {
      if (instance == this) {
         instance = null;
      }
      if (this.expiryTask != null) {
         this.expiryTask.cancel();
      }

      for (TpaService.Warmup var2 : this.warmups.values()) {
         if (var2.task != null) {
            var2.task.cancel();
         }
      }

      this.warmups.clear();
      this.incoming.clear();
      this.saveToggles();
   }

   private void loadConfig() {
      File var1 = this.plugin.getDataFolder();
      if (!var1.exists()) {
         var1.mkdirs();
      }

      YamlConfiguration var2 = YamlConfiguration.loadConfiguration(this.configFile);
      this.timeoutSeconds = Math.max(5, var2.getInt("request-timeout-seconds", 60));
      this.warmupSeconds = Math.max(0, var2.getInt("warmup-seconds", 3));
      this.cooldownSeconds = Math.max(0, var2.getInt("cooldown-seconds", 30));
      this.cancelOnMove = var2.getBoolean("cancel-warmup-on-move", true);
      this.cancelOnDamage = var2.getBoolean("cancel-warmup-on-damage", true);
      var2.set("request-timeout-seconds", this.timeoutSeconds);
      var2.set("warmup-seconds", this.warmupSeconds);
      var2.set("cooldown-seconds", this.cooldownSeconds);
      var2.set("cancel-warmup-on-move", this.cancelOnMove);
      var2.set("cancel-warmup-on-damage", this.cancelOnDamage);

      try {
         var2.save(this.configFile);
      } catch (IOException var4) {
         this.plugin.getLogger().warning("TPA: could not save tpa.yml: " + var4.getMessage());
      }
   }

   private void loadToggles() {
      this.toggledOff.clear();
      if (this.toggleFile.exists()) {
         YamlConfiguration var1 = YamlConfiguration.loadConfiguration(this.toggleFile);
         var var2 = var1.getStringList("disabled");
         if (var2 != null) {
            for (String var4 : var2) {
               try {
                  this.toggledOff.add(UUID.fromString(var4));
               } catch (IllegalArgumentException var6) {
               }
            }
         }
      }
   }

   private void saveToggles() {
      YamlConfiguration var1 = YamlConfiguration.loadConfiguration(this.toggleFile);
      ArrayList<String> var2 = new ArrayList<>();

      for (UUID var4 : this.toggledOff) {
         var2.add(var4.toString());
      }

      var1.set("disabled", var2);

      try {
         var1.save(this.toggleFile);
      } catch (IOException var5) {
         this.plugin.getLogger().warning("TPA: could not save tpa-toggles.yml: " + var5.getMessage());
      }
   }

   private String prefix() {
      try {
         CombinedPlugin var1 = CombinedPlugin.getExtras();
         if (var1 != null) {
            String var2 = var1.prefix();
            if (var2 != null && !var2.isEmpty()) {
               return color(var2);
            }
         }
      } catch (Throwable var3) {
      }

      return color("&8[&bAdmin GUI Panel&8] &r");
   }

   private static String color(String var0) {
      return ChatColor.translateAlternateColorCodes('&', var0);
   }

   private void msg(CommandSender var1, String var2) {
      var1.sendMessage(this.prefix() + color(var2));
   }

   private void sendButtons(Player var1, String var2) {
      TextComponent var3 = new TextComponent("[ACCEPT]");
      var3.setColor(net.md_5.bungee.api.ChatColor.GREEN);
      var3.setClickEvent(new ClickEvent(Action.RUN_COMMAND, "/tpaccept " + var2));
      var3.setHoverEvent(new HoverEvent(net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT, new Text("Click to accept " + var2 + "'s request")));
      TextComponent var4 = new TextComponent("[DENY]");
      var4.setColor(net.md_5.bungee.api.ChatColor.RED);
      var4.setClickEvent(new ClickEvent(Action.RUN_COMMAND, "/tpdeny " + var2));
      var4.setHoverEvent(new HoverEvent(net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT, new Text("Click to deny " + var2 + "'s request")));
      ArrayList<BaseComponent> var5 = new ArrayList<>();
      addAll(var5, TextComponent.fromLegacyText(this.prefix()));
      var5.add(var3);
      var5.add(new TextComponent("  "));
      var5.add(var4);
      addAll(var5, TextComponent.fromLegacyText(color("  &7(expires in " + this.timeoutSeconds + "s)")));

      try {
         var1.spigot().sendMessage(var5.toArray(new BaseComponent[0]));
      } catch (Throwable var7) {
         this.msg(var1, "&7Type &a/tpaccept " + var2 + " &7or &c/tpdeny " + var2 + "&7.");
      }
   }

   private static void addAll(List<BaseComponent> var0, BaseComponent[] var1) {
      if (var1 != null) {
         for (BaseComponent var5 : var1) {
            var0.add(var5);
         }
      }
   }

   @Override
   public boolean onCommand(CommandSender var1, Command var2, String var3, String[] var4) {
      if (!(var1 instanceof Player var5)) {
         var1.sendMessage("Only players can use teleport requests.");
         return true;
      } else if (!var5.hasPermission("adminpanel.tpa")) {
         this.msg(var5, "&cYou don't have permission to use teleport requests.");
         return true;
      } else {
         String var6 = var2.getName().toLowerCase(Locale.ROOT);
         switch (var6) {
            case "tpa":
               return this.request(var5, var4, false);
            case "tpahere":
               if (!var5.hasPermission("adminpanel.tpa.here")) {
                  this.msg(var5, "&cYou don't have permission to use /tpahere.");
                  return true;
               }

               return this.request(var5, var4, true);
            case "tpaccept":
               return this.respond(var5, var4, true);
            case "tpdeny":
               return this.respond(var5, var4, false);
            case "tpacancel":
               return this.cancel(var5, var4);
            case "tpatoggle":
               return this.toggle(var5);
            default:
               return false;
         }
      }
   }

   private boolean request(Player var1, String[] var2, boolean var3) {
      String var4 = var3 ? "/tpahere <player>" : "/tpa <player>";
      if (var2.length < 1) {
         this.msg(var1, "&cUsage: &f" + var4);
         return true;
      } else {
         Player var5 = Bukkit.getPlayerExact(var2[0]);
         if (var5 != null && admingui.panel.essentials.VanishService.hiddenFrom(var1, var5)) {
            var5 = null; // vanished players look offline
         }
         if (var5 != null && var5.isOnline()) {
            if (var5.getUniqueId().equals(var1.getUniqueId())) {
               this.msg(var1, "&cYou can't send a teleport request to yourself.");
               return true;
            } else if (this.toggledOff.contains(var5.getUniqueId())) {
               this.msg(var1, "&f" + var5.getName() + " &cis not accepting teleport requests.");
               return true;
            } else {
               long var6 = this.cooldownLeft(var1);
               if (var6 > 0L) {
                  this.msg(var1, "&cYou must wait &f" + var6 + "s &cbefore sending another request.");
                  return true;
               } else {
                  var var8 = this.incoming.computeIfAbsent(var5.getUniqueId(), var0 -> new LinkedHashMap<>());
                  TpaService.Request var9 = (TpaService.Request)var8.get(var1.getUniqueId());
                  if (var9 != null && var9.here == var3) {
                     this.msg(var1, "&cYou already have a pending request to &f" + var5.getName() + "&c.");
                     return true;
                  } else {
                     this.removeOutgoing(var1.getUniqueId());
                     var8 = this.incoming.computeIfAbsent(var5.getUniqueId(), var0 -> new LinkedHashMap<>());
                     long var10 = System.currentTimeMillis() + this.timeoutSeconds * 1000L;
                     var8.put(var1.getUniqueId(), new TpaService.Request(var1.getUniqueId(), var5.getUniqueId(), var3, var10));
                     if (var3) {
                        this.msg(var1, "&aRequest sent: asked &f" + var5.getName() + " &ato teleport to you. &7(/tpacancel to cancel)");
                        this.msg(var5, "&f" + var1.getName() + " &ewants you to teleport to them.");
                     } else {
                        this.msg(var1, "&aRequest sent to &f" + var5.getName() + "&a. &7(/tpacancel to cancel)");
                        this.msg(var5, "&f" + var1.getName() + " &ewants to teleport to you.");
                     }

                     this.sendButtons(var5, var1.getName());
                     return true;
                  }
               }
            }
         } else {
            this.msg(var1, "&cPlayer &f" + var2[0] + " &cis not online.");
            return true;
         }
      }
   }

   private boolean respond(Player var1, String[] var2, boolean var3) {
      var var4 = this.incoming.get(var1.getUniqueId());
      if (var4 != null && !var4.isEmpty()) {
         TpaService.Request var5 = null;
         if (var2.length >= 1) {
            for (TpaService.Request var7 : var4.values()) {
               Player var8 = playerOf(var7.sender);
               if (var8 != null && var8.getName().equalsIgnoreCase(var2[0])) {
                  var5 = var7;
                  break;
               }
            }

            if (var5 == null) {
               this.msg(var1, "&cYou have no pending request from &f" + var2[0] + "&c.");
               return true;
            }
         } else {
            for (TpaService.Request var11 : var4.values()) {
               var5 = var11;
            }
         }

         var4.remove(var5.sender);
         if (var4.isEmpty()) {
            this.incoming.remove(var1.getUniqueId());
         }

         Player var10 = playerOf(var5.sender);
         if (var10 == null) {
            this.msg(var1, "&cThat player is no longer online.");
            return true;
         } else if (!var3) {
            this.msg(var1, "&7Denied &f" + var10.getName() + "&7's teleport request.");
            this.msg(var10, "&f" + var1.getName() + " &cdenied your teleport request.");
            return true;
         } else {
            Player var12 = var5.here ? var1 : var10;
            Player var13 = var5.here ? var10 : var1;
            this.msg(var1, "&aAccepted &f" + var10.getName() + "&a's teleport request.");
            this.msg(var10, "&f" + var1.getName() + " &aaccepted your teleport request.");
            this.startWarmup(var12, var13, var10);
            return true;
         }
      } else {
         this.msg(var1, "&cYou have no pending teleport requests.");
         return true;
      }
   }

   private boolean cancel(Player var1, String[] var2) {
      boolean var3 = false;
      Iterator var4 = this.incoming.entrySet().iterator();

      while (var4.hasNext()) {
         Entry var5 = (Entry)var4.next();
         TpaService.Request var6 = (TpaService.Request)((LinkedHashMap)var5.getValue()).get(var1.getUniqueId());
         if (var6 != null) {
            Player var7 = playerOf(var6.target);
            if (var2.length < 1 || var7 != null && var7.getName().equalsIgnoreCase(var2[0])) {
               ((LinkedHashMap)var5.getValue()).remove(var1.getUniqueId());
               if (((LinkedHashMap)var5.getValue()).isEmpty()) {
                  var4.remove();
               }

               var3 = true;
               if (var7 != null) {
                  this.msg(var7, "&f" + var1.getName() + " &7cancelled their teleport request.");
               }
            }
         }
      }

      var4 = this.warmups.values().iterator();

      while (var4.hasNext()) {
         TpaService.Warmup var9 = (TpaService.Warmup)var4.next();
         if (var9.requester.equals(var1.getUniqueId())) {
            if (var9.task != null) {
               var9.task.cancel();
            }

            var4.remove();
            var3 = true;
            Player var10 = playerOf(var9.mover);
            if (var10 != null && !var10.getUniqueId().equals(var1.getUniqueId())) {
               this.msg(var10, "&7The teleport was cancelled.");
            }
         }
      }

      this.msg(var1, var3 ? "&7Teleport request cancelled." : "&cYou have no outgoing teleport request.");
      return true;
   }

   public boolean toggle(Player var1) {
      UUID var2 = var1.getUniqueId();
      if (this.toggledOff.remove(var2)) {
         this.msg(var1, "&aYou are now accepting teleport requests.");
      } else {
         this.toggledOff.add(var2);
         var var3 = this.incoming.remove(var2);
         if (var3 != null) {
            for (TpaService.Request var5 : var3.values()) {
               Player var6 = playerOf(var5.sender);
               if (var6 != null) {
                  this.msg(var6, "&f" + var1.getName() + " &cis no longer accepting teleport requests.");
               }
            }
         }

         this.msg(var1, "&cYou are no longer accepting teleport requests. &7(/tpatoggle to turn back on)");
      }

      this.saveToggles();
      return true;
   }

   private void startWarmup(Player var1, Player var2, Player var3) {
      TpaService.Warmup var4 = this.warmups.remove(var1.getUniqueId());
      if (var4 != null && var4.task != null) {
         var4.task.cancel();
      }

      boolean var5 = this.warmupSeconds <= 0 || var1.hasPermission("adminpanel.tpa.bypass");
      if (var5) {
         this.finishTeleport(var1.getUniqueId(), var2.getUniqueId(), var3.getUniqueId());
      } else {
         TpaService.Warmup var6 = new TpaService.Warmup(var1.getUniqueId(), var2.getUniqueId(), var3.getUniqueId(), var1.getLocation());
         this.warmups.put(var1.getUniqueId(), var6);
         String var7 = this.cancelOnMove ? " &7Don't move." : "";
         this.msg(var1, "&eTeleporting in &f" + this.warmupSeconds + "s&e." + var7);
         var6.task = Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
            TpaService.Warmup var2x = this.warmups.get(var6.mover);
            if (var2x == var6) {
               this.warmups.remove(var6.mover);
               this.finishTeleport(var6.mover, var6.destination, var6.requester);
            }
         }, this.warmupSeconds * 20L);
      }
   }

   private void finishTeleport(UUID var1, UUID var2, UUID var3) {
      Player var4 = playerOf(var1);
      Player var5 = playerOf(var2);
      if (var4 != null && var5 != null) {
         boolean var6;
         try {
            var6 = var4.teleport(var5.getLocation());
         } catch (Throwable var8) {
            var6 = false;
         }

         if (!var6) {
            this.msg(var4, "&cTeleport failed. &7(Are you in combat?)");
            if (!var5.getUniqueId().equals(var4.getUniqueId())) {
               this.msg(var5, "&cThe teleport did not go through.");
            }
         } else {
            this.msg(var4, "&aTeleported to &f" + var5.getName() + "&a.");
            this.msg(var5, "&f" + var4.getName() + " &ateleported to you.");
            Player var7 = playerOf(var3);
            if (var7 != null && this.cooldownSeconds > 0 && !var7.hasPermission("adminpanel.tpa.bypass")) {
               this.cooldownUntil.put(var3, System.currentTimeMillis() + this.cooldownSeconds * 1000L);
            }
         }
      } else {
         if (var4 != null) {
            this.msg(var4, "&cTeleport cancelled: the other player went offline.");
         }

         if (var5 != null) {
            this.msg(var5, "&cTeleport cancelled: the other player went offline.");
         }
      }
   }

   private void cancelWarmup(UUID var1, String var2) {
      TpaService.Warmup var3 = this.warmups.remove(var1);
      if (var3 != null) {
         if (var3.task != null) {
            var3.task.cancel();
         }

         Player var4 = playerOf(var3.mover);
         Player var5 = playerOf(var3.destination);
         if (var4 != null) {
            this.msg(var4, "&cTeleport cancelled: " + var2);
         }

         if (var5 != null && !var5.getUniqueId().equals(var3.mover)) {
            this.msg(var5, "&7" + (var4 != null ? var4.getName() : "The other player") + "'s teleport was cancelled.");
         }
      }
   }

   @EventHandler
   public void onMove(PlayerMoveEvent var1) {
      if (this.cancelOnMove && !this.warmups.isEmpty()) {
         TpaService.Warmup var2 = this.warmups.get(var1.getPlayer().getUniqueId());
         if (var2 != null) {
            Location var3 = var1.getTo();
            if (var3 != null) {
               if (var3.getBlockX() != var2.bx || var3.getBlockY() != var2.by || var3.getBlockZ() != var2.bz) {
                  this.cancelWarmup(var2.mover, "you moved.");
               }
            }
         }
      }
   }

   @EventHandler
   public void onDamage(EntityDamageEvent var1) {
      if (this.cancelOnDamage && !this.warmups.isEmpty()) {
         if (var1.getEntity() instanceof Player) {
            Player var2 = (Player)var1.getEntity();
            if (this.warmups.containsKey(var2.getUniqueId())) {
               this.cancelWarmup(var2.getUniqueId(), "you took damage.");
            }
         }
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent var1) {
      UUID var2 = var1.getPlayer().getUniqueId();
      String var3 = var1.getPlayer().getName();
      var var4 = this.incoming.remove(var2);
      if (var4 != null) {
         for (TpaService.Request var6 : var4.values()) {
            Player var7 = playerOf(var6.sender);
            if (var7 != null) {
               this.msg(var7, "&7Your teleport request to &f" + var3 + " &7was cancelled (they left).");
            }
         }
      }

      Iterator var8 = this.incoming.entrySet().iterator();

      while (var8.hasNext()) {
         Entry var10 = (Entry)var8.next();
         if (((LinkedHashMap)var10.getValue()).remove(var2) != null) {
            Player var13 = playerOf((UUID)var10.getKey());
            if (var13 != null) {
               this.msg(var13, "&7" + var3 + "'s teleport request was cancelled (they left).");
            }
         }

         if (((LinkedHashMap)var10.getValue()).isEmpty()) {
            var8.remove();
         }
      }

      this.cancelWarmup(var2, "you left.");
      ArrayList<UUID> var9 = new ArrayList<>();

      for (TpaService.Warmup var14 : this.warmups.values()) {
         if (var14.destination.equals(var2)) {
            var9.add(var14.mover);
         }
      }

      for (UUID var15 : var9) {
         this.cancelWarmup(var15, "the other player left.");
      }
   }

   private void expireRequests() {
      if (!this.incoming.isEmpty()) {
         long var1 = System.currentTimeMillis();
         Iterator var3 = this.incoming.entrySet().iterator();

         while (var3.hasNext()) {
            Entry var4 = (Entry)var3.next();
            Iterator var5 = ((LinkedHashMap)var4.getValue()).values().iterator();

            while (var5.hasNext()) {
               TpaService.Request var6 = (TpaService.Request)var5.next();
               if (var6.expiresAt <= var1) {
                  var5.remove();
                  Player var7 = playerOf(var6.sender);
                  Player var8 = playerOf(var6.target);
                  if (var7 != null) {
                     this.msg(var7, "&7Your teleport request to &f" + (var8 != null ? var8.getName() : "that player") + " &7expired.");
                  }

                  if (var8 != null) {
                     this.msg(var8, "&7The teleport request from &f" + (var7 != null ? var7.getName() : "that player") + " &7expired.");
                  }
               }
            }

            if (((LinkedHashMap)var4.getValue()).isEmpty()) {
               var3.remove();
            }
         }
      }
   }

   private void removeOutgoing(UUID var1) {
      Iterator var2 = this.incoming.entrySet().iterator();

      while (var2.hasNext()) {
         Entry var3 = (Entry)var2.next();
         ((LinkedHashMap)var3.getValue()).remove(var1);
         if (((LinkedHashMap)var3.getValue()).isEmpty()) {
            var2.remove();
         }
      }
   }

   private long cooldownLeft(Player var1) {
      if (var1.hasPermission("adminpanel.tpa.bypass")) {
         return 0L;
      } else {
         Long var2 = this.cooldownUntil.get(var1.getUniqueId());
         if (var2 == null) {
            return 0L;
         } else {
            long var3 = (var2 - System.currentTimeMillis() + 999L) / 1000L;
            if (var3 <= 0L) {
               this.cooldownUntil.remove(var1.getUniqueId());
               return 0L;
            } else {
               return var3;
            }
         }
      }
   }

   private static Player playerOf(UUID var0) {
      for (Player var2 : Bukkit.getOnlinePlayers()) {
         if (var2.getUniqueId().equals(var0)) {
            return var2;
         }
      }

      return null;
   }

   @Override
   public List<String> onTabComplete(CommandSender var1, Command var2, String var3, String[] var4) {
      ArrayList var5 = new ArrayList();
      if (var1 instanceof Player && var4.length == 1) {
         Player var6 = (Player)var1;
         String var7 = var4[0].toLowerCase(Locale.ROOT);
         String var8 = var2.getName().toLowerCase(Locale.ROOT);
         ArrayList<String> var9 = new ArrayList<>();
         switch (var8) {
            case "tpa":
            case "tpahere":
               for (Player var20 : Bukkit.getOnlinePlayers()) {
                  if (!var20.getUniqueId().equals(var6.getUniqueId())) {
                     var9.add(var20.getName());
                  }
               }
               break;
            case "tpaccept":
            case "tpdeny":
               var var17 = this.incoming.get(var6.getUniqueId());
               if (var17 != null) {
                  for (UUID var21 : var17.keySet()) {
                     Player var22 = playerOf(var21);
                     if (var22 != null) {
                        var9.add(var22.getName());
                     }
                  }
               }
               break;
            case "tpacancel":
               for (var var13 : this.incoming.values()) {
                  TpaService.Request var14 = (TpaService.Request)var13.get(var6.getUniqueId());
                  if (var14 != null) {
                     Player var15 = playerOf(var14.target);
                     if (var15 != null) {
                        var9.add(var15.getName());
                     }
                  }
               }
         }

         for (String var16 : var9) {
            if (var16.toLowerCase(Locale.ROOT).startsWith(var7)) {
               var5.add(var16);
            }
         }

         return var5;
      } else {
         return var5;
      }
   }

   private static final class Request {
      final UUID sender;
      final UUID target;
      final boolean here;
      final long expiresAt;

      Request(UUID var1, UUID var2, boolean var3, long var4) {
         this.sender = var1;
         this.target = var2;
         this.here = var3;
         this.expiresAt = var4;
      }
   }

   private static final class Warmup {
      final UUID mover;
      final UUID destination;
      final UUID requester;
      final int bx;
      final int by;
      final int bz;
      BukkitTask task;

      Warmup(UUID var1, UUID var2, UUID var3, Location var4) {
         this.mover = var1;
         this.destination = var2;
         this.requester = var3;
         this.bx = var4.getBlockX();
         this.by = var4.getBlockY();
         this.bz = var4.getBlockZ();
      }
   }
}
