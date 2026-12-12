package admingui.panel.suite;

import admingui.panel.extras.AsyncYamlSaver;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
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
import org.bukkit.plugin.java.JavaPlugin;

public class SuiteData {
   private final JavaPlugin plugin;
   private final File file;
   private FileConfiguration yaml;

   public SuiteData(JavaPlugin var1) {
      this.plugin = var1;
      this.file = new File(var1.getDataFolder(), "suite-data.yml");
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
      if (!this.yaml.contains("rules")) {
         this.yaml.set("rules", Arrays.asList("&e1. &fBe respectful", "&e2. &fNo cheating or hacking", "&e3. &fNo griefing", "&e4. &fListen to staff"));
         this.yaml.set("discord.invite", "https://discord.gg/example");
         this.yaml.set("broadcasts.enabled", false);
         this.yaml.set("broadcasts.interval-seconds", 120);
         this.yaml.set("maintenance.enabled", false);
         this.yaml.set("broadcasts.messages", Arrays.asList("&bWelcome to the server!", "&eUse &f/rules &efor server rules."));
         this.save();
      }
   }

   public FileConfiguration yaml() {
      return this.yaml;
   }

   public void save() {
      AsyncYamlSaver.save(this.plugin, this.file, () -> this.yaml.saveToString());
   }

   private void putLoc(String var1, Location var2) {
      this.yaml.set(var1 + ".world", var2.getWorld().getName());
      this.yaml.set(var1 + ".x", var2.getX());
      this.yaml.set(var1 + ".y", var2.getY());
      this.yaml.set(var1 + ".z", var2.getZ());
      this.yaml.set(var1 + ".yaw", var2.getYaw());
      this.yaml.set(var1 + ".pitch", var2.getPitch());
   }

   private Location getLoc(String var1) {
      if (!this.yaml.contains(var1 + ".world")) {
         return null;
      } else {
         World var2 = Bukkit.getWorld(this.yaml.getString(var1 + ".world"));
         return var2 == null
            ? null
            : new Location(
               var2,
               this.yaml.getDouble(var1 + ".x"),
               this.yaml.getDouble(var1 + ".y"),
               this.yaml.getDouble(var1 + ".z"),
               (float)this.yaml.getDouble(var1 + ".yaw"),
               (float)this.yaml.getDouble(var1 + ".pitch")
            );
      }
   }

   public void setWarp(String var1, Location var2) {
      this.putLoc("warps." + var1.toLowerCase(Locale.ROOT), var2);
      this.save();
   }

   public Location getWarp(String var1) {
      return this.getLoc("warps." + var1.toLowerCase(Locale.ROOT));
   }

   public void delWarp(String var1) {
      this.yaml.set("warps." + var1.toLowerCase(Locale.ROOT), null);
      this.save();
   }

   public Set<String> listWarps() {
      return !this.yaml.contains("warps") ? Collections.emptySet() : this.yaml.getConfigurationSection("warps").getKeys(false);
   }

   public void setJail(Location var1) {
      this.putLoc("jail.location", var1);
      this.save();
   }

   public Location getJail() {
      return this.getLoc("jail.location");
   }

   public void setJailed(UUID var1, long var2, String var4) {
      this.yaml.set("jail.players." + var1 + ".until", var2);
      this.yaml.set("jail.players." + var1 + ".reason", var4);
      this.save();
   }

   public void unjail(UUID var1) {
      this.yaml.set("jail.players." + var1, null);
      this.save();
   }

   public boolean isJailed(UUID var1) {
      long var2 = this.yaml.getLong("jail.players." + var1 + ".until", 0L);
      if (var2 == 0L) {
         return false;
      } else if (var2 > 0L && var2 < System.currentTimeMillis()) {
         this.unjail(var1);
         return false;
      } else {
         return true;
      }
   }

   public long jailUntil(UUID var1) {
      return this.yaml.getLong("jail.players." + var1 + ".until", 0L);
   }

   public String jailReason(UUID var1) {
      return this.yaml.getString("jail.players." + var1 + ".reason", "Jailed");
   }

   public List<String> rules() {
      return this.yaml.getStringList("rules");
   }

   public void setRules(List<String> var1) {
      this.yaml.set("rules", var1);
      this.save();
   }

   public String discordInvite() {
      return this.yaml.getString("discord.invite", "");
   }

   public void setDiscordInvite(String var1) {
      this.yaml.set("discord.invite", var1);
      this.save();
   }

   public boolean broadcastsEnabled() {
      return this.yaml.getBoolean("broadcasts.enabled", false);
   }

   public int broadcastInterval() {
      return this.yaml.getInt("broadcasts.interval-seconds", 120);
   }

   public List<String> broadcastMessages() {
      return this.yaml.getStringList("broadcasts.messages");
   }

   public void setPin(UUID var1, String var2) {
      this.yaml.set("pins." + var1, var2);
      this.save();
   }

   public String getPin(UUID var1) {
      return this.yaml.getString("pins." + var1);
   }

   public void clearPin(UUID var1) {
      this.yaml.set("pins." + var1, null);
      this.save();
   }

   public void addHistory(String var1, String var2) {
      var var3 = this.yaml.getStringList("history." + var1.toLowerCase(Locale.ROOT));
      var3.add(0, System.currentTimeMillis() + "|" + var2);
      if (var3.size() > 50) {
         var3 = var3.subList(0, 50);
      }

      this.yaml.set("history." + var1.toLowerCase(Locale.ROOT), var3);
      this.save();
   }

   public List<String> history(String var1) {
      return this.yaml.getStringList("history." + var1.toLowerCase(Locale.ROOT));
   }

   public void addCase(String var1, String var2) {
      var var3 = this.yaml.getStringList("cases." + var1.toLowerCase(Locale.ROOT));
      var3.add(0, System.currentTimeMillis() + "|" + var2);
      if (var3.size() > 40) {
         var3 = var3.subList(0, 40);
      }

      this.yaml.set("cases." + var1.toLowerCase(Locale.ROOT), var3);
      this.save();
   }

   public List<String> cases(String var1) {
      return this.yaml.getStringList("cases." + var1.toLowerCase(Locale.ROOT));
   }

   public void setLive(UUID var1, boolean var2) {
      this.yaml.set("live." + var1, var2 ? true : null);
      this.save();
   }

   public boolean isLive(UUID var1) {
      return this.yaml.getBoolean("live." + var1, false);
   }

   public void setChestOwner(String var1, UUID var2) {
      this.yaml.set("chests." + var1, var2.toString());
      this.save();
   }

   public UUID getChestOwner(String var1) {
      String var2 = this.yaml.getString("chests." + var1);
      if (var2 == null) {
         return null;
      } else {
         try {
            return UUID.fromString(var2);
         } catch (Exception var4) {
            return null;
         }
      }
   }

   public void clearChestOwner(String var1) {
      this.yaml.set("chests." + var1, null);
      this.save();
   }

   public void queueClear(UUID var1) {
      this.yaml.set("queue-clear." + var1, true);
      this.save();
   }

   public boolean consumeClear(UUID var1) {
      boolean var2 = this.yaml.getBoolean("queue-clear." + var1, false);
      if (var2) {
         this.yaml.set("queue-clear." + var1, null);
         this.save();
      }

      return var2;
   }
}
