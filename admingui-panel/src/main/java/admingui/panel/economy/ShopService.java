package admingui.panel.economy;

import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.hooks.VaultHook;
import admingui.panel.text.Messages;
import admingui.panel.text.Text;
import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

/** The /shop menus, /sell (menu, hand, all) and /worth, priced by shop.yml. */
public final class ShopService implements Listener {
   private static ShopService instance;

   /** Bump when the default category layout changes; older shop.yml files get the new slots on load. */
   static final int LAYOUT_VERSION = 2;
   /** Where each default category sits in layout 2. {@code keys} (the old CoreCrates keys) is hidden: crates have one button now. */
   private static final Map<String, Integer> LAYOUT_SLOTS = Map.ofEntries(
      Map.entry("blocks", 10), Map.entry("wood", 11), Map.entry("decoration", 12), Map.entry("ores", 13), Map.entry("farming", 14),
      Map.entry("food", 15), Map.entry("mobs", 16), Map.entry("redstone", 20), Map.entry("tools", 21), Map.entry("utility", 22),
      Map.entry("spawners", 23), Map.entry("keys", -1));

   private final JavaPlugin plugin;
   private String title;
   private int rows;
   private final Map<String, Category> categories = new LinkedHashMap<>();
   /** sell price for one of each material */
   private final Map<Material, Double> worth = new EnumMap<>(Material.class);

   /**
    * One shop entry. Normal items hand over {@code amount} of {@code material}. Command items (with
    * {@code commands}) instead run those console commands when bought, e.g. to give a SmartSpawner spawner,
    * and can't be sold back.
    */
   public record ShopItem(Material material, int amount, double buy, double sell, String name, List<String> lore, List<String> commands,
      String requiresPlugin) {
      public ShopItem(Material material, int amount, double buy, double sell) {
         this(material, amount, buy, sell, null, List.of(), List.of(), null);
      }

      boolean buyable() {
         return this.buy >= 0.0;
      }

      boolean sellable() {
         return this.sell >= 0.0 && !this.isCommand();
      }

      public boolean isCommand() {
         return !this.commands.isEmpty();
      }

      /** False if this item needs a plugin (like SmartSpawner) that isn't installed. */
      boolean available() {
         return this.requiresPlugin == null || this.requiresPlugin.isBlank() || Bukkit.getPluginManager().isPluginEnabled(this.requiresPlugin);
      }

      String displayName() {
         return this.name != null ? this.name : pretty(this.material);
      }
   }

   public record Category(String id, int slot, String icon, String name, List<ShopItem> items) {
   }

   /** Marks the /sell drop-off inventory. */
   static final class SellHolder implements InventoryHolder {
      Inventory inventory;

      @Override
      public Inventory getInventory() {
         return this.inventory;
      }
   }

   public ShopService(JavaPlugin plugin) {
      this.plugin = plugin;
   }

   public static ShopService get() {
      return instance;
   }

   public void start() {
      this.reload();
      instance = this;
      Bukkit.getPluginManager().registerEvents(this, this.plugin);
   }

   public void reload() {
      File file = new File(this.plugin.getDataFolder(), "shop.yml");
      if (!file.exists()) {
         this.plugin.saveResource("shop.yml", false);
      }
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
      if (yaml.getInt("layout-version", 1) < LAYOUT_VERSION) {
         this.upgradeLayout(file, yaml);
      }
      this.title = yaml.getString("title", "<dark_gray>Shop");
      this.rows = Math.max(1, Math.min(6, yaml.getInt("rows", 3)));
      this.categories.clear();
      this.worth.clear();
      ConfigurationSection section = yaml.getConfigurationSection("categories");
      if (section == null) {
         return;
      }
      for (String id : section.getKeys(false)) {
         ConfigurationSection category = section.getConfigurationSection(id);
         if (category == null) {
            continue;
         }
         List<ShopItem> items = new ArrayList<>();
         for (Map<?, ?> raw : category.getMapList("items")) {
            Material material = material(String.valueOf(raw.get("material")));
            if (material == null || !material.isItem() || material.isAir()) {
               this.plugin.getLogger().warning("shop.yml: unknown material '" + raw.get("material") + "' in " + id);
               continue;
            }
            int amount = Math.max(1, Math.min(material.getMaxStackSize(), number(raw.get("amount"), 1).intValue()));
            List<String> commands = strings(raw.get("commands"));
            double sell = number(raw.get("sell"), -1).doubleValue();
            if (!commands.isEmpty() && sell >= 0.0) {
               this.plugin.getLogger().warning("shop.yml: " + material + " in " + id + " runs commands, so it can't be sold back; ignoring its sell price.");
               sell = -1.0;
            }
            ShopItem item = new ShopItem(material, amount, number(raw.get("buy"), -1).doubleValue(), sell,
               raw.get("name") == null ? null : String.valueOf(raw.get("name")), strings(raw.get("lore")), commands,
               raw.get("requires-plugin") == null ? null : String.valueOf(raw.get("requires-plugin")));
            items.add(item);
            if (item.buyable() && item.sellable() && item.sell() > item.buy()) {
               this.plugin.getLogger().warning("shop.yml: " + material + " sells for more than it costs. Players can buy and resell it for free money!");
            }
            if (item.sellable()) {
               this.worth.merge(material, item.sell() / amount, Math::max);
            }
         }
         this.categories.put(id.toLowerCase(Locale.ROOT), new Category(id.toLowerCase(Locale.ROOT), category.getInt("slot", -1),
            category.getString("icon", "CHEST"), category.getString("name", id), List.copyOf(items)));
      }
   }

   /**
    * Moves the default categories of an older shop.yml to the tidy layout (prices and items are left alone).
    * A copy of the old file is kept as shop.yml.old.
    */
   private void upgradeLayout(File file, YamlConfiguration yaml) {
      ConfigurationSection section = yaml.getConfigurationSection("categories");
      if (section != null) {
         for (Map.Entry<String, Integer> entry : LAYOUT_SLOTS.entrySet()) {
            if (section.isConfigurationSection(entry.getKey())) {
               section.set(entry.getKey() + ".slot", entry.getValue());
            }
         }
      }
      yaml.set("rows", Math.max(4, yaml.getInt("rows", 3)));
      yaml.set("layout-version", LAYOUT_VERSION);
      try {
         java.nio.file.Files.copy(file.toPath(), new File(file.getParentFile(), "shop.yml.old").toPath(),
            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
         yaml.save(file);
         this.plugin.getLogger().info("shop.yml: moved the shop categories to the new layout (old file kept as shop.yml.old).");
      } catch (java.io.IOException error) {
         this.plugin.getLogger().log(java.util.logging.Level.WARNING, "shop.yml: couldn't save the new layout; using it until the next restart", error);
      }
   }

   private static List<String> strings(Object value) {
      if (!(value instanceof List<?> list)) {
         return List.of();
      }
      List<String> out = new ArrayList<>();
      for (Object entry : list) {
         out.add(String.valueOf(entry));
      }
      return List.copyOf(out);
   }

   private static Number number(Object value, Number fallback) {
      if (value instanceof Number number) {
         return number;
      }
      try {
         return value == null ? fallback : Double.parseDouble(value.toString());
      } catch (NumberFormatException e) {
         return fallback;
      }
   }

   public Map<String, Category> categories() {
      return this.categories;
   }

   /** Sell price of one item, or -1 if it can't be sold (unknown, or not a plain item). */
   public double worthOf(ItemStack item) {
      if (item == null || item.getType().isAir() || !plain(item)) {
         return -1.0;
      }
      return this.worth.getOrDefault(item.getType(), -1.0);
   }

   /** True for an ordinary item: no custom name, lore, enchantments, damage, model data or plugin data. */
   static boolean plain(ItemStack item) {
      if (!item.isSimilar(new ItemStack(item.getType()))) {
         return false;
      }
      if (!item.hasItemMeta()) {
         return true;
      }
      ItemMeta meta = item.getItemMeta();
      return !meta.hasDisplayName() && !meta.hasItemName() && !meta.hasLore() && !meta.hasEnchants() && !meta.hasCustomModelData()
         && !meta.isUnbreakable() && meta.getPersistentDataContainer().isEmpty() && !(meta instanceof Damageable damageable && damageable.hasDamage());
   }

   // ---------------------------------------------------------------- buying and selling

   /** Buys {@code bundles} lots of {@code item}. Only charges for what fits in the inventory. */
   public void buy(Player player, ShopItem item, int bundles) {
      if (!item.buyable()) {
         Messages.send(player, "shop.not-buyable");
         return;
      }
      if (item.isCommand()) {
         this.buyCommandItem(player, item);
         return;
      }
      int wanted = item.amount() * Math.max(1, bundles);
      int fits = space(player.getInventory(), item.material());
      int count = Math.min(wanted, fits) / item.amount() * item.amount();
      if (count <= 0) {
         Messages.send(player, "shop.inventory-full");
         return;
      }
      double price = EconomyStore.round(item.buy() * count / item.amount());
      if (!VaultHook.withdraw(player, price)) {
         Messages.send(player, "shop.cannot-afford", "price", VaultHook.format(price), "balance", VaultHook.format(VaultHook.balance(player)));
         return;
      }
      give(player, item.material(), count);
      Messages.send(player, "shop.bought", "amount", String.valueOf(count), "item", pretty(item.material()), "price", VaultHook.format(price));
   }

   /** Charges for a command item, then runs its commands from console. Refunds if the command doesn't exist. */
   private void buyCommandItem(Player player, ShopItem item) {
      if (!item.available()) {
         Messages.send(player, "shop.unavailable", "plugin", item.requiresPlugin());
         return;
      }
      if (!VaultHook.withdraw(player, item.buy())) {
         Messages.send(player, "shop.cannot-afford", "price", VaultHook.format(item.buy()), "balance", VaultHook.format(VaultHook.balance(player)));
         return;
      }
      for (int i = 0; i < item.commands().size(); i++) {
         String command = item.commands().get(i).replace("<player>", player.getName()).replace("{player}", player.getName())
            .replace("%player%", player.getName()).replaceFirst("^/", "");
         boolean ran;
         try {
            ran = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
         } catch (RuntimeException error) {
            this.plugin.getLogger().log(java.util.logging.Level.WARNING, "shop.yml command failed: " + command, error);
            ran = false;
         }
         if (!ran && i == 0) {
            // Nothing was given yet, so give the money back.
            VaultHook.deposit(player, item.buy());
            this.plugin.getLogger().warning("shop.yml: command '" + command + "' doesn't exist. Refunded " + player.getName() + ".");
            Messages.send(player, "shop.purchase-failed");
            return;
         }
      }
      Messages.send(player, "shop.bought-special", "!item", admingui.panel.text.Text.legacyToMini(item.displayName()), "price", VaultHook.format(item.buy()));
   }

   /** Sells up to {@code limit} plain {@code material} from the player's main inventory. */
   public void sellMaterial(Player player, Material material, int limit) {
      double each = this.worth.getOrDefault(material, -1.0);
      if (each < 0.0) {
         Messages.send(player, "shop.not-sellable");
         return;
      }
      int sold = 0;
      PlayerInventory inventory = player.getInventory();
      ItemStack[] before = ShulkerSell.snapshot(inventory);
      int slots = inventory.getStorageContents().length;
      for (int slot = 0; slot < slots && sold < limit; slot++) {
         ItemStack stack = inventory.getItem(slot);
         if (this.worthOf(stack) >= 0.0 && stack.getType() == material) {
            int take = Math.min(stack.getAmount(), limit - sold);
            sold += take;
            stack.setAmount(stack.getAmount() - take);
            inventory.setItem(slot, stack.getAmount() <= 0 ? null : stack);
         }
      }
      if (sold == 0) {
         Messages.send(player, "shop.nothing-to-sell");
         return;
      }
      if (!this.pay(player, sold, EconomyStore.round(each * sold))) {
         inventory.setStorageContents(before);
      }
   }

   /**
    * Sells every sellable item in the player's main inventory (hotbar included, armor and offhand left alone),
    * plus whatever sells inside shulker boxes there.
    */
   public void sellAll(Player player) {
      ShulkerSell.sellAll(this, player);
   }

   /** Sells the stack in hand, or what sells inside the shulker box in hand. */
   public void sellHand(Player player) {
      ShulkerSell.sellHand(this, player);
   }

   /** Pays for sold items. False if the money couldn't be paid (the caller then gives the items back). */
   boolean pay(Player player, int count, double total) {
      if (!VaultHook.deposit(player, total)) {
         Messages.send(player, "shop.payment-failed");
         return false;
      }
      Messages.send(player, "shop.sold", "amount", String.valueOf(count), "price", VaultHook.format(total));
      return true;
   }

   public void worth(Player player) {
      ItemStack hand = player.getInventory().getItemInMainHand();
      double each = this.worthOf(hand);
      if (each < 0.0) {
         Messages.send(player, "shop.worth-none");
      } else {
         Messages.send(player, "shop.worth", "item", pretty(hand.getType()), "each", VaultHook.format(each),
            "amount", String.valueOf(hand.getAmount()), "total", VaultHook.format(each * hand.getAmount()));
      }
   }

   private static int space(PlayerInventory inventory, Material material) {
      int space = 0;
      int max = material.getMaxStackSize();
      for (ItemStack stack : inventory.getStorageContents()) {
         if (stack == null || stack.getType().isAir()) {
            space += max;
         } else if (stack.isSimilar(new ItemStack(material))) {
            space += max - stack.getAmount();
         }
      }
      return space;
   }

   private static void give(Player player, Material material, int count) {
      while (count > 0) {
         int stack = Math.min(count, material.getMaxStackSize());
         player.getInventory().addItem(new ItemStack(material, stack))
            .values().forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
         count -= stack;
      }
   }

   /** Item names that changed in newer Minecraft versions, so older shop.yml files keep working. */
   private static final Map<String, String> RENAMED = Map.of("CHAIN", "IRON_CHAIN");

   static Material material(String name) {
      Material material = Material.matchMaterial(name);
      if (material == null) {
         String renamed = RENAMED.get(name.toUpperCase(java.util.Locale.ROOT).replace("MINECRAFT:", ""));
         material = renamed == null ? null : Material.matchMaterial(renamed);
      }
      return material;
   }

   static String pretty(Material material) {
      String name = material.name().toLowerCase(Locale.ROOT).replace('_', ' ');
      return Character.toUpperCase(name.charAt(0)) + name.substring(1);
   }

   // ---------------------------------------------------------------- menus

   public void openShop(Player player) {
      if (!VaultHook.available()) {
         Messages.send(player, "economy.unavailable");
         return;
      }
      new CategoryMenu(player).open();
   }

   public void openCategory(Player player, String id) {
      Category category = this.categories.get(id.toLowerCase(Locale.ROOT));
      if (category == null) {
         Messages.send(player, "shop.unknown-category", "category", id);
         return;
      }
      new ItemsMenu(player, category, null).open();
   }

   /** Drop-off chest: whatever sellable items are in it when closed are sold; the rest goes back. */
   public void openSellMenu(Player player) {
      SellHolder holder = new SellHolder();
      holder.inventory = Bukkit.createInventory(holder, 54, Messages.get(player, "shop.sell-menu-title"));
      player.openInventory(holder.inventory);
   }

   /**
    * Closes every open /sell drop-off menu, so what's in it is sold or given back before the plugin stops.
    * Without this, items left in an open menu were lost on a restart.
    */
   public static void closeSellMenus() {
      for (Player online : Bukkit.getOnlinePlayers()) {
         Inventory top = online.getOpenInventory().getTopInventory();
         if (top != null && top.getHolder() instanceof SellHolder) {
            online.closeInventory();
         }
      }
   }

   @EventHandler
   public void onSellClose(InventoryCloseEvent event) {
      ShulkerSell.onSellClose(this, event);
   }

   private final class CategoryMenu extends Menu {
      CategoryMenu(Player viewer) {
         super(viewer, ShopService.this.rows, Text.parse(viewer, ShopService.this.title));
      }

      @Override
      protected void render() {
         for (Category category : ShopService.this.categories.values()) {
            if (category.slot() >= 0) {
               this.set(category.slot(), ItemBuilder.of(category.icon(), Material.CHEST)
                  .name(category.name())
                  .lore(Messages.rawList("shop.category-lore"), "count", String.valueOf(category.items().size()))
                  .build(), click -> new ItemsMenu(this.viewer, category, this).open());
            }
         }
         this.set(this.size() - 9, ItemBuilder.of(Material.HOPPER)
            .name(Messages.raw("shop.sell-button-name"))
            .lore(Messages.rawList("shop.sell-button-lore"))
            .build(), click -> ShopService.this.openSellMenu(this.viewer));
         this.set(this.size() - 5, ItemBuilder.of(Material.GOLD_INGOT)
            .name(Messages.raw("shop.balance-name"), "balance", VaultHook.format(VaultHook.balance(this.viewer)))
            .build());
         this.set(this.size() - 1, Gui.close(), click -> this.close());
         admingui.panel.crates.CrateService crates = admingui.panel.crates.CrateService.get();
         if (crates != null) {
            for (admingui.panel.crates.CrateService.ShopButton button : crates.shopButtons(this.viewer, this)) {
               if (button.slot() >= 0 && button.slot() < this.size() && this.getInventory().getItem(button.slot()) == null) {
                  this.set(button.slot(), button.icon(), button.action());
               }
            }
         }
         this.fillEmpty(Gui.filler());
      }
   }

   private final class ItemsMenu extends PagedMenu<ShopItem> {
      private final Category category;

      ItemsMenu(Player viewer, Category category, Menu parent) {
         super(viewer, rowsFor(category.items().size()), Text.parse(viewer, category.name()), parent);
         this.category = category;
      }

      @Override
      protected boolean tidy() {
         return true;
      }

      @Override
      protected List<ShopItem> entries() {
         return this.category.items();
      }

      @Override
      protected ItemStack icon(ShopItem item) {
         if (item.isCommand()) {
            ItemBuilder special = ItemBuilder.of(item.material()).name(item.displayName()).lore(item.lore())
               .lore(Messages.raw("shop.buy-line"), "price", VaultHook.format(item.buy()))
               .lore(item.available() ? Messages.raw("shop.special-help") : Messages.raw("shop.special-unavailable"));
            return special.build();
         }
         ItemBuilder builder = ItemBuilder.of(item.material()).amount(item.amount())
            .name(Messages.raw("shop.item-name"), "item", pretty(item.material()), "amount", String.valueOf(item.amount()));
         builder.lore(item.buyable() ? Messages.raw("shop.buy-line") : Messages.raw("shop.no-buy-line"), "price", VaultHook.format(item.buy()));
         builder.lore(item.sellable() ? Messages.raw("shop.sell-line") : Messages.raw("shop.no-sell-line"), "price", VaultHook.format(item.sell()));
         return builder.lore(Messages.rawList("shop.item-help-amount")).build();
      }

      @Override
      protected void onEntryClick(ShopItem item, Click click) {
         // plain clicks on normal items open the amount picker; shift-clicks keep the quick stack buy / sell all
         if (AmountMenu.handle(ShopService.this, this.viewer, item, click, this)) {
            return;
         }
         if (item.isCommand()) {
            if (!click.right()) {
               ShopService.this.buy(this.viewer, item, 1);
            }
            this.refresh();
            return;
         }
         if (click.right()) {
            ShopService.this.sellMaterial(this.viewer, item.material(), click.shift() ? Integer.MAX_VALUE : item.amount());
         } else {
            ShopService.this.buy(this.viewer, item, click.shift() ? Math.max(1, item.material().getMaxStackSize() / item.amount()) : 1);
         }
         this.refresh();
      }

      @Override
      protected void renderFooter() {
         this.set(this.footer(8), ItemBuilder.of(Material.GOLD_INGOT)
            .name(Messages.raw("shop.balance-name"), "balance", VaultHook.format(VaultHook.balance(this.viewer)))
            .build());
      }
   }
}
