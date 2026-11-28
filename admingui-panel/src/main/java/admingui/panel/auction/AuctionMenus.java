package admingui.panel.auction;

import admingui.panel.gui.ChatPrompt;
import admingui.panel.gui.ConfirmMenu;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.gui.PagedMenu;
import admingui.panel.hooks.VaultHook;
import admingui.panel.text.Messages;
import admingui.panel.text.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Browse, my listings and collection bin menus. */
public final class AuctionMenus {
   private AuctionMenus() {
   }

   public static void open(Player player) {
      AuctionHouse house = AuctionHouse.get();
      if (house == null) {
         Messages.send(player, "auction.disabled");
         return;
      }
      new BrowseMenu(player, house, AuctionHouse.Category.ALL, AuctionHouse.Sort.NEWEST, null).open();
   }

   public static void openSearch(Player player, String search) {
      AuctionHouse house = AuctionHouse.get();
      if (house != null) {
         new BrowseMenu(player, house, AuctionHouse.Category.ALL, AuctionHouse.Sort.NEWEST, search).open();
      }
   }

   public static void openListings(Player player) {
      AuctionHouse house = AuctionHouse.get();
      if (house != null) {
         new MyListingsMenu(player, house, null).open();
      }
   }

   public static void openBin(Player player) {
      AuctionHouse house = AuctionHouse.get();
      if (house != null) {
         new BinMenu(player, house, null).open();
      }
   }

   /** The item's custom name, or its material name made readable. */
   static String itemName(ItemStack item) {
      if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
         return PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
      }
      String name = item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
      return Character.toUpperCase(name.charAt(0)) + name.substring(1);
   }

   static String timeLeft(long millis) {
      long minutes = Math.max(0L, millis / 60_000L);
      long hours = minutes / 60L;
      return hours >= 24L ? hours / 24L + "d " + hours % 24L + "h" : hours > 0L ? hours + "h " + minutes % 60L + "m" : minutes + "m";
   }

   /** The real item, with auction details added under its own lore (its name, enchants and lore stay visible). */
   static ItemStack icon(Player viewer, ItemStack item, List<String> extraLines, String... placeholders) {
      ItemStack icon = item.clone();
      ItemMeta meta = icon.getItemMeta();
      if (meta == null) {
         return icon;
      }
      List<Component> lore = meta.hasLore() && meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
      lore.addAll(Text.itemLines(viewer, extraLines, placeholders));
      meta.lore(lore);
      icon.setItemMeta(meta);
      return icon;
   }

   private static ItemStack button(Material material, String key, String... placeholders) {
      return ItemBuilder.of(material)
         .name(Messages.raw("auction.menu." + key + ".name"), placeholders)
         .lore(Messages.rawList("auction.menu." + key + ".lore"), placeholders)
         .build();
   }

   private static final class BrowseMenu extends PagedMenu<Listing> {
      private final AuctionHouse house;
      private final AuctionHouse.Category category;
      private final AuctionHouse.Sort sort;
      private final String search;

      BrowseMenu(Player viewer, AuctionHouse house, AuctionHouse.Category category, AuctionHouse.Sort sort, String search) {
         super(viewer, 6, Messages.get(viewer, search == null ? "auction.menu.title" : "auction.menu.search-title", "search", search == null ? "" : search), null);
         this.house = house;
         this.category = category;
         this.sort = sort;
         this.search = search;
      }

      @Override
      protected List<Listing> entries() {
         return this.house.browse(this.category, this.sort, this.search);
      }

      @Override
      protected ItemStack icon(Listing listing) {
         boolean own = listing.seller().equals(this.viewer.getUniqueId());
         List<String> lines = new ArrayList<>(Messages.rawList("auction.menu.listing-lore"));
         lines.add(Messages.raw(own ? "auction.menu.your-listing" : "auction.menu.click-buy"));
         if (this.viewer.hasPermission("adminpanel.auction.admin") && !own) {
            lines.add(Messages.raw("auction.menu.admin-remove"));
         }
         return AuctionMenus.icon(this.viewer, listing.item(), lines, "price", VaultHook.format(listing.price()), "seller", listing.sellerName(),
            "time", timeLeft(listing.expiresAt() - System.currentTimeMillis()));
      }

      @Override
      protected void onEntryClick(Listing listing, Click click) {
         boolean own = listing.seller().equals(this.viewer.getUniqueId());
         if (click.shift() && click.right() && this.viewer.hasPermission("adminpanel.auction.admin") && !own) {
            ConfirmMenu.open(this.viewer, this.icon(listing), () -> {
               this.house.cancel(this.viewer, listing.id());
               this.open();
            }, this::open);
         } else if (own) {
            new MyListingsMenu(this.viewer, this.house, this).open();
         } else {
            ItemStack subject = AuctionMenus.icon(this.viewer, listing.item(), Messages.rawList("auction.menu.confirm-lore"),
               "price", VaultHook.format(listing.price()), "balance", VaultHook.format(VaultHook.balance(this.viewer)));
            ConfirmMenu.open(this.viewer, subject, () -> {
               this.house.buy(this.viewer, listing.id());
               this.open();
            }, this::open);
         }
      }

      @Override
      protected void renderFooter() {
         AuctionHouse.Sort[] sorts = AuctionHouse.Sort.values();
         AuctionHouse.Sort nextSort = sorts[(this.sort.ordinal() + 1) % sorts.length];
         this.set(this.footer(0), button(Material.HOPPER, "sort", "sort", Messages.raw("auction.sorts." + this.sort.name().toLowerCase(Locale.ROOT)),
            "next", Messages.raw("auction.sorts." + nextSort.name().toLowerCase(Locale.ROOT))),
            click -> new BrowseMenu(this.viewer, this.house, this.category, nextSort, this.search).open());

         AuctionHouse.Category[] categories = AuctionHouse.Category.values();
         AuctionHouse.Category nextCategory = categories[(this.category.ordinal() + 1) % categories.length];
         this.set(this.footer(1), button(Material.COMPASS, "category", "category", Messages.raw("auction.categories." + this.category.name().toLowerCase(Locale.ROOT)),
            "next", Messages.raw("auction.categories." + nextCategory.name().toLowerCase(Locale.ROOT))),
            click -> new BrowseMenu(this.viewer, this.house, nextCategory, this.sort, this.search).open());

         this.set(this.footer(2), button(Material.OAK_SIGN, "search", "search", this.search == null ? "-" : this.search), click -> {
            if (this.search != null && click.right()) {
               new BrowseMenu(this.viewer, this.house, this.category, this.sort, null).open();
            } else {
               ChatPrompt.ask(this.viewer, "auction.prompt-search", 60, text -> new BrowseMenu(this.viewer, this.house, this.category, this.sort, text).open());
            }
         });

         this.set(this.footer(6), button(Material.CHEST, "my-listings", "count", String.valueOf(this.house.listingsOf(this.viewer.getUniqueId()).size()),
            "limit", String.valueOf(this.house.limitFor(this.viewer))), click -> new MyListingsMenu(this.viewer, this.house, this).open());
         this.set(this.footer(7), button(Material.ENDER_CHEST, "bin", "count", String.valueOf(this.house.bin(this.viewer.getUniqueId()).size())),
            click -> new BinMenu(this.viewer, this.house, this).open());
         this.set(this.footer(8), button(Material.BOOK, "help", "fee", this.house.config().getString("auction.listing-fee-percent", "2"),
            "tax", this.house.config().getString("auction.sales-tax-percent", "5"), "balance", VaultHook.format(VaultHook.balance(this.viewer))));
      }
   }

   private static final class MyListingsMenu extends PagedMenu<Listing> {
      private final AuctionHouse house;

      MyListingsMenu(Player viewer, AuctionHouse house, Menu parent) {
         super(viewer, 4, Messages.get(viewer, "auction.menu.my-title"), parent);
         this.house = house;
      }

      @Override
      protected List<Listing> entries() {
         return this.house.listingsOf(this.viewer.getUniqueId());
      }

      @Override
      protected ItemStack icon(Listing listing) {
         return AuctionMenus.icon(this.viewer, listing.item(), Messages.rawList("auction.menu.my-lore"), "price", VaultHook.format(listing.price()),
            "time", timeLeft(listing.expiresAt() - System.currentTimeMillis()));
      }

      @Override
      protected void onEntryClick(Listing listing, Click click) {
         ConfirmMenu.open(this.viewer, this.icon(listing), () -> {
            this.house.cancel(this.viewer, listing.id());
            this.open();
         }, this::open);
      }

      @Override
      protected ItemStack emptyIcon() {
         return button(Material.STRUCTURE_VOID, "no-listings");
      }
   }

   private static final class BinMenu extends PagedMenu<Integer> {
      private final AuctionHouse house;

      BinMenu(Player viewer, AuctionHouse house, Menu parent) {
         super(viewer, 4, Messages.get(viewer, "auction.menu.bin-title"), parent);
         this.house = house;
      }

      @Override
      protected List<Integer> entries() {
         List<Integer> indexes = new ArrayList<>();
         for (int i = 0; i < this.house.bin(this.viewer.getUniqueId()).size(); i++) {
            indexes.add(i);
         }
         return indexes;
      }

      @Override
      protected ItemStack icon(Integer index) {
         return AuctionMenus.icon(this.viewer, this.house.bin(this.viewer.getUniqueId()).get(index), List.of(Messages.raw("auction.menu.click-collect")));
      }

      @Override
      protected void onEntryClick(Integer index, Click click) {
         this.house.collect(this.viewer, index);
         this.refresh();
      }

      @Override
      protected void renderFooter() {
         if (!this.house.bin(this.viewer.getUniqueId()).isEmpty()) {
            this.set(this.footer(8), button(Material.HOPPER_MINECART, "collect-all"), click -> {
               this.house.collectAll(this.viewer);
               this.refresh();
            });
         }
      }

      @Override
      protected ItemStack emptyIcon() {
         return button(Material.STRUCTURE_VOID, "bin-empty");
      }
   }
}
