package admingui.panel.hooks;

import admingui.panel.economy.EconomyStore;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

/**
 * Money for every AdminGUIPanel feature (team bank, RTP costs, shop, rewards).
 *
 * Uses Vault's active economy when Vault is installed (EssentialsX, CMI, or AdminGUIPanel's own built-in one).
 * Without Vault it talks to the built-in economy directly. With neither, {@link #available()} is false.
 */
public final class VaultHook {
   private static Object economy;

   private VaultHook() {
   }

   /** Forgets the cached economy (after /agp reload, or when the economy plugin changed). */
   public static void reset() {
      economy = null;
   }

   public static boolean available() {
      return lookup() != null || EconomyStore.get() != null;
   }

   public static String format(double amount) {
      Object eco = lookup();
      if (eco != null) {
         return ((Economy)eco).format(amount);
      }
      EconomyStore store = EconomyStore.get();
      return store != null ? store.format(amount) : String.format("%,.2f", amount);
   }

   public static double balance(OfflinePlayer player) {
      Object eco = lookup();
      if (eco != null) {
         return ((Economy)eco).getBalance(player);
      }
      EconomyStore store = EconomyStore.get();
      return store == null ? 0.0 : store.balance(player.getUniqueId());
   }

   public static boolean withdraw(OfflinePlayer player, double amount) {
      if (amount < 0.0) {
         return false;
      }
      Object eco = lookup();
      if (eco != null) {
         if (!((Economy)eco).has(player, amount)) {
            return false;
         }
         EconomyResponse response = ((Economy)eco).withdrawPlayer(player, amount);
         return response != null && response.transactionSuccess();
      }
      EconomyStore store = EconomyStore.get();
      return store != null && store.withdraw(player.getUniqueId(), amount);
   }

   public static boolean deposit(OfflinePlayer player, double amount) {
      if (amount < 0.0) {
         return false;
      }
      Object eco = lookup();
      if (eco != null) {
         EconomyResponse response = ((Economy)eco).depositPlayer(player, amount);
         return response != null && response.transactionSuccess();
      }
      EconomyStore store = EconomyStore.get();
      return store != null && store.deposit(player.getUniqueId(), amount);
   }

   /**
    * Finds Vault's economy lazily (economy plugins often register after us). Typed as Object so nothing touches
    * Vault's classes unless Vault is actually installed.
    */
   private static Object lookup() {
      if (economy == null && Bukkit.getPluginManager().isPluginEnabled("Vault")) {
         try {
            RegisteredServiceProvider<Economy> provider = Bukkit.getServicesManager().getRegistration(Economy.class);
            economy = provider == null ? null : provider.getProvider();
         } catch (NoClassDefFoundError e) {
            economy = null;
         }
      }
      return economy;
   }
}
