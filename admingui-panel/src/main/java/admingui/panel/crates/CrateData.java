package admingui.panel.crates;

import admingui.panel.extras.AsyncYamlSaver;
import java.io.File;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Everything about players and crates that must survive a restart ({@code crate-data.yml}): stored keys, prizes
 * waiting to be collected, opening history, prizes being revealed, sales per day and the key transaction log.
 * Main thread only. Saved off the main thread through {@link AsyncYamlSaver} after every change.
 */
final class CrateData {
   record History(long time, String crate, String crateName, String reward, String rewardName, Rarity rarity) {
   }

   record Transaction(long time, String type, UUID player, String playerName, String key, int amount, double money, String by) {
   }

   /** A prize already chosen whose animation hasn't finished. Given on the next join if the server stops first. */
   record Pending(String crate, String reward, String key) {
   }

   static final class PlayerData {
      String name = "?";
      final Map<String, Integer> keys = new LinkedHashMap<>();
      final List<ItemStack> unclaimed = new ArrayList<>();
      final Deque<History> history = new ArrayDeque<>();
      final Set<String> won = new HashSet<>();
      Pending pending;
      String soldDay = "";
      final Map<String, Integer> soldToday = new HashMap<>();
      int opened;

      int keys(String key) {
         return this.keys.getOrDefault(key, 0);
      }
   }

   private final JavaPlugin plugin;
   private final File file;
   private final Map<UUID, PlayerData> players = new HashMap<>();
   private final Deque<Transaction> transactions = new ArrayDeque<>();
   private String secret;

   CrateData(JavaPlugin plugin) {
      this.plugin = plugin;
      this.file = new File(plugin.getDataFolder(), "crate-data.yml");
   }

   String secret() {
      return this.secret;
   }

   PlayerData player(UUID id) {
      return this.players.computeIfAbsent(id, unused -> new PlayerData());
   }

   PlayerData existing(UUID id) {
      return this.players.get(id);
   }

   Map<UUID, PlayerData> players() {
      return this.players;
   }

   List<Transaction> transactions() {
      return new ArrayList<>(this.transactions);
   }

   void addHistory(UUID id, History entry, int limit) {
      Deque<History> history = this.player(id).history;
      history.addFirst(entry);
      while (history.size() > Math.max(1, limit)) {
         history.removeLast();
      }
   }

   void addTransaction(Transaction transaction, int limit) {
      this.transactions.addFirst(transaction);
      while (this.transactions.size() > Math.max(1, limit)) {
         this.transactions.removeLast();
      }
   }

   // ---------------------------------------------------------------- storage

   void load() {
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(this.file);
      this.secret = yaml.getString("secret");
      if (this.secret == null || this.secret.length() < 16) {
         byte[] bytes = new byte[32];
         new SecureRandom().nextBytes(bytes);
         this.secret = Base64.getEncoder().encodeToString(bytes);
      }
      this.players.clear();
      ConfigurationSection players = yaml.getConfigurationSection("players");
      if (players != null) {
         for (String key : players.getKeys(false)) {
            ConfigurationSection section = players.getConfigurationSection(key);
            UUID id;
            try {
               id = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
               continue;
            }
            if (section != null) {
               this.players.put(id, this.loadPlayer(section));
            }
         }
      }
      this.transactions.clear();
      for (Map<?, ?> raw : yaml.getMapList("transactions")) {
         try {
            this.transactions.addLast(new Transaction(((Number)raw.get("time")).longValue(), String.valueOf(raw.get("type")),
               UUID.fromString(String.valueOf(raw.get("player"))), String.valueOf(raw.get("name")), String.valueOf(raw.get("key")),
               ((Number)raw.get("amount")).intValue(), ((Number)raw.get("money")).doubleValue(), String.valueOf(raw.get("by"))));
         } catch (RuntimeException ignored) {
            // skip a broken entry
         }
      }
      if (!this.file.exists()) {
         this.save();
      }
   }

   private PlayerData loadPlayer(ConfigurationSection section) {
      PlayerData data = new PlayerData();
      data.name = section.getString("name", "?");
      ConfigurationSection keys = section.getConfigurationSection("keys");
      if (keys != null) {
         for (String key : keys.getKeys(false)) {
            int amount = keys.getInt(key);
            if (amount > 0) {
               data.keys.put(key, amount);
            }
         }
      }
      List<?> unclaimed = section.getList("unclaimed");
      if (unclaimed != null) {
         for (Object item : unclaimed) {
            if (item instanceof ItemStack stack && !stack.getType().isAir()) {
               data.unclaimed.add(stack);
            }
         }
      }
      for (Map<?, ?> raw : section.getMapList("history")) {
         try {
            data.history.addLast(new History(((Number)raw.get("time")).longValue(), String.valueOf(raw.get("crate")),
               String.valueOf(raw.get("crate-name")), String.valueOf(raw.get("reward")), String.valueOf(raw.get("reward-name")),
               Rarity.parse(String.valueOf(raw.get("rarity")), Rarity.COMMON)));
         } catch (RuntimeException ignored) {
            // skip a broken entry
         }
      }
      data.won.addAll(section.getStringList("won"));
      if (section.isConfigurationSection("pending")) {
         data.pending = new Pending(section.getString("pending.crate"), section.getString("pending.reward"), section.getString("pending.key"));
      }
      data.soldDay = section.getString("sold-day", "");
      ConfigurationSection sold = section.getConfigurationSection("sold-today");
      if (sold != null) {
         for (String key : sold.getKeys(false)) {
            data.soldToday.put(key, sold.getInt(key));
         }
      }
      data.opened = section.getInt("opened");
      return data;
   }

   void save() {
      AsyncYamlSaver.save(this.plugin, this.file, this::serialize);
   }

   private String serialize() {
      YamlConfiguration yaml = new YamlConfiguration();
      yaml.options().setHeader(List.of("AdminGUIPanel crate data: stored keys, prizes to collect, history and the key log.",
         "Don't edit while the server is running. Deleting 'secret' makes every key item already handed out invalid."));
      yaml.set("secret", this.secret);
      for (Map.Entry<UUID, PlayerData> entry : this.players.entrySet()) {
         PlayerData data = entry.getValue();
         ConfigurationSection section = yaml.createSection("players." + entry.getKey());
         section.set("name", data.name);
         for (Map.Entry<String, Integer> key : data.keys.entrySet()) {
            if (key.getValue() > 0) {
               section.set("keys." + key.getKey(), key.getValue());
            }
         }
         if (!data.unclaimed.isEmpty()) {
            section.set("unclaimed", new ArrayList<>(data.unclaimed));
         }
         List<Map<String, Object>> history = new ArrayList<>();
         for (History h : data.history) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("time", h.time());
            map.put("crate", h.crate());
            map.put("crate-name", h.crateName());
            map.put("reward", h.reward());
            map.put("reward-name", h.rewardName());
            map.put("rarity", h.rarity().name());
            history.add(map);
         }
         if (!history.isEmpty()) {
            section.set("history", history);
         }
         if (!data.won.isEmpty()) {
            section.set("won", new ArrayList<>(data.won));
         }
         if (data.pending != null) {
            section.set("pending.crate", data.pending.crate());
            section.set("pending.reward", data.pending.reward());
            section.set("pending.key", data.pending.key());
         }
         if (!data.soldToday.isEmpty()) {
            section.set("sold-day", data.soldDay);
            for (Map.Entry<String, Integer> sold : data.soldToday.entrySet()) {
               section.set("sold-today." + sold.getKey(), sold.getValue());
            }
         }
         if (data.opened > 0) {
            section.set("opened", data.opened);
         }
      }
      List<Map<String, Object>> log = new ArrayList<>();
      for (Transaction t : this.transactions) {
         Map<String, Object> map = new LinkedHashMap<>();
         map.put("time", t.time());
         map.put("type", t.type());
         map.put("player", t.player().toString());
         map.put("name", t.playerName());
         map.put("key", t.key());
         map.put("amount", t.amount());
         map.put("money", t.money());
         map.put("by", t.by());
         log.add(map);
      }
      yaml.set("transactions", log);
      return yaml.saveToString();
   }
}
