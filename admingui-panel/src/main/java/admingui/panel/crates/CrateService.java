package admingui.panel.crates;

import admingui.panel.admin.Tools;
import admingui.panel.extras.AsyncYamlSaver;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.hooks.VaultHook;
import admingui.panel.text.Messages;
import admingui.panel.text.Text;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Crates and keys. Owns the definitions ({@code crates.yml}), player data ({@code crate-data.yml}), opening
 * (the prize is always picked here, on the server, before any animation starts), buying and selling keys, and
 * physical crates in the world. Main thread only.
 */
public final class CrateService implements Listener {
   /** A button the crate system adds to the main /shop menu. */
   public record ShopButton(int slot, ItemStack icon, Consumer<Menu.Click> action) {
   }

   private static final String DEFINITIONS = "crates.yml";
   private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
   private static CrateService instance;

   final JavaPlugin plugin;
   final CrateData data;
   KeyItems keyItems;
   private final File definitionsFile;
   private final File logFile;
   final Map<String, Crate> crates = new LinkedHashMap<>();
   final Map<String, CrateKey> keys = new LinkedHashMap<>();
   private final Map<Crate.Spot, String> spots = new HashMap<>();
   private final Map<Crate.Spot, UUID> holograms = new HashMap<>();
   final Map<UUID, OpeningMenu> opening = new HashMap<>();
   private final NamespacedKey hologramTag;
   private final List<BukkitTask> tasks = new ArrayList<>();
   private ExecutorService logWriter;
   Random random = new java.security.SecureRandom();

   // settings
   boolean openFromMenu = true;
   boolean requireFreeSlot = true;
   boolean blockCreative = true;
   int historySize = 50;
   int logSize = 500;
   Rarity broadcastRarity = Rarity.LEGENDARY;
   boolean shopEnabled = true;
   int shopCratesSlot = 6;
   int shopBuySlot = 7;
   int shopSellSlot = 8;

   public CrateService(JavaPlugin plugin) {
      this.plugin = plugin;
      this.data = new CrateData(plugin);
      this.definitionsFile = new File(plugin.getDataFolder(), DEFINITIONS);
      this.logFile = new File(plugin.getDataFolder(), "crates.log");
      this.hologramTag = new NamespacedKey(plugin, "crate_hologram");
   }

   public static CrateService get() {
      return instance;
   }

   public void start() {
      this.data.load();
      this.keyItems = new KeyItems(this.plugin, this.data.secret());
      this.loadDefinitions();
      instance = this;
      Bukkit.getPluginManager().registerEvents(this, this.plugin);
      this.tasks.add(Bukkit.getScheduler().runTaskTimer(this.plugin, this::particles, 40L, 10L));
      this.tasks.add(Bukkit.getScheduler().runTaskTimer(this.plugin, this::refreshHolograms, 20L, 100L));
      for (Player player : Bukkit.getOnlinePlayers()) {
         this.deliverPending(player);
      }
   }

   public void reload() {
      this.removeHolograms();
      this.loadDefinitions();
      this.refreshHolograms();
   }

   public void shutdown() {
      for (OpeningMenu menu : new ArrayList<>(this.opening.values())) {
         menu.finishNow();
      }
      this.opening.clear();
      for (BukkitTask task : this.tasks) {
         task.cancel();
      }
      this.tasks.clear();
      org.bukkit.event.HandlerList.unregisterAll(this);
      this.removeHolograms();
      this.data.save();
      if (this.logWriter != null) {
         this.logWriter.shutdown();
         try {
            this.logWriter.awaitTermination(5L, TimeUnit.SECONDS);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         }
         this.logWriter = null;
      }
      if (instance == this) {
         instance = null;
      }
   }

   // ---------------------------------------------------------------- crates.yml

   private void loadDefinitions() {
      if (!this.definitionsFile.exists()) {
         this.plugin.saveResource(DEFINITIONS, false);
      }
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(this.definitionsFile);
      this.openFromMenu = yaml.getBoolean("settings.open-from-menu", true);
      this.requireFreeSlot = yaml.getBoolean("settings.require-free-slot", true);
      this.blockCreative = yaml.getBoolean("settings.block-creative", true);
      this.historySize = Math.max(1, Math.min(500, yaml.getInt("settings.history-size", 50)));
      this.logSize = Math.max(10, Math.min(10000, yaml.getInt("settings.log-size", 500)));
      String broadcast = yaml.getString("settings.broadcast-rarity", "LEGENDARY");
      this.broadcastRarity = "NONE".equalsIgnoreCase(broadcast) ? null : Rarity.parse(broadcast, Rarity.LEGENDARY);
      this.shopEnabled = yaml.getBoolean("settings.shop.enabled", true);
      this.shopCratesSlot = yaml.getInt("settings.shop.crates-slot", 6);
      this.shopBuySlot = yaml.getInt("settings.shop.buy-keys-slot", 7);
      this.shopSellSlot = yaml.getInt("settings.shop.sell-keys-slot", 8);

      this.keys.clear();
      ConfigurationSection keys = yaml.getConfigurationSection("keys");
      if (keys != null) {
         for (String id : keys.getKeys(false)) {
            ConfigurationSection section = keys.getConfigurationSection(id);
            if (section != null && validId(id.toLowerCase(Locale.ROOT))) {
               this.keys.put(id.toLowerCase(Locale.ROOT), CrateKey.load(id.toLowerCase(Locale.ROOT), section));
            }
         }
      }
      this.crates.clear();
      ConfigurationSection crates = yaml.getConfigurationSection("crates");
      if (crates != null) {
         for (String id : crates.getKeys(false)) {
            ConfigurationSection section = crates.getConfigurationSection(id);
            if (section != null && validId(id.toLowerCase(Locale.ROOT))) {
               Crate crate = Crate.load(id.toLowerCase(Locale.ROOT), section);
               if (!this.keys.containsKey(crate.keyId)) {
                  this.plugin.getLogger().warning("crates.yml: crate '" + crate.id + "' uses key '" + crate.keyId + "', which doesn't exist. It can't be opened until you fix that.");
               }
               this.crates.put(crate.id, crate);
            }
         }
      }
      this.indexSpots();
   }

   private void indexSpots() {
      this.spots.clear();
      for (Crate crate : this.crates.values()) {
         for (Crate.Spot spot : crate.locations) {
            String other = this.spots.putIfAbsent(spot, crate.id);
            if (other != null) {
               this.plugin.getLogger().warning("crates.yml: " + spot + " is linked to both '" + other + "' and '" + crate.id + "'. Using '" + other + "'.");
            }
         }
      }
   }

   /** Writes crates.yml from what's in memory (after a change in the admin menus). */
   void saveDefinitions() {
      this.indexSpots();
      // redraw holograms so name and line changes show straight away
      this.removeHolograms();
      this.refreshHolograms();
      AsyncYamlSaver.save(this.plugin, this.definitionsFile, () -> {
         YamlConfiguration yaml = new YamlConfiguration();
         yaml.options().setHeader(List.of("AdminGUIPanel crates and keys. Edit in game with /panel > Crates, or here and run /crate reload.",
            "Saving from the admin menus rewrites this file (comments are not kept). See the bundled crates.yml for help."));
         yaml.set("settings.open-from-menu", this.openFromMenu);
         yaml.set("settings.require-free-slot", this.requireFreeSlot);
         yaml.set("settings.block-creative", this.blockCreative);
         yaml.set("settings.history-size", this.historySize);
         yaml.set("settings.log-size", this.logSize);
         yaml.set("settings.broadcast-rarity", this.broadcastRarity == null ? "NONE" : this.broadcastRarity.name());
         yaml.set("settings.shop.enabled", this.shopEnabled);
         yaml.set("settings.shop.crates-slot", this.shopCratesSlot);
         yaml.set("settings.shop.buy-keys-slot", this.shopBuySlot);
         yaml.set("settings.shop.sell-keys-slot", this.shopSellSlot);
         ConfigurationSection keys = yaml.createSection("keys");
         for (CrateKey key : this.keys.values()) {
            key.save(keys.createSection(key.id));
         }
         ConfigurationSection crates = yaml.createSection("crates");
         for (Crate crate : this.crates.values()) {
            crate.save(crates.createSection(crate.id));
         }
         return yaml.saveToString();
      });
   }

   static boolean validId(String id) {
      return id != null && id.matches("[a-z0-9_-]{1,32}");
   }

   public Collection<Crate> crates() {
      return this.crates.values();
   }

   public Crate crate(String id) {
      return id == null ? null : this.crates.get(id.toLowerCase(Locale.ROOT));
   }

   public CrateKey key(String id) {
      return id == null ? null : this.keys.get(id.toLowerCase(Locale.ROOT));
   }

   public Collection<CrateKey> keyTypes() {
      return this.keys.values();
   }

   /** A key by its id, or else the key of the crate with that id. */
   CrateKey keyOrCrateKey(String id) {
      CrateKey key = this.key(id);
      if (key == null && this.crate(id) != null) {
         key = this.key(this.crate(id).keyId);
      }
      return key;
   }

   static String plain(String text) {
      return PlainTextComponentSerializer.plainText().serialize(Text.parse(text == null ? "" : text));
   }

   /** Money to the cent, rounded the same way as the economy. */
   static double round(double amount) {
      return java.math.BigDecimal.valueOf(amount).setScale(2, java.math.RoundingMode.HALF_UP).doubleValue();
   }

   static String money(double amount) {
      return VaultHook.format(round(amount));
   }

   static boolean isAdmin(org.bukkit.command.CommandSender sender) {
      return Tools.can(sender, "crates");
   }

   // ---------------------------------------------------------------- keys

   /** Keys stored for the player (given while offline, bought with a full inventory, or put away). */
   public int storedKeys(UUID player, String keyId) {
      CrateData.PlayerData data = this.data.existing(player);
      return data == null ? 0 : data.keys(keyId);
   }

   /** Genuine keys the player carries. */
   public int carriedKeys(Player player, String keyId) {
      return this.keyItems.count(player.getInventory(), keyId);
   }

   /** Stored plus carried. */
   public int totalKeys(Player player, String keyId) {
      return this.storedKeys(player.getUniqueId(), keyId) + this.carriedKeys(player, keyId);
   }

   public ItemStack keyItem(CrateKey key, int amount) {
      return this.keyItems.create(key, amount);
   }

   /** The key id of a genuine key item, or null. */
   public String keyIdOf(ItemStack item) {
      return this.keyItems.keyId(item);
   }

   private void addStored(UUID player, String keyId, int amount) {
      CrateData.PlayerData data = this.data.player(player);
      data.keys.merge(keyId, amount, Integer::sum);
      if (data.keys.get(keyId) <= 0) {
         data.keys.remove(keyId);
      }
   }

   /**
    * Puts {@code amount} keys in the player's inventory; whatever doesn't fit (or everything, for offline players)
    * is stored for them. Returns how many were stored instead of handed over.
    */
   int deliverKeys(OfflinePlayer target, CrateKey key, int amount) {
      int stored = amount;
      Player online = target.getPlayer();
      if (online != null && online.isOnline()) {
         int left = amount;
         int max = Math.max(1, key.material.getMaxStackSize());
         while (left > 0) {
            int stack = Math.min(left, max);
            Map<Integer, ItemStack> rest = online.getInventory().addItem(this.keyItems.create(key, stack));
            int notFit = rest.values().stream().mapToInt(ItemStack::getAmount).sum();
            left -= stack;
            if (notFit > 0) {
               left += notFit;
               break;
            }
         }
         stored = left;
      }
      if (stored > 0) {
         this.addStored(target.getUniqueId(), key.id, stored);
      }
      this.rememberName(target);
      this.data.save();
      return stored;
   }

   private void rememberName(OfflinePlayer player) {
      if (player.getName() != null) {
         this.data.player(player.getUniqueId()).name = player.getName();
      }
   }

   /** Staff gives keys. */
   public void giveKeys(OfflinePlayer target, CrateKey key, int amount, String by) {
      int stored = this.deliverKeys(target, key, amount);
      this.log("GIVE", target, key.id, amount, 0.0, by);
      Player online = target.getPlayer();
      if (online != null) {
         Messages.send(online, "crates.keys-received", "amount", String.valueOf(amount), "!key", Text.legacyToMini(key.name));
         if (stored > 0) {
            Messages.send(online, "crates.keys-stored", "amount", String.valueOf(stored));
         }
      }
   }

   /** Staff removes keys: stored ones first, then carried ones if the player is online. Returns how many. */
   public int takeKeys(OfflinePlayer target, CrateKey key, int amount, String by) {
      int taken = 0;
      CrateData.PlayerData data = this.data.existing(target.getUniqueId());
      if (data != null) {
         int fromStore = Math.min(amount, data.keys(key.id));
         this.addStored(target.getUniqueId(), key.id, -fromStore);
         taken += fromStore;
      }
      Player online = target.getPlayer();
      if (online != null && taken < amount) {
         taken += this.keyItems.take(online.getInventory(), key.id, amount - taken);
      }
      if (taken > 0) {
         this.log("TAKE", target, key.id, taken, 0.0, by);
         this.data.save();
      }
      return taken;
   }

   /** Moves stored keys into the player's inventory, as many as fit (up to {@code amount}). */
   public int withdrawKeys(Player player, CrateKey key, int amount) {
      int stored = this.storedKeys(player.getUniqueId(), key.id);
      int wanted = Math.min(amount, stored);
      if (wanted <= 0) {
         Messages.send(player, "crates.no-stored-keys");
         return 0;
      }
      this.addStored(player.getUniqueId(), key.id, -wanted);
      int back = this.deliverKeys(player, key, wanted);
      int moved = wanted - back;
      if (moved <= 0) {
         Messages.send(player, "crates.inventory-full");
      } else {
         Messages.send(player, "crates.keys-withdrawn", "amount", String.valueOf(moved), "!key", Text.legacyToMini(key.name));
      }
      return moved;
   }

   /** Buys one offer of {@code key}. {@code offer} must still be one of the key's current offers. */
   public boolean buy(Player player, CrateKey key, CrateKey.Bundle offer) {
      if (this.keys.get(key.id) != key || !key.offers().contains(offer)) {
         Messages.send(player, "crates.offer-changed");
         return false;
      }
      if (!VaultHook.available()) {
         Messages.send(player, "economy.unavailable");
         return false;
      }
      double price = round(offer.price());
      if (!VaultHook.withdraw(player, price)) {
         Messages.send(player, "crates.cannot-afford", "price", money(price), "balance", money(VaultHook.balance(player)));
         return false;
      }
      int stored = this.deliverKeys(player, key, offer.amount());
      this.log("BUY", player, key.id, offer.amount(), price, player.getName());
      Messages.send(player, "crates.bought", "amount", String.valueOf(offer.amount()), "!key", Text.legacyToMini(key.name), "price", money(price));
      if (stored > 0) {
         Messages.send(player, "crates.keys-stored", "amount", String.valueOf(stored));
      }
      return true;
   }

   /** How many {@code key}s the player could sell right now (carried + stored, capped by the sale and daily limits). */
   public int sellable(Player player, CrateKey key) {
      if (!key.sellable()) {
         return 0;
      }
      int have = this.totalKeys(player, key.id);
      int max = Math.min(have, key.maxPerSale);
      if (key.maxPerDay > 0) {
         max = Math.min(max, Math.max(0, key.maxPerDay - this.soldToday(player.getUniqueId(), key.id)));
      }
      return Math.max(0, max);
   }

   private int soldToday(UUID player, String keyId) {
      CrateData.PlayerData data = this.data.existing(player);
      if (data == null || !LocalDate.now().toString().equals(data.soldDay)) {
         return 0;
      }
      return data.soldToday.getOrDefault(keyId, 0);
   }

   /** Sells up to {@code amount} genuine keys (carried first, then stored). */
   public boolean sell(Player player, CrateKey key, int amount) {
      if (this.keys.get(key.id) != key || !key.sellable()) {
         Messages.send(player, "crates.not-sellable");
         return false;
      }
      if (this.blockCreative && player.getGameMode() == GameMode.CREATIVE && !isAdmin(player)) {
         Messages.send(player, "crates.creative");
         return false;
      }
      if (!VaultHook.available()) {
         Messages.send(player, "economy.unavailable");
         return false;
      }
      int limit = this.sellable(player, key);
      int count = Math.min(amount, limit);
      if (count <= 0) {
         if (key.maxPerDay > 0 && this.soldToday(player.getUniqueId(), key.id) >= key.maxPerDay) {
            Messages.send(player, "crates.sell-daily-limit", "limit", String.valueOf(key.maxPerDay));
         } else {
            Messages.send(player, "crates.no-keys-to-sell");
         }
         return false;
      }
      int fromInventory = this.keyItems.take(player.getInventory(), key.id, count);
      int fromStore = count - fromInventory;
      if (fromStore > 0) {
         this.addStored(player.getUniqueId(), key.id, -fromStore);
      }
      double total = round(key.sellPrice * count);
      if (!VaultHook.deposit(player, total)) {
         // give everything back exactly where it came from
         if (fromStore > 0) {
            this.addStored(player.getUniqueId(), key.id, fromStore);
         }
         if (fromInventory > 0) {
            this.deliverKeys(player, key, fromInventory);
         }
         this.data.save();
         Messages.send(player, "shop.payment-failed");
         return false;
      }
      CrateData.PlayerData data = this.data.player(player.getUniqueId());
      String today = LocalDate.now().toString();
      if (!today.equals(data.soldDay)) {
         data.soldDay = today;
         data.soldToday.clear();
      }
      data.soldToday.merge(key.id, count, Integer::sum);
      this.rememberName(player);
      this.data.save();
      this.log("SELL", player, key.id, count, total, player.getName());
      Messages.send(player, "crates.sold", "amount", String.valueOf(count), "!key", Text.legacyToMini(key.name), "price", money(total));
      return true;
   }

   // ---------------------------------------------------------------- opening

   /** Rewards this player can still win from {@code crate}. */
   List<CrateReward> pool(UUID player, Crate crate) {
      CrateData.PlayerData data = this.data.existing(player);
      List<CrateReward> pool = new ArrayList<>();
      for (CrateReward reward : crate.rewards.values()) {
         if (reward.weight > 0.0 && !(reward.oncePerPlayer && data != null && data.won.contains(crate.id + ":" + reward.id))) {
            pool.add(reward);
         }
      }
      return pool;
   }

   /** Picks a reward by weight. Package-private so tests can check the odds. */
   CrateReward roll(List<CrateReward> pool) {
      double total = 0.0;
      for (CrateReward reward : pool) {
         total += reward.weight;
      }
      double pick = this.random.nextDouble() * total;
      for (CrateReward reward : pool) {
         pick -= reward.weight;
         if (pick < 0.0) {
            return reward;
         }
      }
      return pool.get(pool.size() - 1);
   }

   static boolean hasFreeSlot(Player player) {
      for (ItemStack item : player.getInventory().getStorageContents()) {
         if (item == null || item.getType().isAir()) {
            return true;
         }
      }
      return false;
   }

   /** Why the player can't open the crate (a messages.yml key), or null if they can (ignoring keys). */
   String blocker(Player player, Crate crate, boolean atCrate) {
      if (this.opening.containsKey(player.getUniqueId())) {
         return "crates.already-opening";
      }
      if (!crate.enabled) {
         return "crates.disabled";
      }
      if (!player.hasPermission("adminpanel.crates.use") || !crate.permission.isBlank() && !player.hasPermission(crate.permission)) {
         return "crates.no-permission";
      }
      if (!atCrate && !this.openFromMenu) {
         return "crates.open-at-crate";
      }
      if (this.blockCreative && player.getGameMode() == GameMode.CREATIVE && !isAdmin(player)) {
         return "crates.creative";
      }
      if (this.key(crate.keyId) == null) {
         return "crates.broken";
      }
      if (this.pool(player.getUniqueId(), crate).isEmpty()) {
         return "crates.empty";
      }
      if (this.requireFreeSlot && !hasFreeSlot(player)) {
         return "crates.inventory-full";
      }
      return null;
   }

   /**
    * Opens {@code crate} for the player: checks everything, takes one key (carried first, then stored), picks the
    * prize, remembers it, and only then starts the animation. The animation just shows the prize already picked.
    */
   public boolean open(Player player, Crate crate, boolean atCrate) {
      CrateData.PlayerData data = this.data.player(player.getUniqueId());
      if (data.pending != null && !this.opening.containsKey(player.getUniqueId())) {
         this.deliverPending(player);
      }
      String blocker = this.blocker(player, crate, atCrate);
      if (blocker != null) {
         Messages.send(player, blocker, "!crate", Text.legacyToMini(crate.name));
         return false;
      }
      CrateKey key = this.key(crate.keyId);
      boolean fromInventory = this.keyItems.take(player.getInventory(), key.id, 1) == 1;
      if (!fromInventory) {
         if (data.keys(key.id) <= 0) {
            Messages.send(player, "crates.no-key", "!key", Text.legacyToMini(key.name), "!crate", Text.legacyToMini(crate.name));
            this.sound(player, "entity.villager.no", 1.0F);
            return false;
         }
         this.addStored(player.getUniqueId(), key.id, -1);
      }
      List<CrateReward> pool = this.pool(player.getUniqueId(), crate);
      CrateReward reward = this.roll(pool);
      data.pending = new CrateData.Pending(crate.id, reward.id, key.id);
      data.opened++;
      this.rememberName(player);
      this.data.save();
      this.logLine("OPEN " + player.getName() + " (" + player.getUniqueId() + ") crate=" + crate.id + " reward=" + reward.id
         + " rarity=" + reward.rarity + " key-from=" + (fromInventory ? "inventory" : "storage"));

      OpeningMenu menu = new OpeningMenu(this, player, crate, reward, pool, atCrate);
      this.opening.put(player.getUniqueId(), menu);
      menu.start();
      return true;
   }

   /** Called once by the animation (or straight away) to hand over the prize that was picked. */
   void finish(Player player, Crate crate, CrateReward reward, OpeningMenu menu) {
      if (menu != null) {
         this.opening.remove(player.getUniqueId(), menu);
      }
      CrateData.PlayerData data = this.data.player(player.getUniqueId());
      if (data.pending == null || !crate.id.equals(data.pending.crate()) || !reward.id.equals(data.pending.reward())) {
         return; // already given (never give a prize twice)
      }
      data.pending = null;
      if (reward.oncePerPlayer) {
         data.won.add(crate.id + ":" + reward.id);
      }
      this.data.addHistory(player.getUniqueId(), new CrateData.History(System.currentTimeMillis(), crate.id, plain(crate.name), reward.id,
         reward.plainName(), reward.rarity), this.historySize);
      this.data.save();
      this.grant(player, reward);

      Messages.send(player, "crates.won", "!reward", Text.legacyToMini(reward.displayName()), "!rarity", reward.rarity.tag(),
         "!crate", Text.legacyToMini(crate.name));
      boolean announce = reward.broadcast != null ? reward.broadcast : this.broadcastRarity != null && reward.rarity.compareTo(this.broadcastRarity) >= 0;
      if (announce) {
         for (Player online : Bukkit.getOnlinePlayers()) {
            Messages.send(online, "crates.broadcast", "player", player.getName(), "!reward", Text.legacyToMini(reward.displayName()),
               "!rarity", reward.rarity.tag(), "!crate", Text.legacyToMini(crate.name));
         }
      }
   }

   /** Gives the reward's item (overflow waits in the player's unclaimed prizes) and runs its commands. */
   private void grant(Player player, CrateReward reward) {
      if (reward.giveItem) {
         Map<Integer, ItemStack> rest = player.getInventory().addItem(reward.item());
         if (!rest.isEmpty()) {
            this.data.player(player.getUniqueId()).unclaimed.addAll(rest.values());
            this.data.save();
            Messages.send(player, "crates.prize-stored");
         }
      }
      for (String command : reward.commands) {
         String line = command.replace("<player>", player.getName()).replace("{player}", player.getName())
            .replace("%player%", player.getName()).replace("<uuid>", player.getUniqueId().toString()).replaceFirst("^/", "");
         try {
            if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line)) {
               this.plugin.getLogger().warning("Crate reward '" + reward.id + "' ran an unknown command: " + line);
            }
         } catch (RuntimeException error) {
            this.plugin.getLogger().log(Level.WARNING, "Crate reward '" + reward.id + "' command failed: " + line, error);
         }
      }
   }

   /** Gives a prize picked before a restart or disconnect. If the crate or prize was deleted since, refunds the key. */
   void deliverPending(Player player) {
      CrateData.PlayerData data = this.data.existing(player.getUniqueId());
      if (data == null || data.pending == null || this.opening.containsKey(player.getUniqueId())) {
         return;
      }
      CrateData.Pending pending = data.pending;
      Crate crate = this.crate(pending.crate());
      CrateReward reward = crate == null ? null : crate.rewards.get(pending.reward());
      if (reward == null) {
         data.pending = null;
         if (pending.key() != null && this.keys.containsKey(pending.key())) {
            this.addStored(player.getUniqueId(), pending.key(), 1);
         }
         this.data.save();
         this.logLine("REFUND " + player.getName() + " crate=" + pending.crate() + " reward=" + pending.reward() + " (deleted)");
         Messages.send(player, "crates.refunded");
         return;
      }
      this.finish(player, crate, reward, null);
   }

   /** Gives the player their unclaimed prizes, as many as fit. */
   public void claim(Player player) {
      CrateData.PlayerData data = this.data.existing(player.getUniqueId());
      if (data == null || data.unclaimed.isEmpty()) {
         Messages.send(player, "crates.nothing-to-claim");
         return;
      }
      List<ItemStack> left = new ArrayList<>();
      int given = 0;
      for (ItemStack item : data.unclaimed) {
         Map<Integer, ItemStack> rest = player.getInventory().addItem(item.clone());
         left.addAll(rest.values());
         given += item.getAmount() - rest.values().stream().mapToInt(ItemStack::getAmount).sum();
      }
      data.unclaimed.clear();
      data.unclaimed.addAll(left);
      this.data.save();
      if (given == 0) {
         Messages.send(player, "crates.inventory-full");
      } else {
         Messages.send(player, left.isEmpty() ? "crates.claimed" : "crates.claimed-some", "amount", String.valueOf(given));
      }
   }

   // ---------------------------------------------------------------- effects

   void sound(Player player, String key, float pitch) {
      if (key == null || key.isBlank()) {
         return;
      }
      try {
         player.playSound(Sound.sound(Key.key(key.toLowerCase(Locale.ROOT)), Sound.Source.MASTER, 0.8F, pitch));
      } catch (RuntimeException ignored) {
         // bad sound name in the config
      }
   }

   void revealEffects(Player player, Crate crate, CrateReward reward) {
      this.sound(player, crate.winSound.isBlank() ? reward.rarity.sound() : crate.winSound, 1.0F);
      try {
         player.showTitle(Title.title(Text.parse(reward.rarity.tag()), Text.parse(reward.displayName())));
      } catch (RuntimeException ignored) {
         // titles are cosmetic
      }
      if (reward.rarity.compareTo(Rarity.EPIC) >= 0) {
         try {
            Particle burst = reward.rarity.compareTo(Rarity.LEGENDARY) >= 0 ? Particle.TOTEM_OF_UNDYING : Particle.FIREWORK;
            player.getWorld().spawnParticle(burst, player.getLocation().add(0.0, 1.0, 0.0), 40, 0.5, 0.8, 0.5, 0.2);
         } catch (RuntimeException | NoSuchFieldError ignored) {
            // particle missing on this version
         }
      }
   }

   static Particle particle(String name) {
      if (name == null || name.isBlank()) {
         return null;
      }
      try {
         Particle particle = Particle.valueOf(name.trim().toUpperCase(Locale.ROOT));
         return particle.getDataType() == Void.class ? particle : null;
      } catch (RuntimeException e) {
         return null;
      }
   }

   private void particles() {
      for (Crate crate : this.crates.values()) {
         Particle particle = particle(crate.particle);
         if (particle == null || !crate.enabled) {
            continue;
         }
         for (Crate.Spot spot : crate.locations) {
            if (!spot.loaded()) {
               continue;
            }
            Location center = spot.center().add(0.0, 0.5, 0.0);
            if (!nearbyPlayer(center, 32.0)) {
               continue;
            }
            try {
               double angle = (System.currentTimeMillis() / 150L % 20L) / 20.0 * Math.PI * 2.0;
               for (int i = 0; i < 2; i++) {
                  double a = angle + i * Math.PI;
                  center.getWorld().spawnParticle(particle, center.clone().add(Math.cos(a) * 0.7, 0.4, Math.sin(a) * 0.7), 1, 0.0, 0.0, 0.0, 0.0);
               }
            } catch (RuntimeException ignored) {
               // particle not usable here
            }
         }
      }
   }

   private static boolean nearbyPlayer(Location center, double range) {
      for (Player player : center.getWorld().getPlayers()) {
         if (player.getLocation().distanceSquared(center) <= range * range) {
            return true;
         }
      }
      return false;
   }

   // ---------------------------------------------------------------- holograms

   private void refreshHolograms() {
      for (Crate crate : this.crates.values()) {
         for (Crate.Spot spot : crate.locations) {
            if (!crate.id.equals(this.spots.get(spot))) {
               continue;
            }
            UUID existing = this.holograms.get(spot);
            Entity entity = existing == null ? null : Bukkit.getEntity(existing);
            boolean wanted = !crate.hologram.isEmpty() && spot.loaded();
            if (!wanted) {
               if (entity != null) {
                  entity.remove();
               }
               this.holograms.remove(spot);
               continue;
            }
            if (entity == null || !entity.isValid()) {
               this.spawnHologram(spot, crate);
            }
         }
      }
   }

   private void spawnHologram(Crate.Spot spot, Crate crate) {
      try {
         World world = spot.bukkitWorld();
         Location at = spot.center().add(0.0, Math.max(0.0, Math.min(5.0, crate.hologramHeight)), 0.0);
         CrateKey key = this.key(crate.keyId);
         List<Component> lines = new ArrayList<>();
         for (String line : crate.hologram) {
            lines.add(Text.parse(line, "!crate", Text.legacyToMini(crate.name), "!key", key == null ? "?" : Text.legacyToMini(key.name)));
         }
         Component text = Component.join(net.kyori.adventure.text.JoinConfiguration.newlines(), lines);
         TextDisplay display = world.spawn(at, TextDisplay.class, entity -> {
            entity.text(text);
            entity.setBillboard(Display.Billboard.CENTER);
            entity.setPersistent(false);
            entity.setShadowed(true);
            entity.getPersistentDataContainer().set(this.hologramTag, PersistentDataType.STRING, crate.id);
         });
         this.holograms.put(spot, display.getUniqueId());
      } catch (Throwable error) {
         // holograms are cosmetic; servers or test servers without display entities just don't get them
         this.holograms.remove(spot);
      }
   }

   private void removeHolograms() {
      for (UUID id : this.holograms.values()) {
         Entity entity = Bukkit.getEntity(id);
         if (entity != null) {
            entity.remove();
         }
      }
      this.holograms.clear();
   }

   // ---------------------------------------------------------------- physical crates

   /** The block the player looks at within 6 blocks, or null. */
   static Block targetBlock(Player player) {
      try {
         Block block = player.getTargetBlockExact(6);
         return block == null || block.getType().isAir() ? null : block;
      } catch (RuntimeException unsupported) {
         return null;
      }
   }

   Crate crateAt(Block block) {
      return block == null ? null : this.crate(this.spots.get(Crate.Spot.of(block)));
   }

   /** Links {@code block} to {@code crate}. False if another crate already uses it. */
   boolean link(Block block, Crate crate) {
      Crate.Spot spot = Crate.Spot.of(block);
      String other = this.spots.get(spot);
      if (other != null) {
         return other.equals(crate.id);
      }
      crate.locations.add(spot);
      this.saveDefinitions();
      this.refreshHolograms();
      return true;
   }

   void unlink(Crate crate, Crate.Spot spot) {
      crate.locations.remove(spot);
      UUID hologram = this.holograms.remove(spot);
      Entity entity = hologram == null ? null : Bukkit.getEntity(hologram);
      if (entity != null) {
         entity.remove();
      }
      this.saveDefinitions();
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onInteract(PlayerInteractEvent event) {
      if (event.getHand() != EquipmentSlot.HAND || event.getClickedBlock() == null) {
         return;
      }
      if (event.getAction() != Action.RIGHT_CLICK_BLOCK && event.getAction() != Action.LEFT_CLICK_BLOCK) {
         return;
      }
      Crate crate = this.crateAt(event.getClickedBlock());
      if (crate == null) {
         return;
      }
      Player player = event.getPlayer();
      // a sneaking admin in creative may break the block to remove the crate
      if (event.getAction() == Action.LEFT_CLICK_BLOCK && player.isSneaking() && isAdmin(player)) {
         return;
      }
      event.setCancelled(true);
      Crate.ClickAction action = event.getAction() == Action.RIGHT_CLICK_BLOCK ? crate.rightClick : crate.leftClick;
      switch (action) {
         case OPEN -> this.open(player, crate, true);
         case PREVIEW -> new PlayerMenus.PreviewMenu(this, player, crate, null).open();
         default -> {
         }
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onBreak(BlockBreakEvent event) {
      Crate crate = this.crateAt(event.getBlock());
      if (crate == null) {
         return;
      }
      Player player = event.getPlayer();
      if (player.isSneaking() && isAdmin(player)) {
         this.unlink(crate, Crate.Spot.of(event.getBlock()));
         Messages.send(player, "crates.admin.unlinked", "!crate", Text.legacyToMini(crate.name));
      } else {
         event.setCancelled(true);
         Messages.send(player, "crates.protected");
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onPlace(BlockPlaceEvent event) {
      if (this.keyItems.looksLikeKey(event.getItemInHand())) {
         event.setCancelled(true);
      }
   }

   @EventHandler
   public void onCraft(PrepareItemCraftEvent event) {
      for (ItemStack item : event.getInventory().getMatrix()) {
         if (this.keyItems.looksLikeKey(item)) {
            event.getInventory().setResult(null);
            return;
         }
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onFuel(FurnaceBurnEvent event) {
      if (this.keyItems.looksLikeKey(event.getFuel())) {
         event.setCancelled(true);
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onEntityExplode(EntityExplodeEvent event) {
      event.blockList().removeIf(block -> this.crateAt(block) != null);
   }

   @EventHandler(ignoreCancelled = true)
   public void onBlockExplode(BlockExplodeEvent event) {
      event.blockList().removeIf(block -> this.crateAt(block) != null);
   }

   @EventHandler(ignoreCancelled = true)
   public void onBurn(BlockBurnEvent event) {
      if (this.crateAt(event.getBlock()) != null) {
         event.setCancelled(true);
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onPistonExtend(BlockPistonExtendEvent event) {
      if (event.getBlocks().stream().anyMatch(block -> this.crateAt(block) != null)) {
         event.setCancelled(true);
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onPistonRetract(BlockPistonRetractEvent event) {
      if (event.getBlocks().stream().anyMatch(block -> this.crateAt(block) != null)) {
         event.setCancelled(true);
      }
   }

   /** Hands over a prize that is still spinning before the player's data is saved on logout. */
   @EventHandler(priority = EventPriority.MONITOR)
   public void onQuit(PlayerQuitEvent event) {
      OpeningMenu menu = this.opening.get(event.getPlayer().getUniqueId());
      if (menu != null) {
         menu.finishNow();
      }
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent event) {
      Player player = event.getPlayer();
      Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
         if (!player.isOnline()) {
            return;
         }
         this.deliverPending(player);
         CrateData.PlayerData data = this.data.existing(player.getUniqueId());
         if (data != null) {
            data.name = player.getName();
            if (!data.unclaimed.isEmpty()) {
               Messages.send(player, "crates.unclaimed-reminder", "amount", String.valueOf(data.unclaimed.size()));
            }
         }
      }, 40L);
   }

   // ---------------------------------------------------------------- shop

   /** Opens Crate Management (the admin panel's button). Tells the viewer when crates are off or they lack permission. */
   public static void openAdmin(Player viewer, Menu parent) {
      CrateService service = instance;
      if (service == null) {
         Messages.send(viewer, "crates.turned-off");
      } else if (AdminMenus.guard(viewer)) {
         new AdminMenus.Hub(service, viewer, parent).open();
      }
   }

   /** Crates, Buy Keys and Sell Keys buttons for the main /shop menu. */
   public List<ShopButton> shopButtons(Player viewer, Menu parent) {
      if (!this.shopEnabled) {
         return List.of();
      }
      List<ShopButton> buttons = new ArrayList<>();
      buttons.add(new ShopButton(this.shopCratesSlot, ItemBuilder.of(Material.ENDER_CHEST).name(Messages.raw("crates.shop.crates-name"))
         .lore(Messages.rawList("crates.shop.crates-lore")).glow(true).build(), click -> new PlayerMenus.CratesMenu(this, viewer, parent).open()));
      buttons.add(new ShopButton(this.shopBuySlot, ItemBuilder.of(Material.TRIPWIRE_HOOK).name(Messages.raw("crates.shop.buy-name"))
         .lore(Messages.rawList("crates.shop.buy-lore")).build(), click -> new PlayerMenus.BuyKeysMenu(this, viewer, parent).open()));
      buttons.add(new ShopButton(this.shopSellSlot, ItemBuilder.of(Material.GOLD_NUGGET).name(Messages.raw("crates.shop.sell-name"))
         .lore(Messages.rawList("crates.shop.sell-lore")).build(), click -> new PlayerMenus.SellKeysMenu(this, viewer, parent).open()));
      return buttons;
   }

   // ---------------------------------------------------------------- logging

   void log(String type, OfflinePlayer player, String keyId, int amount, double money, String by) {
      String name = player.getName() == null ? "?" : player.getName();
      this.data.addTransaction(new CrateData.Transaction(System.currentTimeMillis(), type, player.getUniqueId(), name, keyId, amount, money, by), this.logSize);
      this.data.save();
      this.logLine(type + " " + name + " (" + player.getUniqueId() + ") key=" + keyId + " amount=" + amount + " money=" + money + " by=" + by);
   }

   /** Appends a line to crates.log off the main thread. */
   void logLine(String line) {
      String entry = LocalDateTime.now().format(LOG_TIME) + " " + line + System.lineSeparator();
      if (this.logWriter == null) {
         this.logWriter = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "AdminGUIPanel-CrateLog");
            thread.setDaemon(true);
            return thread;
         });
      }
      File file = this.logFile;
      this.logWriter.execute(() -> {
         try {
            Files.createDirectories(file.toPath().getParent());
            Files.writeString(file.toPath(), entry, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
         } catch (IOException e) {
            this.plugin.getLogger().warning("Could not write crates.log: " + e.getMessage());
         }
      });
   }
}
