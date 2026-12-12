package admingui.panel.extras;

import java.io.File;
import java.io.IOException;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public class LocationsStore {
   private final JavaPlugin plugin;
   private final File file;
   private FileConfiguration yaml;

   public LocationsStore(JavaPlugin var1) {
      this.plugin = var1;
      this.file = new File(var1.getDataFolder(), "locations-homes-kits.yml");
   }

   public void load() {
      if (!this.plugin.getDataFolder().exists()) {
         this.plugin.getDataFolder().mkdirs();
      }

      if (!this.file.exists()) {
         try {
            this.file.createNewFile();
         } catch (IOException var2) {
         }
      }

      this.yaml = YamlConfiguration.loadConfiguration(this.file);
   }

   public void save() {
      AsyncYamlSaver.save(this.plugin, this.file, this::serialize);
   }

   private String serialize() {
      return this.yaml.saveToString();
   }

   public void setLobby(Location var1) {
      this.yaml.set("lobby.world", var1.getWorld().getName());
      this.yaml.set("lobby.x", var1.getX());
      this.yaml.set("lobby.y", var1.getY());
      this.yaml.set("lobby.z", var1.getZ());
      this.yaml.set("lobby.yaw", var1.getYaw());
      this.yaml.set("lobby.pitch", var1.getPitch());
      this.save();
   }

   public Location getLobby() {
      if (!this.yaml.contains("lobby.world")) {
         return null;
      } else {
         World var1 = Bukkit.getWorld(this.yaml.getString("lobby.world"));
         return var1 == null
            ? null
            : new Location(
               var1,
               this.yaml.getDouble("lobby.x"),
               this.yaml.getDouble("lobby.y"),
               this.yaml.getDouble("lobby.z"),
               (float)this.yaml.getDouble("lobby.yaw"),
               (float)this.yaml.getDouble("lobby.pitch")
            );
      }
   }
}
