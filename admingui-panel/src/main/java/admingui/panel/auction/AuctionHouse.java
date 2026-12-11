package admingui.panel.auction;

import admingui.panel.extras.AsyncYamlSaver;
import admingui.panel.hooks.VaultHook;
import admingui.panel.text.Messages;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Player auction house (buy-it-now). Listed items are held here until bought, cancelled or expired; items that
 * can't go straight to a player wait in their collection bin, so nothing is ever deleted. Main thread only.
 */
public final class AuctionHouse implements Listener {
   private static AuctionHouse instance;

   private final JavaPlugin plugin;
   private final File file;
   private final Map<UUID, Listing> listings = new LinkedHashMap<>();
   private final Map<UUID, List<ItemStack>> bins = new HashMap<>();
   /** sellers who were offline when things sold: [items sold, money earned] */
   private final Map<UUID, double[]> offlineEarnings = new HashMap<>();
   private BukkitTask expiryTask;

   public enum Sort {
      NEWEST,
      PRICE_LOW,
      PRICE_HIGH,
      ENDING_SOON
   }

   public enum Category {
      ALL,
      BLOCKS,
      TOOLS,
      COMBAT,
      ARMOR,
      FOOD,
      POTIONS,
      MISC;

      public boolean matches(ItemStack item) {
         return this == ALL || of(item.getType()) == this;
      }

      static Category of(Material material) {
         String name = material.name();
         if (name.endsWith("_PICKAXE") || name.endsWith("_SHOVEL") || name.endsWith("_HOE") || name.endsWith("_AXE")
            || material == Material.SHEARS || material == Material.FISHING_ROD || material == Material.FLINT_AND_STEEL || material == Material.BRUSH) {
            return TOOLS;
         }
         if (name.endsWith("_SWORD") || material == Material.BOW || material == Material.CROSSBOW || material == Material.TRIDENT
            || material == Material.MACE || material == Material.SHIELD || name.endsWith("ARROW") && material != Material.TIPPED_ARROW) {
            return COMBAT;
         }
         if (name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")
            || material == Material.ELYTRA || material == Material.TURTLE_HELMET) {
            return ARMOR;
         }
         if (name.contains("POTION") || material == Material.ENCHANTED_BOOK || material == Material.TIPPED_ARROW || material == Material.EXPERIENCE_BOTTLE) {
            return POTIONS;
         }
         if (material.isEdible()) {
            return FOOD;
         }
         return material.isBlock() ? BLOCKS : MISC;
      }
   }

   public AuctionHouse(JavaPlugin plugin) {
      this.plugin = plugin;
      this.file = new File(plugin.getDataFolder(), "auctions.yml");
   }

   public static AuctionHouse get() {
      return instance;
   }

   public void start() {
      this.load();
      instance = this;
      Bukkit.getPluginManager().registerEvents(this, this.plugin);
      this.expiryTask = Bukkit.getScheduler().runTaskTimer(this.plugin, this::expire, 200L, 600L);
   }

   public void shutdown() {
      if (this.expiryTask != null) {
         this.expiryTask.cancel();
      }
      this.save();
      if (instance == this) {
         instance = null;
      }
   }

   FileConfiguration config() {
      return this.plugin.getConfig();
   }

   JavaPlugin plugin() {
      return this.plugin;
   }

   // ---------------------------------------------------------------- storage

   private void load() {
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(this.file);
      ConfigurationSection listings = yaml.getConfigurationSection("listings");
      if (listings != null) {
         for (String key : listings.getKeys(false)) {
            ConfigurationSection section = listings.getConfigurationSection(key);
            ItemStack item = section == null ? null : section.getItemStack("item");
            if (item == null) {
               continue;
            }
            try {
               this.listings.put(UUID.fromString(key), new Listing(UUID.fromString(key), UUID.fromString(section.getString("seller")),
                  section.getString("seller-name", "?"), item, section.getDouble("price"), section.getLong("listed"), section.getLong("expires")));
            } catch (IllegalArgumentException | NullPointerException e) {
               this.plugin.getLogger().warning("auctions.yml: skipping broken listing " + key);
            }
         }
      }
      ConfigurationSection bins = yaml.getConfigurationSection("bins");
      if (bins != null) {
         for (String key : bins.getKeys(false)) {
            List<ItemStack> items = new ArrayList<>();
            for (Object entry : bins.getList(key, List.of())) {
               if (entry instanceof ItemStack stack) {
                  items.add(stack);
               }
            }
            if (!items.isEmpty()) {
               UUID owner = parseId(key);
               if (owner == null) {
                  this.plugin.getLogger().warning("auctions.yml: skipping returned items with a broken player id " + key);
               } else {
                  this.bins.put(owner, items);
               }
            }
         }
      }
      ConfigurationSection earnings = yaml.getConfigurationSection("offline-earnings");
      if (earnings != null) {
         for (String key : earnings.getKeys(false)) {
            UUID seller = parseId(key);
            if (seller == null) {
               this.plugin.getLogger().warning("auctions.yml: skipping offline earnings with a broken player id " + key);
               continue;
            }
            this.offlineEarnings.put(seller, new double[]{earnings.getDouble(key + ".sold"), earnings.getDouble(key + ".money")});
         }
      }
   }

   /** The id in a key, or null if the key isn't a valid id (one broken entry must not stop the whole file loading). */
   private static UUID parseId(String key) {
      try {
         return UUID.fromString(key);
      } catch (IllegalArgumentException e) {
         return null;
      }
   }

   /** Saves on every change (merged per tick by AsyncYamlSaver): items in the auction house must never be lost. */
   void save() {
      YamlConfiguration yaml = new YamlConfiguration();
      for (Listing listing : this.listings.values()) {
         String path = "listings." + listing.id();
         yaml.set(path + ".seller", listing.seller().toString());
         yaml.set(path + ".seller-name", listing.sellerName());
         yaml.set(path + ".item", listing.item());
         yaml.set(path + ".price", listing.price());
         yaml.set(path + ".listed", listing.listedAt());
         yaml.set(path + ".expires", listing.expiresAt());
      }
      this.bins.forEach((player, items) -> yaml.set("bins." + player, new ArrayList<>(items)));
      this.offlineEarnings.forEach((player, totals) -> {
         yaml.set("offline-earnings." + player + ".sold", totals[0]);
         yaml.set("offline-earnings." + player + ".money", totals[1]);
      });
      String data = yaml.saveToString();
      AsyncYamlSaver.save(this.plugin, this.file, () -> data);
   }

   // ---------------------------------------------------------------- queries

   public Listing listing(UUID id) {
      return this.listings.get(id);
   }

   public List<Listing> browse(Category category, Sort sort, String search) {
      long now = System.currentTimeMillis();
      String needle = search == null ? null : search.toLowerCase(Locale.ROOT);
      List<Listing> out = new ArrayList<>();
      for (Listing listing : this.listings.values()) {
         if (!listing.expired(now) && category.matches(listing.item()) && (needle == null || searchText(listing.item()).contains(needle))) {
            out.add(listing);
         }
      }
      Comparator<Listing> order = switch (sort) {
         case NEWEST -> Comparator.comparingLong(Listing::listedAt).reversed();
         case PRICE_LOW -> Comparator.comparingDouble(Listing::price);
         case PRICE_HIGH -> Comparator.comparingDouble(Listing::price).reversed();
         case ENDING_SOON -> Comparator.comparingLong(Listing::expiresAt);
      };
      out.sort(order);
      return out;
   }

   /** Material name plus custom name, lower case, for searching. */
   private static String searchText(ItemStack item) {
      String text = item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
      if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
         text += " " + PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName()).toLowerCase(Locale.ROOT);
      }
      return text;
   }

   public List<Listing> listingsOf(UUID seller) {
      List<Listing> out = new ArrayList<>();
      for (Listing listing : this.listings.values()) {
         if (listing.seller().equals(seller)) {
            out.add(listing);
         }
      }
      return out;
   }

   public List<ItemStack> bin(UUID player) {
      return this.bins.getOrDefault(player, List.of());
   }

   /** How many listings {@code player} may have at once: the highest {@code adminpanel.auction.limit.<tier>} they have. */
   public int limitFor(Player player) {
      ConfigurationSection limits = this.config().getConfigurationSection("auction.limits");
      int best = limits == null ? 5 : limits.getInt("default", 5);
      if (limits != null) {
         for (String tier : limits.getKeys(false)) {
            if (!tier.equals("default") && player.hasPermission("adminpanel.auction.limit." + tier)) {
               best = Math.max(best, limits.getInt(tier));
            }
         }
      }
      return best;
   }

   public double feeFor(double price) {
      return Math.round(price * this.config().getDouble("auction.listing-fee-percent", 2.0)) / 100.0;
   }

   public double taxFor(double price) {
      return Math.round(price * this.config().getDouble("auction.sales-tax-percent", 5.0)) / 100.0;
   }

   // ---------------------------------------------------------------- actions

   /** Lists the item in the player's main hand for {@code price}. */
   public void sell(Player player, double price) {
      if (!VaultHook.available()) {
         Messages.send(player, "economy.unavailable");
         return;
      }
      ItemStack hand = player.getInventory().getItemInMainHand();
      if (hand.getType().isAir()) {
         Messages.send(player, "auction.hold-item");
         return;
      }
      if (this.config().getBoolean("auction.block-creative", true) && player.getGameMode() == GameMode.CREATIVE) {
         Messages.send(player, "auction.no-creative");
         return;
      }
      for (String blocked : this.config().getStringList("auction.blacklist")) {
         if (hand.getType().name().equalsIgnoreCase(blocked)) {
            Messages.send(player, "auction.blacklisted");
            return;
         }
      }
      double min = this.config().getDouble("auction.min-price", 1.0);
      double max = this.config().getDouble("auction.max-price", 1_000_000_000.0);
      if (!(price >= min) || price > max || Double.isInfinite(price)) {
         Messages.send(player, "auction.bad-price", "min", VaultHook.format(min), "max", VaultHook.format(max));
         return;
      }
      int limit = this.limitFor(player);
      if (this.listingsOf(player.getUniqueId()).size() >= limit) {
         Messages.send(player, "auction.limit", "limit", String.valueOf(limit));
         return;
      }
      double fee = this.feeFor(price);
      if (fee > 0.0 && !VaultHook.withdraw(player, fee)) {
         Messages.send(player, "auction.cannot-afford-fee", "fee", VaultHook.format(fee));
         return;
      }

      ItemStack item = hand.clone();
      player.getInventory().setItemInMainHand(null);
      long now = System.currentTimeMillis();
      long duration = Math.max(1L, this.config().getLong("auction.duration-hours", 48L)) * 3_600_000L;
      Listing listing = new Listing(UUID.randomUUID(), player.getUniqueId(), player.getName(), item, price, now, now + duration);
      this.listings.put(listing.id(), listing);
      this.save();
      Messages.send(player, "auction.listed", "amount", String.valueOf(item.getAmount()), "item", AuctionMenus.itemName(item),
         "price", VaultHook.format(price), "fee", VaultHook.format(fee));
      if (this.config().getBoolean("auction.announce-listings", false)) {
         for (Player online : Bukkit.getOnlinePlayers()) {
            if (online != player) {
               Messages.send(online, "auction.announce", "player", player.getName(), "amount", String.valueOf(item.getAmount()),
                  "item", AuctionMenus.itemName(item), "price", VaultHook.format(price));
            }
         }
      }
   }

   public void buy(Player buyer, UUID listingId) {
      Listing listing = this.listings.get(listingId);
      if (listing == null || listing.expired(System.currentTimeMillis())) {
         Messages.send(buyer, "auction.gone");
         return;
      }
      if (listing.seller().equals(buyer.getUniqueId())) {
         Messages.send(buyer, "auction.own-listing");
         return;
      }
      if (!VaultHook.withdraw(buyer, listing.price())) {
         Messages.send(buyer, "auction.cannot-afford", "price", VaultHook.format(listing.price()), "balance", VaultHook.format(VaultHook.balance(buyer)));
         return;
      }
      // Remove first: whatever happens next, this listing can only ever be sold once.
      this.listings.remove(listingId);
      this.giveOrBin(buyer, listing.itemCopy());

      double tax = this.taxFor(listing.price());
      double payout = listing.price() - tax;
      OfflinePlayer seller = Bukkit.getOfflinePlayer(listing.seller());
      if (!VaultHook.deposit(seller, payout)) {
         this.plugin.getLogger().warning("Auction: couldn't pay " + listing.sellerName() + " " + payout + " for listing " + listingId);
      }
      Player online = seller.getPlayer();
      if (online != null) {
         Messages.send(online, "auction.sold", "buyer", buyer.getName(), "item", AuctionMenus.itemName(listing.item()),
            "amount", String.valueOf(listing.item().getAmount()), "price", VaultHook.format(payout), "tax", VaultHook.format(tax));
      } else {
         double[] totals = this.offlineEarnings.computeIfAbsent(listing.seller(), id -> new double[2]);
         totals[0]++;
         totals[1] += payout;
      }
      this.save();
      Messages.send(buyer, "auction.bought", "item", AuctionMenus.itemName(listing.item()), "amount", String.valueOf(listing.item().getAmount()),
         "price", VaultHook.format(listing.price()), "seller", listing.sellerName());
   }

   /** The seller (or staff with adminpanel.auction.admin) takes a listing down. The item goes back to the seller. */
   public void cancel(Player player, UUID listingId) {
      Listing listing = this.listings.get(listingId);
      if (listing == null) {
         Messages.send(player, "auction.gone");
         return;
      }
      boolean own = listing.seller().equals(player.getUniqueId());
      if (!own && !player.hasPermission("adminpanel.auction.admin")) {
         Messages.send(player, "no-permission");
         return;
      }
      this.listings.remove(listingId);
      if (own) {
         this.giveOrBin(player, listing.itemCopy());
         Messages.send(player, "auction.cancelled");
      } else {
         this.addToBin(listing.seller(), listing.itemCopy());
         Messages.send(player, "auction.removed", "seller", listing.sellerName());
         Player seller = Bukkit.getPlayer(listing.seller());
         if (seller != null) {
            Messages.send(seller, "auction.removed-by-staff", "item", AuctionMenus.itemName(listing.item()));
         }
      }
      this.save();
   }

   /** Moves expired listings to their sellers' collection bins. */
   void expire() {
      long now = System.currentTimeMillis();
      List<Listing> expired = new ArrayList<>();
      for (Listing listing : this.listings.values()) {
         if (listing.expired(now)) {
            expired.add(listing);
         }
      }
      if (expired.isEmpty()) {
         return;
      }
      for (Listing listing : expired) {
         this.listings.remove(listing.id());
         this.addToBin(listing.seller(), listing.itemCopy());
         Player seller = Bukkit.getPlayer(listing.seller());
         if (seller != null) {
            Messages.send(seller, "auction.expired", "item", AuctionMenus.itemName(listing.item()));
         }
      }
      this.save();
   }

   /** Takes one item out of the collection bin. False if it didn't fit. */
   public boolean collect(Player player, int index) {
      List<ItemStack> bin = this.bins.get(player.getUniqueId());
      if (bin == null || index < 0 || index >= bin.size()) {
         return false;
      }
      ItemStack item = bin.get(index);
      Map<Integer, ItemStack> left = player.getInventory().addItem(item.clone());
      if (!left.isEmpty()) {
         // keep whatever didn't fit
         ItemStack rest = left.values().iterator().next();
         bin.set(index, rest);
         Messages.send(player, "auction.inventory-full");
         this.save();
         return false;
      }
      bin.remove(index);
      if (bin.isEmpty()) {
         this.bins.remove(player.getUniqueId());
      }
      this.save();
      return true;
   }

   public void collectAll(Player player) {
      List<ItemStack> bin = this.bins.get(player.getUniqueId());
      if (bin == null) {
         return;
      }
      while (!bin.isEmpty() && this.collect(player, 0)) {
         // keep going until done or the inventory fills up
      }
   }

   private void giveOrBin(Player player, ItemStack item) {
      Map<Integer, ItemStack> left = player.getInventory().addItem(item);
      if (!left.isEmpty()) {
         left.values().forEach(rest -> this.addToBin(player.getUniqueId(), rest));
         Messages.send(player, "auction.sent-to-bin");
      }
   }

   private void addToBin(UUID player, ItemStack item) {
      this.bins.computeIfAbsent(player, id -> new ArrayList<>()).add(item);
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent event) {
      Player player = event.getPlayer();
      Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
         if (!player.isOnline()) {
            return;
         }
         double[] earnings = this.offlineEarnings.remove(player.getUniqueId());
         if (earnings != null) {
            Messages.send(player, "auction.offline-sales", "count", String.valueOf((int)earnings[0]), "money", VaultHook.format(earnings[1]));
            this.save();
         }
         int waiting = this.bin(player.getUniqueId()).size();
         if (waiting > 0) {
            Messages.send(player, "auction.bin-reminder", "count", String.valueOf(waiting));
         }
      }, 80L);
   }
}
