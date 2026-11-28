package admingui.panel.settings;

import admingui.panel.extras.AsyncYamlSaver;
import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.WeatherType;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Each player's /settings choices, in {@code player-settings.yml}. Main thread only. */
public final class PlayerSettings {
   private static PlayerSettings instance;
   private final JavaPlugin plugin;
   private final File file;
   private final Map<UUID, Prefs> players = new HashMap<>();
   /** Players with mob spawning turned off, so the spawn listener only looks at them. */
   private final Set<UUID> noMobs = new HashSet<>();

   public enum Weather {
      SERVER, CLEAR, RAIN
   }

   /** Personal time options; {@code ticks} is the fixed time of day shown to the player. */
   public enum Time {
      SERVER(-1L), DAY(1000L), NOON(6000L), SUNSET(12500L), NIGHT(18000L);

      final long ticks;

      Time(long ticks) {
         this.ticks = ticks;
      }
   }

   public static final class Prefs {
      boolean mobSpawns = true;
      Weather weather = Weather.SERVER;
      Time time = Time.SERVER;
      boolean teamRtp = true;

      boolean isDefault() {
         return this.mobSpawns && this.weather == Weather.SERVER && this.time == Time.SERVER && this.teamRtp;
      }
   }

   public PlayerSettings(JavaPlugin plugin) {
      this.plugin = plugin;
      this.file = new File(plugin.getDataFolder(), "player-settings.yml");
   }

   public static PlayerSettings get() {
      return instance;
   }

   public void start() {
      instance = this;
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(this.file);
      ConfigurationSection section = yaml.getConfigurationSection("players");
      if (section != null) {
         for (String key : section.getKeys(false)) {
            UUID id;
            try {
               id = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
               continue;
            }
            Prefs prefs = new Prefs();
            prefs.mobSpawns = section.getBoolean(key + ".mob-spawns", true);
            prefs.weather = parse(Weather.class, section.getString(key + ".weather"), Weather.SERVER);
            prefs.time = parse(Time.class, section.getString(key + ".time"), Time.SERVER);
            prefs.teamRtp = section.getBoolean(key + ".team-rtp", true);
            this.players.put(id, prefs);
            if (!prefs.mobSpawns) {
               this.noMobs.add(id);
            }
         }
      }
      for (Player online : Bukkit.getOnlinePlayers()) {
         this.apply(online);
      }
   }

   public void shutdown() {
      if (instance == this) {
         instance = null;
      }
   }

   private static <E extends Enum<E>> E parse(Class<E> type, String value, E fallback) {
      try {
         return value == null ? fallback : Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException e) {
         return fallback;
      }
   }

   public Prefs of(UUID player) {
      return this.players.getOrDefault(player, new Prefs());
   }

   private Prefs edit(UUID player) {
      return this.players.computeIfAbsent(player, id -> new Prefs());
   }

   public boolean mobSpawns(UUID player) {
      return !this.noMobs.contains(player);
   }

   public Set<UUID> noMobSpawns() {
      return this.noMobs;
   }

   public Weather weather(UUID player) {
      return this.of(player).weather;
   }

   public Time time(UUID player) {
      return this.of(player).time;
   }

   /** Whether this player comes along when a teammate starts a team RTP. */
   public static boolean joinsTeamRtp(UUID player) {
      return instance == null || instance.of(player).teamRtp;
   }

   public boolean teamRtp(UUID player) {
      return this.of(player).teamRtp;
   }

   public void setMobSpawns(Player player, boolean on) {
      this.edit(player.getUniqueId()).mobSpawns = on;
      if (on) {
         this.noMobs.remove(player.getUniqueId());
      } else {
         this.noMobs.add(player.getUniqueId());
      }
      this.save();
   }

   public void setWeather(Player player, Weather weather) {
      this.edit(player.getUniqueId()).weather = weather;
      this.apply(player);
      this.save();
   }

   public void setTime(Player player, Time time) {
      this.edit(player.getUniqueId()).time = time;
      this.apply(player);
      this.save();
   }

   public void setTeamRtp(Player player, boolean on) {
      this.edit(player.getUniqueId()).teamRtp = on;
      this.save();
   }

   /** Shows the player their personal weather and time (or the server's). */
   public void apply(Player player) {
      Prefs prefs = this.of(player.getUniqueId());
      switch (prefs.weather) {
         case CLEAR -> player.setPlayerWeather(WeatherType.CLEAR);
         case RAIN -> player.setPlayerWeather(WeatherType.DOWNFALL);
         default -> player.resetPlayerWeather();
      }
      if (prefs.time == Time.SERVER) {
         player.resetPlayerTime();
      } else {
         player.setPlayerTime(prefs.time.ticks, false);
      }
   }

   private void save() {
      YamlConfiguration yaml = new YamlConfiguration();
      for (Map.Entry<UUID, Prefs> entry : this.players.entrySet()) {
         Prefs prefs = entry.getValue();
         if (prefs.isDefault()) {
            continue;
         }
         String path = "players." + entry.getKey();
         yaml.set(path + ".mob-spawns", prefs.mobSpawns);
         yaml.set(path + ".weather", prefs.weather.name().toLowerCase(Locale.ROOT));
         yaml.set(path + ".time", prefs.time.name().toLowerCase(Locale.ROOT));
         yaml.set(path + ".team-rtp", prefs.teamRtp);
      }
      String data = yaml.saveToString();
      AsyncYamlSaver.save(this.plugin, this.file, () -> data);
   }
}
