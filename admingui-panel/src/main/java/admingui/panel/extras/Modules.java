package admingui.panel.extras;

import admingui.panel.rewards.DailyRewards;
import admingui.panel.rewards.ProgressStore;
import admingui.panel.rewards.QuestListener;
import admingui.panel.rewards.QuestService;
import admingui.panel.rewards.RewardsCommands;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/** Starts, reloads and stops daily rewards, quests, homes, spawn, /back and vanish. */
public final class Modules {
   private static ProgressStore progress;
   private static DailyRewards daily;
   private static QuestService quests;
   private static QuestListener questListener;
   private static admingui.panel.settings.PlayerSettings settings;
   private static admingui.panel.essentials.EssentialsModule essentials;
   private static admingui.panel.essentials.BigEnderChest enderChest;

   private Modules() {
   }

   public static void start(JavaPlugin plugin) {
      try {
         progress = new ProgressStore(plugin);
         progress.start();
         daily = new DailyRewards(plugin, progress);
         daily.reload();
         Bukkit.getPluginManager().registerEvents(daily, plugin);
         quests = new QuestService(plugin, progress);
         quests.reload();
         questListener = new QuestListener(quests);
         questListener.start(plugin);
         new RewardsCommands(daily, quests).register(plugin);
      } catch (Throwable error) {
         plugin.getLogger().log(Level.SEVERE, "Daily rewards / quests failed to start", error);
      }

      try {
         essentials = admingui.panel.essentials.EssentialsModule.start(plugin);
      } catch (Throwable error) {
         plugin.getLogger().log(Level.SEVERE, "Homes, spawn, /back and vanish failed to start", error);
      }

      try {
         enderChest = new admingui.panel.essentials.BigEnderChest(plugin);
         Bukkit.getPluginManager().registerEvents(enderChest, plugin);
      } catch (Throwable error) {
         plugin.getLogger().log(Level.SEVERE, "The 6-row ender chest failed to start", error);
      }

      try {
         settings = admingui.panel.settings.SettingsCommand.start(plugin);
      } catch (Throwable error) {
         plugin.getLogger().log(Level.SEVERE, "Player settings failed to start", error);
      }
   }

   public static void reload() {
      if (daily != null) {
         daily.reload();
      }
      if (quests != null) {
         quests.reload();
      }
      if (essentials != null) {
         essentials.reload();
      }
   }

   public static void shutdown() {
      if (enderChest != null) {
         enderChest.shutdown();
         enderChest = null;
      }
      if (essentials != null) {
         essentials.shutdown();
         essentials = null;
      }
      if (settings != null) {
         settings.shutdown();
      }
      if (questListener != null) {
         questListener.stop();
      }
      if (progress != null) {
         progress.shutdown();
      }
   }
}
