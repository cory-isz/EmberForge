package admingui.panel.extras;

import admingui.panel.auction.AuctionCommand;
import admingui.panel.auction.AuctionHouse;
import admingui.panel.crates.CrateCommands;
import admingui.panel.crates.CrateService;
import admingui.panel.economy.EconomyCommands;
import admingui.panel.economy.EconomyStore;
import admingui.panel.economy.ShopCommands;
import admingui.panel.economy.ShopService;
import admingui.panel.economy.VaultProvider;
import admingui.panel.hooks.VaultHook;
import admingui.panel.rewards.DailyRewards;
import admingui.panel.rewards.ProgressStore;
import admingui.panel.rewards.QuestListener;
import admingui.panel.rewards.QuestService;
import admingui.panel.rewards.RewardsCommands;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/** Starts, reloads and stops the economy, shop, auction house, crates, daily rewards, quests, homes, spawn, /back and vanish. */
public final class Modules {
   private static EconomyStore economy;
   private static ShopService shop;
   private static ProgressStore progress;
   private static DailyRewards daily;
   private static QuestService quests;
   private static QuestListener questListener;
   private static AuctionHouse auctions;
   private static admingui.panel.settings.PlayerSettings settings;
   private static CrateService crates;
   private static admingui.panel.essentials.EssentialsModule essentials;

   private Modules() {
   }

   public static void start(JavaPlugin plugin) {
      try {
         if (plugin.getConfig().getBoolean("economy.enabled", true)) {
            economy = new EconomyStore(plugin);
            economy.start();
            if (Bukkit.getPluginManager().isPluginEnabled("Vault") && plugin.getConfig().getBoolean("economy.register-with-vault", true)) {
               VaultProvider.register(plugin, economy);
               VaultHook.reset();
            }
         }
         new EconomyCommands(economy).register(plugin);
         shop = new ShopService(plugin);
         shop.start();
         new ShopCommands(shop).register(plugin);
         if (plugin.getConfig().getBoolean("auction.enabled", true)) {
            auctions = new AuctionHouse(plugin);
            auctions.start();
            new AuctionCommand(auctions).register(plugin);
         }
      } catch (Throwable error) {
         plugin.getLogger().log(Level.SEVERE, "Economy failed to start", error);
      }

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
         if (plugin.getConfig().getBoolean("crates.enabled", true)) {
            crates = new CrateService(plugin);
            crates.start();
            new CrateCommands(crates).register(plugin);
         }
      } catch (Throwable error) {
         plugin.getLogger().log(Level.SEVERE, "Crates failed to start", error);
      }

      try {
         essentials = admingui.panel.essentials.EssentialsModule.start(plugin);
      } catch (Throwable error) {
         plugin.getLogger().log(Level.SEVERE, "Homes, spawn, /back and vanish failed to start", error);
      }

      try {
         settings = admingui.panel.settings.SettingsCommand.start(plugin);
      } catch (Throwable error) {
         plugin.getLogger().log(Level.SEVERE, "Player settings failed to start", error);
      }
   }

   public static void reload() {
      VaultHook.reset();
      if (shop != null) {
         shop.reload();
      }
      if (daily != null) {
         daily.reload();
      }
      if (quests != null) {
         quests.reload();
      }
      if (crates != null) {
         crates.reload();
      }
      if (essentials != null) {
         essentials.reload();
      }
   }

   public static void shutdown() {
      if (essentials != null) {
         essentials.shutdown();
         essentials = null;
      }
      if (crates != null) {
         crates.shutdown();
         crates = null;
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
      if (auctions != null) {
         auctions.shutdown();
      }
      if (economy != null) {
         economy.shutdown();
      }
   }
}
