package admingui.panel.economy;

import admingui.panel.extras.AsyncYamlSaver;
import java.io.File;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Built-in money. Balances live in memory and autosave to {@code economy.yml}. Safe to call from any thread:
 * other plugins sometimes use Vault from async tasks.
 */
public final class EconomyStore {
   private static EconomyStore instance;

   private final JavaPlugin plugin;
   private final File file;
   private final Map<UUID, Double> balances = new ConcurrentHashMap<>();
   private final Map<UUID, String> names = new ConcurrentHashMap<>();
   private volatile boolean dirty;
   private BukkitTask autosave;

   public EconomyStore(JavaPlugin plugin) {
      this.plugin = plugin;
      this.file = new File(plugin.getDataFolder(), "economy.yml");
   }

   public static EconomyStore get() {
      return instance;
   }

   public void start() {
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(this.file);
      ConfigurationSection accounts = yaml.getConfigurationSection("accounts");
      if (accounts != null) {
         for (String key : accounts.getKeys(false)) {
            try {
               UUID id = UUID.fromString(key);
               this.balances.put(id, accounts.getDouble(key + ".balance"));
               String name = accounts.getString(key + ".name");
               if (name != null) {
                  this.names.put(id, name);
               }
            } catch (IllegalArgumentException ignored) {
            }
         }
      }
      instance = this;
      this.autosave = Bukkit.getScheduler().runTaskTimer(this.plugin, () -> {
         if (this.dirty) {
            this.save();
         }
      }, 200L, 200L);
   }

   public void shutdown() {
      if (this.autosave != null) {
         this.autosave.cancel();
      }
      this.save();
      if (instance == this) {
         instance = null;
      }
   }

   private void save() {
      this.dirty = false;
      Map<UUID, Double> balances = Map.copyOf(this.balances);
      Map<UUID, String> names = Map.copyOf(this.names);
      AsyncYamlSaver.save(this.plugin, this.file, () -> {
         YamlConfiguration yaml = new YamlConfiguration();
         balances.forEach((id, balance) -> {
            yaml.set("accounts." + id + ".balance", balance);
            yaml.set("accounts." + id + ".name", names.get(id));
         });
         return yaml.saveToString();
      });
   }

   FileConfiguration config() {
      return this.plugin.getConfig();
   }

   public String currencySingular() {
      return this.config().getString("economy.currency-singular", "coin");
   }

   public String currencyPlural() {
      return this.config().getString("economy.currency-plural", "coins");
   }

   public String format(double amount) {
      String symbol = this.config().getString("economy.symbol", "$");
      return symbol + String.format("%,.2f", amount);
   }

   /** Money is kept to 2 decimal places so balances never drift with floating-point leftovers. */
   static double round(double amount) {
      return BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP).doubleValue();
   }

   public boolean hasAccount(UUID player) {
      return this.balances.containsKey(player);
   }

   /** Creates the account with the starting balance if it doesn't exist yet. */
   public void ensureAccount(OfflinePlayer player) {
      if (this.balances.putIfAbsent(player.getUniqueId(), round(this.config().getDouble("economy.starting-balance", 100.0))) == null) {
         this.dirty = true;
      }
      if (player.getName() != null && !player.getName().equals(this.names.put(player.getUniqueId(), player.getName()))) {
         this.dirty = true;
      }
   }

   public double balance(UUID player) {
      return this.balances.getOrDefault(player, 0.0);
   }

   /** Takes money. False (and nothing changes) if the amount is invalid or the balance is too low. */
   public boolean withdraw(UUID player, double amount) {
      if (!valid(amount)) {
         return false;
      }
      double rounded = round(amount);
      boolean[] ok = {false};
      this.balances.compute(player, (id, balance) -> {
         double current = balance == null ? 0.0 : balance;
         if (current + 1e-9 < rounded) {
            return balance;
         }
         ok[0] = true;
         return round(current - rounded);
      });
      if (ok[0]) {
         this.dirty = true;
      }
      return ok[0];
   }

   /** Adds money, up to {@code economy.max-balance}. False if the amount is invalid or would pass the cap. */
   public boolean deposit(UUID player, double amount) {
      if (!valid(amount)) {
         return false;
      }
      double max = this.config().getDouble("economy.max-balance", 1_000_000_000_000.0);
      boolean[] ok = {false};
      this.balances.compute(player, (id, balance) -> {
         double next = round((balance == null ? 0.0 : balance) + amount);
         if (next > max) {
            return balance;
         }
         ok[0] = true;
         return next;
      });
      if (ok[0]) {
         this.dirty = true;
      }
      return ok[0];
   }

   public void set(UUID player, double amount) {
      this.balances.put(player, round(Math.max(0.0, amount)));
      this.dirty = true;
   }

   private static boolean valid(double amount) {
      return amount >= 0.0 && !Double.isNaN(amount) && !Double.isInfinite(amount);
   }

   public record Entry(UUID player, String name, double balance) {
   }

   public List<Entry> top() {
      List<Entry> out = new ArrayList<>();
      this.balances.forEach((id, balance) -> out.add(new Entry(id, this.names.getOrDefault(id, id.toString().substring(0, 8)), balance)));
      out.sort((a, b) -> Double.compare(b.balance(), a.balance()));
      return out;
   }

   /** Finds a known account by player name (case-insensitive), including offline players. */
   public UUID findByName(String name) {
      for (Map.Entry<UUID, String> entry : this.names.entrySet()) {
         if (entry.getValue().equalsIgnoreCase(name)) {
            return entry.getKey();
         }
      }
      return null;
   }
}
