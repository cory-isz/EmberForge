package admingui.panel.extras;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public class DataStore {
   private final JavaPlugin plugin;
   private final File file;
   private FileConfiguration yaml;
   private final Map<UUID, String> nameColors = new HashMap<>();
   private final Map<UUID, String> ranks = new HashMap<>();

   public DataStore(JavaPlugin var1) {
      this.plugin = var1;
      this.file = new File(var1.getDataFolder(), "data.yml");
   }

   public void load() {
      if (!this.plugin.getDataFolder().exists()) {
         this.plugin.getDataFolder().mkdirs();
      }

      if (!this.file.exists()) {
         try {
            this.file.createNewFile();
         } catch (IOException var6) {
         }
      }

      this.yaml = YamlConfiguration.loadConfiguration(this.file);
      this.nameColors.clear();
      this.ranks.clear();
      if (this.yaml.getConfigurationSection("name-colors") != null) {
         for (String var9 : this.yaml.getConfigurationSection("name-colors").getKeys(false)) {
            try {
               this.nameColors.put(UUID.fromString(var9), this.yaml.getString("name-colors." + var9));
            } catch (IllegalArgumentException var5) {
            }
         }
      }

      if (this.yaml.getConfigurationSection("ranks") != null) {
         for (String var10 : this.yaml.getConfigurationSection("ranks").getKeys(false)) {
            try {
               this.ranks.put(UUID.fromString(var10), this.yaml.getString("ranks." + var10));
            } catch (IllegalArgumentException var4) {
            }
         }
      }
   }

   public void save() {
      AsyncYamlSaver.save(this.plugin, this.file, this::serialize);
   }

   private String serialize() {
      this.yaml = new YamlConfiguration();

      for (Entry var6 : this.nameColors.entrySet()) {
         this.yaml.set("name-colors." + var6.getKey(), var6.getValue());
      }

      for (Entry var7 : this.ranks.entrySet()) {
         this.yaml.set("ranks." + var7.getKey(), var7.getValue());
      }

      return this.yaml.saveToString();
   }

   public String getNameColor(UUID var1) {
      return this.nameColors.getOrDefault(var1, "&f");
   }

   public boolean hasNameColor(UUID var1) {
      return this.nameColors.containsKey(var1);
   }

   public void setNameColor(UUID var1, String var2) {
      this.nameColors.put(var1, var2);
      this.save();
   }

   public String getRank(UUID var1) {
      return this.ranks.getOrDefault(var1, "member");
   }

   public void setRank(UUID var1, String var2) {
      this.ranks.put(var1, var2);
      this.save();
   }
}
