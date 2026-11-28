package admingui.panel.economy;

import java.util.List;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Exposes the built-in economy through Vault so shops, jobs, crates and other plugins can use it.
 * Registered at Lowest priority: a dedicated economy plugin (EssentialsX, CMI, ...) always wins.
 * Only loaded when Vault is installed. Per-world balances and Vault "banks" aren't supported.
 */
public final class VaultProvider implements Economy {
   private final EconomyStore store;
   private final JavaPlugin plugin;

   private VaultProvider(JavaPlugin plugin, EconomyStore store) {
      this.plugin = plugin;
      this.store = store;
   }

   /** Call only after checking Vault is enabled. */
   public static void register(JavaPlugin plugin, EconomyStore store) {
      Bukkit.getServicesManager().register(Economy.class, new VaultProvider(plugin, store), plugin, ServicePriority.Lowest);
   }

   /** True if Vault's active economy is AdminGUIPanel's own. */
   public static boolean ours() {
      var registration = Bukkit.getServicesManager().getRegistration(Economy.class);
      return registration != null && registration.getProvider() instanceof VaultProvider;
   }

   /** Name of whatever economy Vault is using, or null. */
   public static String activeName() {
      var registration = Bukkit.getServicesManager().getRegistration(Economy.class);
      return registration == null ? null : registration.getProvider().getName();
   }

   private static OfflinePlayer byName(String name) {
      return Bukkit.getOfflinePlayer(name);
   }

   private EconomyResponse response(double amount, boolean ok, OfflinePlayer player, String error) {
      return new EconomyResponse(amount, this.store.balance(player.getUniqueId()), ok ? ResponseType.SUCCESS : ResponseType.FAILURE, ok ? null : error);
   }

   private static EconomyResponse noBanks() {
      return new EconomyResponse(0.0, 0.0, ResponseType.NOT_IMPLEMENTED, "AdminGUIPanel does not support banks");
   }

   @Override
   public boolean isEnabled() {
      return this.plugin.isEnabled();
   }

   @Override
   public String getName() {
      return "AdminGUIPanel";
   }

   @Override
   public boolean hasBankSupport() {
      return false;
   }

   @Override
   public int fractionalDigits() {
      return 2;
   }

   @Override
   public String format(double amount) {
      return this.store.format(amount);
   }

   @Override
   public String currencyNamePlural() {
      return this.store.currencyPlural();
   }

   @Override
   public String currencyNameSingular() {
      return this.store.currencySingular();
   }

   @Override
   public boolean hasAccount(String playerName) {
      return this.hasAccount(byName(playerName));
   }

   @Override
   public boolean hasAccount(OfflinePlayer player) {
      return this.store.hasAccount(player.getUniqueId());
   }

   @Override
   public boolean hasAccount(String playerName, String worldName) {
      return this.hasAccount(playerName);
   }

   @Override
   public boolean hasAccount(OfflinePlayer player, String worldName) {
      return this.hasAccount(player);
   }

   @Override
   public double getBalance(String playerName) {
      return this.getBalance(byName(playerName));
   }

   @Override
   public double getBalance(OfflinePlayer player) {
      return this.store.balance(player.getUniqueId());
   }

   @Override
   public double getBalance(String playerName, String world) {
      return this.getBalance(playerName);
   }

   @Override
   public double getBalance(OfflinePlayer player, String world) {
      return this.getBalance(player);
   }

   @Override
   public boolean has(String playerName, double amount) {
      return this.has(byName(playerName), amount);
   }

   @Override
   public boolean has(OfflinePlayer player, double amount) {
      return this.store.balance(player.getUniqueId()) + 1e-9 >= amount;
   }

   @Override
   public boolean has(String playerName, String worldName, double amount) {
      return this.has(playerName, amount);
   }

   @Override
   public boolean has(OfflinePlayer player, String worldName, double amount) {
      return this.has(player, amount);
   }

   @Override
   public EconomyResponse withdrawPlayer(String playerName, double amount) {
      return this.withdrawPlayer(byName(playerName), amount);
   }

   @Override
   public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
      this.store.ensureAccount(player);
      return this.response(amount, this.store.withdraw(player.getUniqueId(), amount), player, "Insufficient funds");
   }

   @Override
   public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount) {
      return this.withdrawPlayer(playerName, amount);
   }

   @Override
   public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount) {
      return this.withdrawPlayer(player, amount);
   }

   @Override
   public EconomyResponse depositPlayer(String playerName, double amount) {
      return this.depositPlayer(byName(playerName), amount);
   }

   @Override
   public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
      this.store.ensureAccount(player);
      return this.response(amount, this.store.deposit(player.getUniqueId(), amount), player, "Invalid amount or balance limit reached");
   }

   @Override
   public EconomyResponse depositPlayer(String playerName, String worldName, double amount) {
      return this.depositPlayer(playerName, amount);
   }

   @Override
   public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount) {
      return this.depositPlayer(player, amount);
   }

   @Override
   public EconomyResponse createBank(String name, String player) {
      return noBanks();
   }

   @Override
   public EconomyResponse createBank(String name, OfflinePlayer player) {
      return noBanks();
   }

   @Override
   public EconomyResponse deleteBank(String name) {
      return noBanks();
   }

   @Override
   public EconomyResponse bankBalance(String name) {
      return noBanks();
   }

   @Override
   public EconomyResponse bankHas(String name, double amount) {
      return noBanks();
   }

   @Override
   public EconomyResponse bankWithdraw(String name, double amount) {
      return noBanks();
   }

   @Override
   public EconomyResponse bankDeposit(String name, double amount) {
      return noBanks();
   }

   @Override
   public EconomyResponse isBankOwner(String name, String playerName) {
      return noBanks();
   }

   @Override
   public EconomyResponse isBankOwner(String name, OfflinePlayer player) {
      return noBanks();
   }

   @Override
   public EconomyResponse isBankMember(String name, String playerName) {
      return noBanks();
   }

   @Override
   public EconomyResponse isBankMember(String name, OfflinePlayer player) {
      return noBanks();
   }

   @Override
   public List<String> getBanks() {
      return List.of();
   }

   @Override
   public boolean createPlayerAccount(String playerName) {
      return this.createPlayerAccount(byName(playerName));
   }

   @Override
   public boolean createPlayerAccount(OfflinePlayer player) {
      boolean existed = this.store.hasAccount(player.getUniqueId());
      this.store.ensureAccount(player);
      return !existed;
   }

   @Override
   public boolean createPlayerAccount(String playerName, String worldName) {
      return this.createPlayerAccount(playerName);
   }

   @Override
   public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
      return this.createPlayerAccount(player);
   }
}
