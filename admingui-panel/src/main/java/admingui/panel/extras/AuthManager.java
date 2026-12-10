package admingui.panel.extras;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public class AuthManager implements Listener, CommandExecutor {
   private final CombinedPlugin plugin;
   private final DataStore data;
   private final Set<UUID> authenticated = new HashSet<>();
   private final Map<UUID, Integer> attempts = new HashMap<>();
   private final Map<UUID, Long> lockedUntil = new HashMap<>();
   private final Map<UUID, GameMode> savedModes = new HashMap<>();
   private final Set<UUID> hashing = new HashSet<>();
   private static final Set<String> AUTH_COMMANDS = Set.of("login", "register", "logout", "changepassword", "changepass");
   private static final Set<String> ALWAYS_ALLOWED = Set.of(
      "login",
      "register",
      "logout",
      "changepassword",
      "changepass",
      "admin",
      "admintools",
      "at",
      "panel",
      "apanel",
      "adminpanel",
      "adminguipanel",
      "agpanel",
      "help",
      "spawn",
      "lobby",
      "hub",
      "msg",
      "tell",
      "r",
      "reply",
      // no /home or /sethome: before login that would let someone using another player's name reach their homes
      "rtp",
      "kit",
      "kits",
      "setlobby"
   );

   public AuthManager(CombinedPlugin var1, DataStore var2) {
      this.plugin = var1;
      this.data = var2;
   }

   public void registerCommands() {
      PluginCommand admin = this.plugin.getCommand("authadmin");
      if (admin != null) {
         admin.setExecutor((sender, command, label, args) -> this.handleAdmin(sender, args));
         admin.setTabCompleter((sender, command, label, args) -> {
            List<String> options = new java.util.ArrayList<>();
            if (args.length == 1) {
               options.addAll(List.of("forcelogin", "resetpassword", "status"));
            } else if (args.length == 2) {
               Bukkit.getOnlinePlayers().forEach(player -> options.add(player.getName()));
            }
            String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
            options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
            return options;
         });
      }
      if (!this.isEnabled()) {
         this.plugin.getLogger().info("Panel auth disabled — leaving /login /register for other plugins.");
      } else {
         for (String var2 : List.of("login", "register", "logout", "changepassword")) {
            try {
               PluginCommand var3 = this.plugin.getCommand(var2);
               if (var3 != null) {
                  var3.setExecutor(this);
                  var3.setPermissionMessage(CombinedPlugin.color("&cNo permission."));
               }
            } catch (Throwable var4) {
               this.plugin.getLogger().warning("Failed to bind /" + var2 + ": " + var4.getMessage());
            }
         }
      }
   }

   @Override
   public boolean onCommand(CommandSender var1, Command var2, String var3, String[] var4) {
      String var5 = var2.getName().toLowerCase(Locale.ROOT);

      return switch (var5) {
         case "login" -> this.handleLogin(var1, var4);
         case "register" -> this.handleRegister(var1, var4);
         case "logout" -> this.handleLogout(var1);
         case "changepassword" -> this.handleChangePassword(var1, var4);
         default -> false;
      };
   }

   /**
    * {@code /authadmin forcelogin|resetpassword|status <player>}, for console and staff with adminpanel.auth.admin.
    * Every use is written to the console log.
    */
   public boolean handleAdmin(CommandSender sender, String[] args) {
      String prefix = this.plugin.prefix();
      if (!sender.hasPermission("adminpanel.auth.admin")) {
         sender.sendMessage(prefix + CombinedPlugin.color("&cNo permission."));
         return true;
      }
      if (!this.isEnabled()) {
         sender.sendMessage(prefix + CombinedPlugin.color("&ePassword login is turned off (auth.enabled in config.yml)."));
         return true;
      }
      if (args.length < 2) {
         sender.sendMessage(prefix + CombinedPlugin.color("&eUsage: &f/authadmin <forcelogin|resetpassword|status> <player>"));
         return true;
      }
      String name = args[1];
      Player online = Bukkit.getPlayerExact(name);
      String shown = online != null ? online.getName() : name;
      switch (args[0].toLowerCase(Locale.ROOT)) {
         case "forcelogin" -> {
            if (online == null) {
               sender.sendMessage(prefix + CombinedPlugin.color("&f" + name + " &cisn't online."));
            } else if (this.isAuthenticated(online)) {
               sender.sendMessage(prefix + CombinedPlugin.color("&f" + shown + " &eis already logged in."));
            } else {
               this.lockedUntil.remove(online.getUniqueId());
               this.authenticate(online);
               online.sendMessage(prefix + CombinedPlugin.color("&aA staff member logged you in."));
               sender.sendMessage(prefix + CombinedPlugin.color("&aLogged in &f" + shown + "&a."));
               this.plugin.getLogger().info(sender.getName() + " force-logged in " + shown);
            }
         }
         case "resetpassword", "unregister" -> {
            if (!this.data.removePassword(shown)) {
               sender.sendMessage(prefix + CombinedPlugin.color("&f" + shown + " &ehas no password set."));
               return true;
            }
            sender.sendMessage(prefix + CombinedPlugin.color("&aReset &f" + shown + "&a's password. They'll set a new one with /register."));
            this.plugin.getLogger().info(sender.getName() + " reset the password of " + shown);
            if (online != null && !online.isOp() && !online.hasPermission("adminpanel.auth.bypass") && !online.hasPermission("adminpanel.admin")) {
               // make them pick a new password now instead of staying logged in on the old one
               this.authenticated.remove(online.getUniqueId());
               this.freeze(online);
               online.sendMessage(prefix + CombinedPlugin.color("&eYour password was reset by staff. Choose a new one: &f/register <password> <password>"));
            }
         }
         case "status" -> {
            boolean registered = this.data.hasPassword(shown);
            String state = online == null ? "&7offline" : this.isAuthenticated(online) ? "&alogged in" : "&cnot logged in";
            sender.sendMessage(prefix + CombinedPlugin.color("&f" + shown + "&7: " + (registered ? "&aregistered" : "&cno password") + "&7, " + state));
         }
         default -> sender.sendMessage(prefix + CombinedPlugin.color("&eUsage: &f/authadmin <forcelogin|resetpassword|status> <player>"));
      }
      return true;
   }

   public boolean isEnabled() {
      if (!this.plugin.getConfig().getBoolean("auth.enabled", true)) {
         return false;
      } else {
         return this.plugin.getConfig().getBoolean("auth.only-when-offline-mode", false) ? !Bukkit.getOnlineMode() : true;
      }
   }

   public boolean isAuthenticated(Player var1) {
      if (!this.isEnabled()) {
         return true;
      } else {
         return !var1.isOp() && !var1.hasPermission("adminpanel.auth.bypass") && !var1.hasPermission("adminpanel.admin")
            ? this.authenticated.contains(var1.getUniqueId())
            : true;
      }
   }

   /**
    * Runs slow password hashing off the main thread, then hands the result back on the main thread.
    * Only one hashing job per player at a time, so spamming /login can't eat the server's CPU.
    */
   private <T> void hashAsync(Player player, Supplier<T> work, Consumer<T> onMainThread) {
      UUID id = player.getUniqueId();
      if (!this.hashing.add(id)) {
         player.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&7Please wait, still checking your last attempt..."));
         return;
      }

      JavaPlugin host = CombinedPlugin.hostPlugin();
      if (host == null) {
         try {
            onMainThread.accept(work.get());
         } finally {
            this.hashing.remove(id);
         }
         return;
      }

      Bukkit.getScheduler().runTaskAsynchronously(host, () -> {
         T result = work.get();
         Bukkit.getScheduler().runTask(host, () -> {
            this.hashing.remove(id);
            if (player.isOnline()) {
               onMainThread.accept(result);
            }
         });
      });
   }

   public boolean handleLogin(CommandSender var1, String[] var2) {
      if (var1 instanceof Player var3) {
         if (!this.isEnabled()) {
            return false;
         } else if (this.isAuthenticated(var3)) {
            var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&aYou are already logged in."));
            return true;
         } else if (this.isLocked(var3)) {
            long var8 = Math.max(1L, (this.lockedUntil.get(var3.getUniqueId()) - System.currentTimeMillis()) / 1000L);
            var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cToo many attempts. Wait &f" + var8 + "s&c."));
            return true;
         } else if (var2.length < 1) {
            var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&eUsage: /login <password>"));
            return true;
         } else if (!this.data.hasPassword(var3.getName())) {
            var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&eNo account yet. Use &f/register <password> <password>"));
            return true;
         } else {
            String stored = this.data.getPasswordHash(var3.getName());
            String attempt = var2[0];
            this.hashAsync(var3, () -> PasswordHasher.verify(attempt, stored), ok -> this.finishLogin(var3, ok, attempt, stored));
            return true;
         }
      } else {
         var1.sendMessage("Players only.");
         return true;
      }
   }

   private void finishLogin(Player var3, boolean ok, String attempt, String stored) {
      if (this.isAuthenticated(var3)) {
         return;
      }
      if (!ok) {
         int var5 = this.attempts.getOrDefault(var3.getUniqueId(), 0) + 1;
         this.attempts.put(var3.getUniqueId(), var5);
         int var6 = this.plugin.getConfig().getInt("auth.max-attempts", 5);
         var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cWrong password. &f" + var5 + "&7/&f" + var6));
         if (var5 >= var6) {
            int var7 = this.plugin.getConfig().getInt("auth.lockout-seconds", 60);
            this.lockedUntil.put(var3.getUniqueId(), System.currentTimeMillis() + var7 * 1000L);
            this.attempts.put(var3.getUniqueId(), 0);
            var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cLocked for &f" + var7 + "s&c."));
         }
      } else {
         this.authenticate(var3);
         var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&aLogin successful. Welcome!"));
         if (PasswordHasher.needsRehash(stored)) {
            // Upgrade passwords saved by older versions (unsalted SHA-256) now that we know the plain text.
            String name = var3.getName();
            this.hashAsync(var3, () -> PasswordHasher.hash(attempt), upgraded -> {
               if (stored.equals(this.data.getPasswordHash(name))) {
                  this.data.setPasswordHash(name, upgraded);
               }
            });
         }
      }
   }

   public boolean handleRegister(CommandSender var1, String[] var2) {
      if (var1 instanceof Player var3) {
         if (!this.isEnabled()) {
            return false;
         } else if (this.data.hasPassword(var3.getName())) {
            var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cAlready registered. Use &f/login <password>"));
            return true;
         } else if (var2.length < 2) {
            var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&eUsage: /register <password> <confirmPassword>"));
            return true;
         } else if (!var2[0].equals(var2[1])) {
            var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cPasswords do not match."));
            return true;
         } else {
            int var4 = this.plugin.getConfig().getInt("auth.min-password-length", 4);
            if (var2[0].length() < var4) {
               var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cPassword must be at least &f" + var4 + " &ccharacters."));
               return true;
            } else if (var2[0].length() > 64) {
               var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cPassword too long (max 64)."));
               return true;
            } else {
               String password = var2[0];
               this.hashAsync(var3, () -> PasswordHasher.hash(password), hashed -> {
                  if (this.data.hasPassword(var3.getName())) {
                     var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cAlready registered. Use &f/login <password>"));
                     return;
                  }
                  this.data.setPasswordHash(var3.getName(), hashed);
                  this.authenticate(var3);
                  var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&aRegistered and logged in. Do not share your password."));
               });
               return true;
            }
         }
      } else {
         var1.sendMessage("Players only.");
         return true;
      }
   }

   public boolean handleLogout(CommandSender var1) {
      if (var1 instanceof Player var2) {
         if (!this.isEnabled()) {
            return true;
         } else {
            this.authenticated.remove(var2.getUniqueId());
            this.freeze(var2);
            var2.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&eLogged out. Use /login <password>."));
            return true;
         }
      } else {
         return true;
      }
   }

   public boolean handleChangePassword(CommandSender var1, String[] var2) {
      if (var1 instanceof Player var3) {
         if (!this.isEnabled()) {
            return true;
         } else if (!this.isAuthenticated(var3)) {
            var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cLogin first."));
            return true;
         } else if (var2.length < 3) {
            var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&eUsage: /changepassword <old> <new> <new>"));
            return true;
         } else if (!this.data.hasPassword(var3.getName())) {
            var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cOld password incorrect."));
            return true;
         } else if (!var2[1].equals(var2[2])) {
            var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cNew passwords do not match."));
            return true;
         } else {
            int minLength = this.plugin.getConfig().getInt("auth.min-password-length", 4);
            if (var2[1].length() < minLength || var2[1].length() > 64) {
               var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cNew password must be &f" + minLength + "-64 &ccharacters."));
               return true;
            }
            String stored = this.data.getPasswordHash(var3.getName());
            String oldPassword = var2[0];
            String newPassword = var2[1];
            this.hashAsync(var3, () -> PasswordHasher.verify(oldPassword, stored) ? PasswordHasher.hash(newPassword) : null, hashed -> {
               if (hashed == null) {
                  var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cOld password incorrect."));
               } else {
                  this.data.setPasswordHash(var3.getName(), hashed);
                  var3.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&aPassword changed."));
               }
            });
            return true;
         }
      } else {
         return true;
      }
   }

   private boolean isLocked(Player var1) {
      Long var2 = this.lockedUntil.get(var1.getUniqueId());
      return var2 != null && var2 > System.currentTimeMillis();
   }

   private void authenticate(Player var1) {
      this.authenticated.add(var1.getUniqueId());
      this.attempts.remove(var1.getUniqueId());
      this.unfreeze(var1);
   }

   private void freeze(Player var1) {
      if (this.plugin.getConfig().getBoolean("auth.freeze-until-auth", false)) {
         try {
            this.savedModes.put(var1.getUniqueId(), var1.getGameMode());
            var1.setWalkSpeed(0.0F);
            var1.setFlySpeed(0.0F);
            var1.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 999999, 5, false, false, false));
         } catch (Throwable var5) {
            try {
               var1.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 999999, 0, false, false, false));
            } catch (Throwable var4) {
            }
         }
      }
   }

   private void unfreeze(Player var1) {
      try {
         var1.setWalkSpeed(0.2F);
         var1.setFlySpeed(0.1F);

         try {
            var1.removePotionEffect(PotionEffectType.SLOWNESS);
         } catch (Throwable var4) {
         }

         try {
            var1.removePotionEffect(PotionEffectType.BLINDNESS);
         } catch (Throwable var3) {
         }

         GameMode var2 = this.savedModes.remove(var1.getUniqueId());
         if (var2 != null) {
            var1.setGameMode(var2);
         }
      } catch (Throwable var5) {
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST
   )
   public void onJoin(PlayerJoinEvent var1) {
      if (this.isEnabled()) {
         Player var2 = var1.getPlayer();
         if (!var2.isOp() && !var2.hasPermission("adminpanel.auth.bypass") && !var2.hasPermission("adminpanel.admin")) {
            this.authenticated.remove(var2.getUniqueId());
            this.freeze(var2);
            Bukkit.getScheduler().runTaskLater(ExtrasBootstrap.host(), () -> {
               if (var2.isOnline() && !this.isAuthenticated(var2)) {
                  if (this.data.hasPassword(var2.getName())) {
                     var2.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&ePlease login: &f/login <password>"));
                  } else {
                     var2.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&ePlease register: &f/register <password> <password>"));
                  }
               }
            }, 15L);
         } else {
            this.authenticated.add(var2.getUniqueId());
         }
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent var1) {
      this.authenticated.remove(var1.getPlayer().getUniqueId());
      this.unfreeze(var1.getPlayer());
   }

   @EventHandler(
      priority = EventPriority.LOWEST
   )
   public void onCommandFallback(PlayerCommandPreprocessEvent var1) {
      if (this.isEnabled()) {
         Player var2 = var1.getPlayer();
         if (!var2.isOp() && !var2.hasPermission("adminpanel.auth.bypass") && !var2.hasPermission("adminpanel.admin")) {
            String var10 = var1.getMessage();
            if (var10 != null && var10.length() >= 2) {
               String var11 = var10.substring(1).trim();
               String[] var12 = var11.split("\\s+");
               if (var12.length != 0) {
                  String var13 = var12[0].toLowerCase(Locale.ROOT);
                  if (var13.contains(":")) {
                     var13 = var13.substring(var13.indexOf(58) + 1);
                  }

                  if (AUTH_COMMANDS.contains(var13)) {
                     var1.setCancelled(true);
                     String[] var7 = var12.length > 1 ? Arrays.copyOfRange(var12, 1, var12.length) : new String[0];
                     switch (var13) {
                        case "login":
                           this.handleLogin(var2, var7);
                           break;
                        case "register":
                           this.handleRegister(var2, var7);
                           break;
                        case "logout":
                           this.handleLogout(var2);
                           break;
                        case "changepassword":
                        case "changepass":
                           this.handleChangePassword(var2, var7);
                     }
                  } else if (!ALWAYS_ALLOWED.contains(var13)) {
                     if (this.plugin.getConfig().getBoolean("auth.block-commands-until-auth", false)) {
                        if (!this.isAuthenticated(var2)) {
                           var1.setCancelled(true);
                           var2.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cLogin or register first: &f/login &7or &f/register"));
                        }
                     }
                  }
               }
            }
         } else {
            String var3 = var1.getMessage();
            if (var3 != null && var3.length() > 1) {
               String var4 = var3.substring(1).trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
               if (var4.contains(":")) {
                  var4 = var4.substring(var4.indexOf(58) + 1);
               }

               if (AUTH_COMMANDS.contains(var4)) {
                  var1.setCancelled(true);
                  String[] var5 = var3.substring(1).trim().split("\\s+");
                  String[] var6 = var5.length > 1 ? Arrays.copyOfRange(var5, 1, var5.length) : new String[0];
                  switch (var4) {
                     case "login":
                        this.handleLogin(var2, var6);
                        break;
                     case "register":
                        this.handleRegister(var2, var6);
                        break;
                     case "logout":
                        this.handleLogout(var2);
                        break;
                     case "changepassword":
                     case "changepass":
                        this.handleChangePassword(var2, var6);
                  }
               }
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.LOWEST
   )
   public void onChat(AsyncPlayerChatEvent var1) {
      if (this.isEnabled()) {
         if (this.plugin.getConfig().getBoolean("auth.block-chat-until-auth", false)) {
            if (!this.isAuthenticated(var1.getPlayer())) {
               var1.setCancelled(true);
               var1.getPlayer().sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cLogin or register first."));
            }
         }
      }
   }

   @EventHandler
   public void onMove(PlayerMoveEvent var1) {
      if (this.isEnabled()) {
         if (this.plugin.getConfig().getBoolean("auth.freeze-until-auth", false)) {
            if (!this.isAuthenticated(var1.getPlayer())) {
               if (var1.getTo() != null && (var1.getFrom().getX() != var1.getTo().getX() || var1.getFrom().getZ() != var1.getTo().getZ())) {
                  var1.setTo(var1.getFrom());
               }
            }
         }
      }
   }

   @EventHandler
   public void onDamage(EntityDamageEvent var1) {
      if (this.isEnabled()) {
         if (var1.getEntity() instanceof Player var2) {
            if (!this.isAuthenticated(var2)) {
               var1.setCancelled(true);
            }
         }
      }
   }

   @EventHandler
   public void onInteract(PlayerInteractEvent var1) {
      if (this.isEnabled()) {
         if (!this.isAuthenticated(var1.getPlayer())) {
            var1.setCancelled(true);
         }
      }
   }
}
