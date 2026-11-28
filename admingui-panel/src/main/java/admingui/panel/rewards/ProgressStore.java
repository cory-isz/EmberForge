package admingui.panel.rewards;

import admingui.panel.extras.AsyncYamlSaver;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/** Daily streaks and quest progress for every player, in {@code progress.yml}. Main thread only. */
public final class ProgressStore {
   private final JavaPlugin plugin;
   private final File file;
   private final Map<UUID, PlayerProgress> players = new HashMap<>();
   private boolean dirty;
   private BukkitTask autosave;

   public static final class PlayerProgress {
      long lastDailyDay = Long.MIN_VALUE;
      int streak;
      int totalDailyClaims;
      final Map<String, QuestSet> quests = new HashMap<>();
   }

   /** One period's quests (e.g. today's dailies): which quests, how far along, which were claimed. */
   public static final class QuestSet {
      String period;
      final List<String> ids = new ArrayList<>();
      final Map<String, Long> progress = new LinkedHashMap<>();
      final Set<String> claimed = new HashSet<>();
   }

   public ProgressStore(JavaPlugin plugin) {
      this.plugin = plugin;
      this.file = new File(plugin.getDataFolder(), "progress.yml");
   }

   public void start() {
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(this.file);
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
            PlayerProgress progress = new PlayerProgress();
            progress.lastDailyDay = section.getLong("daily.last-day", Long.MIN_VALUE);
            progress.streak = section.getInt("daily.streak");
            progress.totalDailyClaims = section.getInt("daily.total");
            ConfigurationSection quests = section.getConfigurationSection("quests");
            if (quests != null) {
               for (String kind : quests.getKeys(false)) {
                  QuestSet set = new QuestSet();
                  set.period = quests.getString(kind + ".period");
                  set.ids.addAll(quests.getStringList(kind + ".ids"));
                  ConfigurationSection progressSection = quests.getConfigurationSection(kind + ".progress");
                  if (progressSection != null) {
                     for (String quest : progressSection.getKeys(false)) {
                        set.progress.put(quest, progressSection.getLong(quest));
                     }
                  }
                  set.claimed.addAll(quests.getStringList(kind + ".claimed"));
                  progress.quests.put(kind, set);
               }
            }
            this.players.put(id, progress);
         }
      }
      this.autosave = Bukkit.getScheduler().runTaskTimer(this.plugin, () -> {
         if (this.dirty) {
            this.save();
         }
      }, 600L, 600L);
   }

   public void shutdown() {
      if (this.autosave != null) {
         this.autosave.cancel();
      }
      this.save();
   }

   public PlayerProgress of(UUID player) {
      return this.players.computeIfAbsent(player, id -> new PlayerProgress());
   }

   public void markDirty() {
      this.dirty = true;
   }

   public void save() {
      this.dirty = false;
      YamlConfiguration yaml = new YamlConfiguration();
      for (Map.Entry<UUID, PlayerProgress> entry : this.players.entrySet()) {
         String path = "players." + entry.getKey();
         PlayerProgress progress = entry.getValue();
         if (progress.lastDailyDay != Long.MIN_VALUE) {
            yaml.set(path + ".daily.last-day", progress.lastDailyDay);
            yaml.set(path + ".daily.streak", progress.streak);
            yaml.set(path + ".daily.total", progress.totalDailyClaims);
         }
         for (Map.Entry<String, QuestSet> quests : progress.quests.entrySet()) {
            String questPath = path + ".quests." + quests.getKey();
            QuestSet set = quests.getValue();
            yaml.set(questPath + ".period", set.period);
            yaml.set(questPath + ".ids", new ArrayList<>(set.ids));
            set.progress.forEach((quest, value) -> yaml.set(questPath + ".progress." + quest, value));
            yaml.set(questPath + ".claimed", new ArrayList<>(set.claimed));
         }
      }
      // serialized here on the main thread; only the disk write happens in the background
      String data = yaml.saveToString();
      AsyncYamlSaver.save(this.plugin, this.file, () -> data);
   }
}
