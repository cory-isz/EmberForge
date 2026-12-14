package admingui.panel.essentials;

import admingui.panel.extras.AsyncYamlSaver;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * {@code essentials.yml}: the spawn point, every player's homes and who is vanished. Saved off the main thread.
 * Locations are stored as plain numbers with the world's name, so a home in a world that isn't loaded is kept.
 */
public final class EssentialsData {
   private final JavaPlugin plugin;
   private final File file;
   private YamlConfiguration yaml = new YamlConfiguration();

   public EssentialsData(JavaPlugin plugin) {
      this.plugin = plugin;
      this.file = new File(plugin.getDataFolder(), "essentials.yml");
   }

   public void load() {
      this.yaml = this.file.exists() ? YamlConfiguration.loadConfiguration(this.file) : new YamlConfiguration();
   }

   public void save() {
      AsyncYamlSaver.save(this.plugin, this.file, this.yaml::saveToString);
   }

   // ------------------------------------------------------------------ locations

   static void write(ConfigurationSection parent, String path, Location location) {
      ConfigurationSection section = parent.createSection(path);
      section.set("world", location.getWorld() == null ? "world" : location.getWorld().getName());
      section.set("x", location.getX());
      section.set("y", location.getY());
      section.set("z", location.getZ());
      section.set("yaw", (double) location.getYaw());
      section.set("pitch", (double) location.getPitch());
   }

   /** The location at {@code path}, or null when it isn't set or its world isn't loaded. */
   static Location read(ConfigurationSection parent, String path) {
      ConfigurationSection section = parent == null ? null : parent.getConfigurationSection(path);
      if (section == null) {
         return null;
      }
      World world = Bukkit.getWorld(section.getString("world", ""));
      if (world == null) {
         return null;
      }
      return new Location(world, section.getDouble("x"), section.getDouble("y"), section.getDouble("z"),
         (float) section.getDouble("yaw"), (float) section.getDouble("pitch"));
   }

   /** The world name stored at {@code path}, or "?". */
   static String worldName(ConfigurationSection parent, String path) {
      return parent == null ? "?" : parent.getString(path + ".world", "?");
   }

   // ------------------------------------------------------------------ spawn

   public Location spawn() {
      return read(this.yaml, "spawn");
   }

   public void setSpawn(Location location) {
      write(this.yaml, "spawn", location);
      this.save();
   }

   // ------------------------------------------------------------------ homes

   private ConfigurationSection homeList(UUID player) {
      return this.yaml.getConfigurationSection("homes." + player + ".list");
   }

   /** Home names, sorted. */
   public List<String> homes(UUID player) {
      ConfigurationSection list = this.homeList(player);
      List<String> names = list == null ? new ArrayList<>() : new ArrayList<>(list.getKeys(false));
      names.sort(String.CASE_INSENSITIVE_ORDER);
      return names;
   }

   public boolean hasHome(UUID player, String name) {
      ConfigurationSection list = this.homeList(player);
      return list != null && list.isConfigurationSection(name.toLowerCase(Locale.ROOT));
   }

   /** The home's location, or null if there is no such home or its world isn't loaded. */
   public Location home(UUID player, String name) {
      return read(this.homeList(player), name.toLowerCase(Locale.ROOT));
   }

   /** The world a home is in, even when that world isn't loaded. */
   public String homeWorld(UUID player, String name) {
      return worldName(this.homeList(player), name.toLowerCase(Locale.ROOT));
   }

   public void setHome(UUID player, String playerName, String name, Location location) {
      this.yaml.set("homes." + player + ".name", playerName);
      ConfigurationSection list = this.homeList(player);
      if (list == null) {
         list = this.yaml.createSection("homes." + player + ".list");
      }
      write(list, name.toLowerCase(Locale.ROOT), location);
      this.save();
   }

   public boolean deleteHome(UUID player, String name) {
      if (!this.hasHome(player, name)) {
         return false;
      }
      this.homeList(player).set(name.toLowerCase(Locale.ROOT), null);
      this.save();
      return true;
   }

   /** A player with homes, by the name they had when they last set one (any case), or null. */
   public UUID findByName(String name) {
      ConfigurationSection homes = this.yaml.getConfigurationSection("homes");
      if (homes == null) {
         return null;
      }
      for (String key : homes.getKeys(false)) {
         if (name.equalsIgnoreCase(homes.getString(key + ".name", ""))) {
            try {
               return UUID.fromString(key);
            } catch (IllegalArgumentException ignored) {
               // hand-edited bad key
            }
         }
      }
      return null;
   }

   /** The name stored with a player's homes, or null. */
   public String storedName(UUID player) {
      return this.yaml.getString("homes." + player + ".name");
   }

   // ------------------------------------------------------------------ vanish

   public Set<UUID> vanished() {
      Set<UUID> out = new HashSet<>();
      for (String id : this.yaml.getStringList("vanished")) {
         try {
            out.add(UUID.fromString(id));
         } catch (IllegalArgumentException ignored) {
            // hand-edited bad line
         }
      }
      return out;
   }

   public void setVanished(Set<UUID> vanished) {
      this.yaml.set("vanished", vanished.stream().map(UUID::toString).sorted().toList());
      this.save();
   }
}
