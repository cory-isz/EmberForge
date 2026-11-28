package admingui.panel.extras;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.World.Environment;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;

public final class FeatureManager implements Listener, CommandExecutor {
   private static final long SECOND = 1000L;
   private static final Set<String> BLOCKED_COMBAT_COMMANDS = Collections.unmodifiableSet(
      new HashSet<>(
         Arrays.asList("rtp", "home", "homes", "sethome", "delhome", "lobby", "spawn", "warp", "back", "tpa", "tpahere", "tpaccept", "tpdeny", "tp", "teleport")
      )
   );
   private static final Set<TeleportCause> ALLOWED_COMBAT_TELEPORTS = Collections.unmodifiableSet(
      new HashSet<>(Arrays.asList(TeleportCause.ENDER_PEARL, TeleportCause.CHORUS_FRUIT))
   );
   private final PatchedMain plugin;
   private final File settingsFile;
   private static FeatureManager instance;
   private final Properties settings = new Properties();
   private final Map<UUID, Long> combatUntil = new HashMap<>();
   private BukkitTask expiryTask;
   private long combatSeconds = 25L;
   private boolean setFirstJoinGroup = true;
   private String firstJoinGroup = "member";
   private String resourcePackUrl = "";

   FeatureManager(PatchedMain var1) {
      this.plugin = var1;
      instance = this;
      if (!var1.getDataFolder().exists() && !var1.getDataFolder().mkdirs()) {
         var1.getLogger().warning("Could not create plugin data folder; feature settings may not persist.");
      }

      this.settingsFile = new File(var1.getDataFolder(), "adminpanel-features.properties");
      this.loadSettings();
   }

   void start() {
      BukkitScheduler var1 = Bukkit.getScheduler();
      this.expiryTask = var1.runTaskTimer(this.plugin, this::expireCombatTags, 20L, 20L);
      this.plugin
         .getLogger()
         .info("Admin GUI Panel extras active: " + this.combatSeconds + "-second combat tag with action-bar countdown.");
   }

   void shutdown() {
      if (this.expiryTask != null) {
         this.expiryTask.cancel();
      }

      this.saveSettings();
      if (instance == this) {
         instance = null;
      }
   }

   private void loadSettings() {
      if (this.settingsFile.isFile()) {
         try (FileInputStream var1 = new FileInputStream(this.settingsFile)) {
            this.settings.load(var1);
         } catch (IOException var6) {
            this.plugin.getLogger().log(Level.WARNING, "Could not load adminpanel-features.properties; using safe defaults.", (Throwable)var6);
         }
      }

      this.combatSeconds = Math.max(1L, this.parseLong("combat-duration-seconds", 25L));
      this.setFirstJoinGroup = Boolean.parseBoolean(this.settings.getProperty("set-default-group-on-first-join", "true"));
      this.firstJoinGroup = this.settings.getProperty("first-join-group", "member").trim();
      if (this.firstJoinGroup.isEmpty() || !this.firstJoinGroup.matches("[A-Za-z0-9_-]+")) {
         this.firstJoinGroup = "member";
      }

      this.resourcePackUrl = this.settings.getProperty("resource-pack-url", "").trim();
      this.settings.setProperty("combat-duration-seconds", Long.toString(this.combatSeconds));
      this.settings.setProperty("set-default-group-on-first-join", Boolean.toString(this.setFirstJoinGroup));
      this.settings.setProperty("first-join-group", this.firstJoinGroup);
      this.settings.putIfAbsent("resource-pack-url", "");
      this.settings.keySet().removeIf(key -> {
         String name = key.toString();
         return name.startsWith("rtp-next.") || name.equals("rtp-cooldown-seconds") || name.equals("rtp-radius");
      });
      this.saveSettings();
   }

   private long parseLong(String var1, long var2) {
      try {
         return Long.parseLong(this.settings.getProperty(var1, Long.toString(var2)).trim());
      } catch (RuntimeException var5) {
         return var2;
      }
   }

   private void saveSettings() {
      try (FileOutputStream var1 = new FileOutputStream(this.settingsFile)) {
         this.settings.store(var1, "Admin GUI Panel feature settings.");
      } catch (IOException var6) {
         this.plugin.getLogger().log(Level.WARNING, "Could not save adminpanel-features.properties.", (Throwable)var6);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST
   )
   public void onCommand(PlayerCommandPreprocessEvent var1) {
      Player var2 = var1.getPlayer();
      String var3 = var1.getMessage();
      if (var3 != null && var3.length() >= 2 && var3.charAt(0) == '/') {
         String[] var4 = var3.substring(1).trim().split("\\s+", 2);
         if (var4.length != 0) {
            String var5 = var4[0].toLowerCase(Locale.ROOT);
            int var6 = var5.lastIndexOf(58);
            if (var6 >= 0) {
               var5 = var5.substring(var6 + 1);
            }

            if (this.isInCombat(var2) && BLOCKED_COMBAT_COMMANDS.contains(var5)) {
               var1.setCancelled(true);
               var2.sendMessage("§cThat command is disabled during combat for §f" + this.remainingCombat(var2) + "s§c.");
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onPlayerDamage(EntityDamageByEntityEvent var1) {
      if (var1.getEntity() instanceof Player) {
         Player var2 = (Player)var1.getEntity();
         Player var3 = this.playerDamager(var1.getDamager());
         if (var3 != null && !var3.getUniqueId().equals(var2.getUniqueId()) && !(var1.getFinalDamage() <= 0.0)) {
            this.tagCombat(var3);
            this.tagCombat(var2);
         }
      }
   }

   private Player playerDamager(Entity var1) {
      if (var1 instanceof Player) {
         return (Player)var1;
      } else {
         if (var1 instanceof Projectile) {
            Object var2 = ((Projectile)var1).getShooter();
            if (var2 instanceof Player) {
               return (Player)var2;
            }
         }

         return null;
      }
   }

   private void tagCombat(Player var1) {
      long var2 = System.currentTimeMillis();
      Long var4 = this.combatUntil.get(var1.getUniqueId());
      boolean var5 = var4 == null || var4 <= var2;
      this.combatUntil.put(var1.getUniqueId(), var2 + this.combatSeconds * 1000L);
      this.sendCombatActionBar(var1, this.combatSeconds);
      if (var5) {
         var1.sendMessage("§cYou are in combat. Logging out will kill you.");
      }
   }

   /** True if {@code player} is combat-tagged. Safe to call before the feature manager has started. */
   public static boolean inCombat(Player player) {
      return instance != null && instance.isInCombat(player);
   }

   /** Seconds of combat tag left for {@code player}, or 0. */
   public static long combatSecondsLeft(Player player) {
      return instance == null ? 0L : instance.remainingCombat(player);
   }

   private boolean isInCombat(Player var1) {
      Long var2 = this.combatUntil.get(var1.getUniqueId());
      if (var2 == null) {
         return false;
      } else if (var2 <= System.currentTimeMillis()) {
         this.combatUntil.remove(var1.getUniqueId());
         return false;
      } else {
         return true;
      }
   }

   private long remainingCombat(Player var1) {
      Long var2 = this.combatUntil.get(var1.getUniqueId());
      return var2 == null ? 0L : Math.max(0L, (var2 - System.currentTimeMillis() + 999L) / 1000L);
   }

   private void sendCombatActionBar(Player var1, long var2) {
      if (var1 != null && var1.isOnline()) {
         String var4 = var2 > 0L ? "§c§lIN COMBAT §8» §fDO NOT LEAVE §e§l" + var2 : "§a§lCOMBAT ENDED";
         var1.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(var4));
      }
   }

   private void expireCombatTags() {
      long var1 = System.currentTimeMillis();
      ArrayList<UUID> var3 = new ArrayList<>();
      ArrayList<UUID> var4 = new ArrayList<>();

      for (Entry var6 : this.combatUntil.entrySet()) {
         if ((Long)var6.getValue() <= var1) {
            var3.add((UUID)var6.getKey());
         } else {
            var4.add((UUID)var6.getKey());
         }
      }

      for (UUID var10 : var4) {
         Player var7 = Bukkit.getPlayer(var10);
         if (var7 != null && var7.isOnline()) {
            this.sendCombatActionBar(var7, this.remainingCombat(var7));
         }
      }

      for (UUID var11 : var3) {
         this.combatUntil.remove(var11);
         Player var12 = Bukkit.getPlayer(var11);
         if (var12 != null && var12.isOnline()) {
            this.sendCombatActionBar(var12, 0L);
            var12.sendMessage("§aYou are no longer in combat.");
         }
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST
   )
   public void onTeleport(PlayerTeleportEvent var1) {
      if (this.isInCombat(var1.getPlayer())) {
         if (!ALLOWED_COMBAT_TELEPORTS.contains(var1.getCause())) {
            var1.setCancelled(true);
            var1.getPlayer().sendMessage("§cTeleporting is disabled during combat for §f" + this.remainingCombat(var1.getPlayer()) + "s§c.");
         }
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST
   )
   public void onQuit(PlayerQuitEvent var1) {
      Player var2 = var1.getPlayer();
      UUID var3 = var2.getUniqueId();
      if (this.isInCombat(var2)) {
         try {
            var2.setHealth(0.0);
            Bukkit.broadcastMessage("§c" + var2.getName() + " combat logged and was punished.");
         } catch (Throwable var5) {
            this.plugin.getLogger().log(Level.WARNING, "Could not apply combat-log death to " + var2.getName(), var5);
         }
      }

      this.combatUntil.remove(var3);
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onDeath(PlayerDeathEvent var1) {
      this.combatUntil.remove(var1.getEntity().getUniqueId());
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onJoin(PlayerJoinEvent var1) {
      Player var2 = var1.getPlayer();
      if (!this.resourcePackUrl.isEmpty()) {
         try {
            var2.setResourcePack(this.resourcePackUrl);
         } catch (Throwable var4) {
            this.plugin.getLogger().log(Level.WARNING, "Could not send the rank resource pack; check resource-pack-url.", var4);
         }
      }

      if (this.setFirstJoinGroup && !var2.hasPlayedBefore()) {
         Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
            if (var2.isOnline()) {
               Plugin var2x = Bukkit.getPluginManager().getPlugin("LuckPerms");
               if (var2x != null && var2x.isEnabled()) {
                  String var3 = "lp user " + var2.getUniqueId() + " parent set " + this.firstJoinGroup;
                  boolean var4x = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), var3);
                  if (var4x) {
                     var2.sendMessage("§7Your default rank has been set to §f" + this.firstJoinGroup + "§7.");
                  } else {
                     this.plugin.getLogger().warning("LuckPerms did not accept the configured first-join group command for " + var2.getUniqueId() + ".");
                  }
               } else {
                  this.plugin.getLogger().warning("First-join default group was not set because LuckPerms is not installed/enabled.");
               }
            }
         }, 5L);
      }
   }

   @Override
   public boolean onCommand(CommandSender var1, Command var2, String var3, String[] var4) {
      String var5 = var2.getName();
      if (!var5.equalsIgnoreCase("combat")) {
         return false;
      } else if (!(var1 instanceof Player var6)) {
         var1.sendMessage("Combat status is only available in-game.");
         return true;
      } else {
         long var7 = this.remainingCombat(var6);
         if (var7 > 0L) {
            this.sendCombatActionBar(var6, var7);
         } else {
            var6.sendMessage("§aYou are not in combat.");
         }

         return true;
      }
   }
}
