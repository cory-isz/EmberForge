package admingui.panel.rtp;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Everything from rtp.yml, parsed once per load/reload. */
public final class RtpSettings {
   public final int countdownSeconds;
   public final boolean cancelOnMove;
   public final boolean cancelOnDamage;
   public final int invulnerableSeconds;
   public final int maxAttempts;
   public final Map<String, Long> cooldowns;
   public final Map<String, Double> costs;
   public final boolean avoidWorldGuard;
   public final boolean avoidGriefPrevention;
   public final int teamHomeRadius;
   public final Set<String> blockedBiomes;
   public final int cacheSize;
   public final boolean teamEnabled;
   public final int teamRadius;
   public final Set<String> teamRoles;
   public final String menuTitle;
   public final int menuRows;
   public final String menuFiller;
   public final int teamSlot;
   public final Map<String, RtpDestination> destinations;
   /** No RTP lands further than this from the world spawn (0 = no limit). */
   public final int maxFromSpawn;

   private RtpSettings(YamlConfiguration yaml) {
      this.countdownSeconds = Math.max(0, yaml.getInt("countdown-seconds", 3));
      this.cancelOnMove = yaml.getBoolean("cancel-on-move", true);
      this.cancelOnDamage = yaml.getBoolean("cancel-on-damage", true);
      this.invulnerableSeconds = Math.max(0, yaml.getInt("invulnerable-seconds", 5));
      this.maxAttempts = Math.max(1, yaml.getInt("max-attempts", 40));
      this.maxFromSpawn = Math.max(0, yaml.getInt("max-distance-from-spawn", 0));
      this.cooldowns = tiers(yaml.getConfigurationSection("cooldowns"), 180L, Long.class);
      this.costs = tiers(yaml.getConfigurationSection("costs"), 0.0, Double.class);
      this.avoidWorldGuard = yaml.getBoolean("avoid-claims.worldguard", true);
      this.avoidGriefPrevention = yaml.getBoolean("avoid-claims.griefprevention", true);
      this.teamHomeRadius = Math.max(0, yaml.getInt("avoid-claims.team-home-radius", 64));
      this.blockedBiomes = lowerSet(yaml.getStringList("blocked-biomes"));
      this.cacheSize = Math.max(0, Math.min(20, yaml.getInt("cache-size", 3)));
      this.teamEnabled = yaml.getBoolean("team.enabled", true);
      this.teamRadius = Math.max(1, yaml.getInt("team.radius", 50));
      this.teamRoles = lowerSet(yaml.getStringList("team.roles"));
      this.menuTitle = yaml.getString("menu.title", "<dark_gray>Random Teleport");
      this.menuRows = Math.max(1, Math.min(6, yaml.getInt("menu.rows", 4)));
      this.menuFiller = yaml.getString("menu.filler", "GRAY_STAINED_GLASS_PANE");
      this.teamSlot = yaml.getInt("menu.team-slot", 31);

      Map<String, RtpDestination> parsed = new LinkedHashMap<>();
      ConfigurationSection section = yaml.getConfigurationSection("destinations");
      if (section != null) {
         for (String id : section.getKeys(false)) {
            ConfigurationSection destination = section.getConfigurationSection(id);
            if (destination != null) {
               parsed.put(id.toLowerCase(Locale.ROOT), RtpDestination.parse(id.toLowerCase(Locale.ROOT), destination));
            }
         }
      }
      this.destinations = Collections.unmodifiableMap(parsed);
   }

   /** Loads rtp.yml, creating it on first run and adding settings introduced by newer versions. */
   public static RtpSettings load(JavaPlugin plugin) {
      File file = new File(plugin.getDataFolder(), "rtp.yml");
      boolean fresh = !file.exists();
      if (fresh) {
         plugin.saveResource("rtp.yml", false);
      }

      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
      boolean changed = false;
      try (InputStream stream = plugin.getResource("rtp.yml")) {
         if (stream != null) {
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            for (String key : defaults.getKeys(true)) {
               // Don't re-add destinations the owner deleted; only fill in missing top-level settings.
               if (!key.startsWith("destinations") && !defaults.isConfigurationSection(key) && !yaml.contains(key)) {
                  yaml.set(key, defaults.get(key));
                  changed = true;
               }
            }
         }
      } catch (Exception e) {
         plugin.getLogger().warning("Could not read bundled rtp.yml: " + e.getMessage());
      }

      if (fresh) {
         changed |= migrateOldSettings(plugin.getConfig(), yaml);
      }
      changed |= removeShippedEnd(plugin, yaml);
      if (changed) {
         try {
            yaml.save(file);
         } catch (Exception e) {
            plugin.getLogger().warning("Could not update rtp.yml: " + e.getMessage());
         }
      }
      return new RtpSettings(yaml);
   }

   /**
    * The End destination isn't shipped any more (1.30.1). Takes it out of existing rtp.yml files once, and centres
    * the Nether button in the gap it leaves. An End destination added back afterwards is left alone.
    */
   private static boolean removeShippedEnd(JavaPlugin plugin, YamlConfiguration yaml) {
      if (yaml.getBoolean("updates.end-destination-removed", false)) {
         return false;
      }
      yaml.set("updates.end-destination-removed", true);
      if (yaml.isConfigurationSection("destinations.end")) {
         yaml.set("destinations.end", null);
         plugin.getLogger().info("Removed The End from /rtp (rtp.yml). Add a destination back in rtp.yml if you want it.");
         if (yaml.getInt("destinations.nether.slot", -1) == 21) {
            yaml.set("destinations.nether.slot", 22);
         }
      }
      return true;
   }

   /** Carries over the old rtp.* settings from config.yml (1.17 and earlier) into a brand-new rtp.yml. */
   private static boolean migrateOldSettings(FileConfiguration config, YamlConfiguration yaml) {
      if (!config.isConfigurationSection("rtp")) {
         return false;
      }
      if (config.contains("rtp.cooldown-seconds", true)) {
         yaml.set("cooldowns.default", config.getInt("rtp.cooldown-seconds"));
      }
      if (config.contains("rtp.advanced.max-attempts", true)) {
         yaml.set("max-attempts", config.getInt("rtp.advanced.max-attempts"));
      }
      String[][] worlds = {{"overworld", "near", "medium", "far", "desert", "snow", "jungle"}, {"nether", "nether"}};
      for (String[] mapping : worlds) {
         String world = config.getString("rtp.worlds." + mapping[0], "");
         if (!world.isBlank()) {
            for (int i = 1; i < mapping.length; i++) {
               yaml.set("destinations." + mapping[i] + ".world", world);
            }
         }
      }
      if (!config.getBoolean("rtp.allow-nether", true)) {
         yaml.set("destinations.nether", null);
      }
      return true;
   }

   @SuppressWarnings("unchecked")
   private static <T extends Number> Map<String, T> tiers(ConfigurationSection section, T fallback, Class<T> type) {
      Map<String, T> out = new LinkedHashMap<>();
      if (section != null) {
         for (String key : section.getKeys(false)) {
            double value = section.getDouble(key);
            out.put(key.toLowerCase(Locale.ROOT), (T)(type == Long.class ? (Object)Math.round(value) : (Object)value));
         }
      }
      out.putIfAbsent("default", fallback);
      return Collections.unmodifiableMap(out);
   }

   private static Set<String> lowerSet(List<String> values) {
      Set<String> out = new HashSet<>();
      for (String value : values) {
         out.add(value.toLowerCase(Locale.ROOT).replace("minecraft:", ""));
      }
      return Collections.unmodifiableSet(out);
   }

   /** The lowest cooldown (seconds) among the tiers {@code player} has. */
   public long cooldownFor(Player player) {
      return lowestTier(player, this.cooldowns, "adminpanel.rtp.cooldown.").longValue();
   }

   /** The lowest cost among the tiers {@code player} has. */
   public double costFor(Player player) {
      return lowestTier(player, this.costs, "adminpanel.rtp.cost.").doubleValue();
   }

   private static Number lowestTier(Player player, Map<String, ? extends Number> tiers, String permissionPrefix) {
      Number best = tiers.get("default");
      for (Map.Entry<String, ? extends Number> tier : tiers.entrySet()) {
         if (!tier.getKey().equals("default") && player.hasPermission(permissionPrefix + tier.getKey()) && tier.getValue().doubleValue() < best.doubleValue()) {
            best = tier.getValue();
         }
      }
      return best;
   }

   public List<String> destinationIds() {
      return new ArrayList<>(this.destinations.keySet());
   }
}
