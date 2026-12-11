package admingui.panel.admin;

import admingui.panel.text.Messages;
import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;

/**
 * The admin tools behind the panel: shared state (god mode, mutes) and the small actions both the
 * menus and the commands use, so a button and its command always do exactly the same thing.
 */
public final class Tools {
   /** Permission root for every admin tool, e.g. {@code adminpanel.tools.fly}. */
   public static final String PERM = "adminpanel.tools.";
   /** Players with this can't be kicked, banned or muted (offline: ops). Console ignores it. */
   public static final String EXEMPT = "adminpanel.moderation.exempt";

   private static JavaPlugin plugin;
   private static final Set<UUID> GOD = new HashSet<>();
   /** Muted players and when the mute ends (epoch ms, or Long.MAX_VALUE for no end). */
   private static final Map<UUID, Long> MUTED = new ConcurrentHashMap<>();
   private static File dataFile;
   /** Max health attribute ("max_health" since 1.21.3, "generic.max_health" before). */
   private static final Attribute MAX_HEALTH = attribute("max_health", "generic.max_health");

   private static Attribute attribute(String... keys) {
      for (String key : keys) {
         try {
            Attribute a = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(key));
            if (a != null) {
               return a;
            }
         } catch (RuntimeException ignored) {
            // not a key on this version
         }
      }
      return null;
   }

   private Tools() {
   }

   public static void enable(JavaPlugin owner) {
      plugin = owner;
      dataFile = new File(owner.getDataFolder(), "admin-data.yml");
      load();
      admingui.panel.gui.MenuListener.register(owner);
      AdminCommands commands = new AdminCommands();
      for (String name : AdminCommands.NAMES) {
         var command = owner.getCommand(name);
         if (command != null) {
            command.setExecutor(commands);
            command.setTabCompleter(commands);
         }
      }
      Bukkit.getPluginManager().registerEvents(new AdminListener(), owner);
   }

   public static JavaPlugin plugin() {
      return plugin;
   }

   // ------------------------------------------------------------------ permissions and messages

   /** True if {@code sender} may use {@code tool} (op, {@code adminpanel.tools.<tool>} or {@code adminpanel.tools.*}). */
   public static boolean can(CommandSender sender, String tool) {
      return sender.isOp() || sender.hasPermission(PERM + tool) || sender.hasPermission(PERM + "*");
   }

   /** Like {@link #can}, but tells the sender when they can't. */
   public static boolean check(CommandSender sender, String tool) {
      if (can(sender, tool)) {
         // advantage tools only work in staff mode (this tells the player)
         return !admingui.panel.suite.StaffModeLock.blockTool(sender, tool);
      }
      Messages.send(sender, "no-permission");
      return false;
   }

   public static void ok(CommandSender to, String text) {
      Messages.send(to, "tools.ok", "text", text);
   }

   public static void error(CommandSender to, String text) {
      Messages.send(to, "tools.error", "text", text);
   }

   public static void usage(CommandSender to, String usage) {
      Messages.send(to, "tools.usage", "usage", usage);
   }

   // ------------------------------------------------------------------ god mode

   public static boolean god(Player player) {
      return GOD.contains(player.getUniqueId());
   }

   public static boolean toggleGod(Player player) {
      boolean on = GOD.add(player.getUniqueId());
      if (!on) {
         GOD.remove(player.getUniqueId());
      } else {
         heal(player);
      }
      return on;
   }

   static void forgetGod(UUID id) {
      GOD.remove(id);
   }

   // ------------------------------------------------------------------ mutes

   public static boolean muted(UUID id) {
      Long until = MUTED.get(id);
      if (until == null) {
         return false;
      }
      if (until < System.currentTimeMillis()) {
         MUTED.remove(id);
         save();
         return false;
      }
      return true;
   }

   /** Minutes left on a mute, or -1 for a mute with no end. */
   public static long muteMinutesLeft(UUID id) {
      Long until = MUTED.get(id);
      if (until == null || until == Long.MAX_VALUE) {
         return -1;
      }
      return Math.max(1, (until - System.currentTimeMillis() + 59_999) / 60_000);
   }

   /** Mutes for {@code minutes} (0 or less = until unmuted). */
   public static void mute(UUID id, long minutes) {
      MUTED.put(id, minutes <= 0 ? Long.MAX_VALUE : System.currentTimeMillis() + minutes * 60_000L);
      save();
   }

   public static void unmute(UUID id) {
      if (MUTED.remove(id) != null) {
         save();
      }
   }

   /** Every current mute: player and when it ends (epoch ms, Long.MAX_VALUE for no end). */
   public static Map<UUID, Long> mutes() {
      MUTED.entrySet().removeIf(e -> e.getValue() < System.currentTimeMillis());
      return new HashMap<>(MUTED);
   }

   /** Mutes with the checks, messages and history the command and the menu share. False when refused. */
   public static boolean applyMute(CommandSender by, OfflinePlayer t, long minutes) {
      String name = t.getName() == null ? "That player" : t.getName();
      if (exempt(by, t)) {
         error(by, name + " can't be muted.");
         return false;
      }
      mute(t.getUniqueId(), minutes);
      if (t.getPlayer() != null) {
         Messages.send(t.getPlayer(), minutes <= 0 ? "tools.muted-forever" : "tools.muted", "minutes", String.valueOf(minutes));
      }
      history(t.getName(), (minutes <= 0 ? "MUTE" : "MUTE " + describe(Duration.ofMinutes(minutes))) + " by " + by.getName());
      ok(by, name + " is muted" + (minutes <= 0 ? " until unmuted." : " for " + describe(Duration.ofMinutes(minutes)) + "."));
      return true;
   }

   public static void applyUnmute(CommandSender by, OfflinePlayer t) {
      unmute(t.getUniqueId());
      if (t.getPlayer() != null) {
         Messages.send(t.getPlayer(), "tools.unmuted");
      }
      history(t.getName(), "UNMUTE by " + by.getName());
      ok(by, (t.getName() == null ? "That player" : t.getName()) + " can talk again.");
   }

   // ------------------------------------------------------------------ moderation helpers

   /** True when {@code t} is protected from {@code by}. The console and acting on yourself are never blocked. */
   public static boolean exempt(CommandSender by, OfflinePlayer t) {
      if (!(by instanceof Player p) || p.getUniqueId().equals(t.getUniqueId())) {
         return false;
      }
      Player online = t.getPlayer();
      return online != null ? online.hasPermission(EXEMPT) : t.isOp();
   }

   /** Adds a line to the player's /history, when the suite data is loaded. */
   public static void history(String name, String text) {
      if (name == null) {
         return;
      }
      var data = admingui.panel.suite.SuiteBootstrap.data();
      if (data != null) {
         data.addHistory(name, text);
      }
   }

   /** 90 minutes -> "1h 30m"; 0 or less -> "0m". */
   public static String describe(Duration d) {
      long secs = Math.max(0, d.getSeconds());
      if (secs < 60) {
         return secs + "s";
      }
      long days = secs / 86_400;
      long hours = secs % 86_400 / 3600;
      long mins = secs % 3600 / 60;
      StringBuilder out = new StringBuilder();
      if (days > 0) {
         out.append(days).append("d ");
      }
      if (hours > 0) {
         out.append(hours).append("h ");
      }
      if (mins > 0) {
         out.append(mins).append("m");
      }
      return out.toString().trim();
   }

   // ------------------------------------------------------------------ small actions

   public static void heal(Player player) {
      AttributeInstance max = MAX_HEALTH == null ? null : player.getAttribute(MAX_HEALTH);
      player.setHealth(max == null ? 20.0 : max.getValue());
      player.setFoodLevel(20);
      player.setSaturation(20f);
      player.setFireTicks(0);
      player.setFreezeTicks(0);
   }

   public static boolean toggleFly(Player player) {
      boolean on = !player.getAllowFlight();
      player.setAllowFlight(on);
      if (!on) {
         player.setFlying(false);
      }
      return on;
   }

   /** Survival -> Creative -> Adventure -> Spectator -> Survival. */
   public static GameMode nextMode(GameMode mode) {
      return switch (mode) {
         case SURVIVAL -> GameMode.CREATIVE;
         case CREATIVE -> GameMode.ADVENTURE;
         case ADVENTURE -> GameMode.SPECTATOR;
         case SPECTATOR -> GameMode.SURVIVAL;
      };
   }

   public static String modeName(GameMode mode) {
      String n = mode.name().toLowerCase();
      return Character.toUpperCase(n.charAt(0)) + n.substring(1);
   }

   public static void clearEffects(Player player) {
      for (PotionEffect effect : player.getActivePotionEffects()) {
         player.removePotionEffect(effect.getType());
      }
   }

   /** Speed level 1-10 as Bukkit's 0.1-1.0 (walking defaults to 2, flying to 1). */
   public static float speedValue(int level) {
      return Math.max(1, Math.min(10, level)) / 10f;
   }

   public static int speedLevel(float value) {
      return Math.max(1, Math.min(10, Math.round(value * 10f)));
   }

   /** Ticks per second over the last 1, 5 and 15 minutes ("?" where the server can't tell). */
   public static String tps(boolean all) {
      try {
         double[] tps = Bukkit.getTPS();
         StringBuilder out = new StringBuilder();
         for (int i = 0; i < (all ? tps.length : 1); i++) {
            out.append(i == 0 ? "" : " / ").append(String.format("%.1f", Math.min(20.0, tps[i])));
         }
         return out.toString();
      } catch (RuntimeException e) {
         return "?";
      }
   }

   public static String pretty(String key) {
      key = key.substring(key.indexOf(':') + 1); // "minecraft:fire_damage" -> "fire_damage"
      StringBuilder out = new StringBuilder();
      for (String word : key.toLowerCase().replace('-', '_').split("_")) {
         if (!word.isEmpty()) {
            out.append(out.length() == 0 ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
         }
      }
      return out.toString();
   }

   // ------------------------------------------------------------------ saving

   private static void load() {
      MUTED.clear();
      if (!dataFile.exists()) {
         return;
      }
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(dataFile);
      var section = yaml.getConfigurationSection("muted");
      if (section != null) {
         for (String key : section.getKeys(false)) {
            try {
               MUTED.put(UUID.fromString(key), section.getLong(key));
            } catch (IllegalArgumentException ignored) {
               // a hand-edited bad line; skip it
            }
         }
      }
   }

   private static void save() {
      if (dataFile == null) {
         return;
      }
      if (!Bukkit.isPrimaryThread()) {
         // chat runs off the main thread; write the file from the main thread
         if (plugin != null && plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, Tools::save);
         }
         return;
      }
      YamlConfiguration yaml = new YamlConfiguration();
      for (Map.Entry<UUID, Long> entry : MUTED.entrySet()) {
         yaml.set("muted." + entry.getKey(), entry.getValue());
      }
      try {
         dataFile.getParentFile().mkdirs();
         yaml.save(dataFile);
      } catch (IOException e) {
         plugin.getLogger().warning("Could not save admin-data.yml: " + e.getMessage());
      }
   }
}
