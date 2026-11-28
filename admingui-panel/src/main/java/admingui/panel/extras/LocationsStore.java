package admingui.panel.extras;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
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

   public void saveKit(String var1, ItemStack[] var2, long var3) {
      String var5 = "kits." + var1.toLowerCase(Locale.ROOT);
      this.yaml.set(var5 + ".cooldown", var3);
      this.yaml.set(var5 + ".items", var2 == null ? null : java.util.Arrays.asList(var2));
      this.save();
   }

   public void deleteKit(String var1) {
      this.yaml.set("kits." + var1.toLowerCase(Locale.ROOT), null);
      this.save();
   }

   public ItemStack[] getKitItems(String var1) {
      var var2 = this.yaml.getList("kits." + var1.toLowerCase(Locale.ROOT) + ".items");
      return var2 == null ? null : var2.toArray(new ItemStack[0]);
   }

   public long getKitCooldown(String var1) {
      return this.yaml.getLong("kits." + var1.toLowerCase(Locale.ROOT) + ".cooldown", 0L);
   }

   public Set<String> listKits() {
      return !this.yaml.contains("kits") ? Collections.emptySet() : this.yaml.getConfigurationSection("kits").getKeys(false);
   }

   /** Claim times for one kit from the old /kit system, by player UUID string. Used once to migrate kits. */
   public java.util.Map<String, Long> legacyKitClaims(String var1) {
      java.util.Map<String, Long> var2 = new java.util.HashMap<>();
      org.bukkit.configuration.ConfigurationSection var3 = this.yaml.getConfigurationSection("kit-claims");
      if (var3 != null) {
         for (String var5 : var3.getKeys(false)) {
            String var6 = "kit-claims." + var5 + "." + var1.toLowerCase(Locale.ROOT);
            if (this.yaml.contains(var6)) {
               var2.put(var5, this.yaml.getLong(var6));
            }
         }
      }
      return var2;
   }

   public boolean kitsMigrated() {
      return this.yaml.getBoolean("kits-migrated-to-suite", false);
   }

   /** Marks old /kit data as moved. The old entries are left in the file as a backup. */
   public void markKitsMigrated() {
      this.yaml.set("kits-migrated-to-suite", true);
      this.save();
   }

   public long getLastClaim(UUID var1, String var2) {
      return this.yaml.getLong("kit-claims." + var1 + "." + var2.toLowerCase(Locale.ROOT), 0L);
   }

   public void setLastClaim(UUID var1, String var2, long var3) {
      this.yaml.set("kit-claims." + var1 + "." + var2.toLowerCase(Locale.ROOT), var3);
      this.save();
   }
}
