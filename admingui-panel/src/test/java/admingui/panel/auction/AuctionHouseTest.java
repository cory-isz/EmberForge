package admingui.panel.auction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import admingui.panel.economy.EconomyStore;
import admingui.panel.gui.Menu;
import admingui.panel.hooks.VaultHook;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class AuctionHouseTest extends TestServer {
   private EconomyStore economy;
   private AuctionHouse house;
   private PlayerMock seller;
   private PlayerMock buyer;

   @BeforeEach
   void setUp() {
      this.economy = new EconomyStore(this.plugin);
      this.economy.start();
      VaultHook.reset();
      this.house = new AuctionHouse(this.plugin);
      this.house.start();
      this.seller = this.server.addPlayer("Seller");
      this.buyer = this.server.addPlayer("Buyer");
      this.economy.set(this.seller.getUniqueId(), 1000);
      this.economy.set(this.buyer.getUniqueId(), 1000);
   }

   @AfterEach
   void tearDown() {
      this.house.shutdown();
      this.economy.shutdown();
      VaultHook.reset();
   }

   private double money(PlayerMock player) {
      return this.economy.balance(player.getUniqueId());
   }

   private UUID listDiamonds(int amount, double price) {
      this.seller.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND, amount));
      this.house.sell(this.seller, price);
      return this.house.listingsOf(this.seller.getUniqueId()).get(this.house.listingsOf(this.seller.getUniqueId()).size() - 1).id();
   }

   @Test
   void listTakesItemAndFee() {
      this.listDiamonds(5, 500);
      assertEquals(Material.AIR, this.seller.getInventory().getItemInMainHand().getType());
      assertEquals(1, this.house.listingsOf(this.seller.getUniqueId()).size());
      assertEquals(990.0, this.money(this.seller), 0.001, "2% listing fee");
   }

   @Test
   void buyMovesItemAndMoneyMinusTax() {
      UUID id = this.listDiamonds(5, 500);
      this.house.buy(this.buyer, id);
      assertTrue(this.buyer.getInventory().contains(Material.DIAMOND, 5));
      assertEquals(500.0, this.money(this.buyer), 0.001);
      assertEquals(990.0 + 475.0, this.money(this.seller), 0.001, "5% sales tax");
      assertNull(this.house.listing(id));
      assertTrue(received(this.seller, "bought your"));

      this.house.buy(this.buyer, id);
      assertEquals(500.0, this.money(this.buyer), 0.001, "can't buy the same listing twice");
   }

   @Test
   void cantBuyOwnOrUnaffordable() {
      UUID id = this.listDiamonds(1, 5000);
      this.house.buy(this.seller, id);
      this.house.buy(this.buyer, id);
      assertNotNull(this.house.listing(id));
      assertEquals(1000.0, this.money(this.buyer), 0.001);
   }

   @Test
   void listingRules() {
      this.seller.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND));
      this.house.sell(this.seller, 0);
      this.house.sell(this.seller, -5);
      this.house.sell(this.seller, Double.NaN);
      this.house.sell(this.seller, 5_000_000_000.0);
      assertEquals(0, this.house.listingsOf(this.seller.getUniqueId()).size(), "bad prices");

      this.seller.getInventory().setItemInMainHand(new ItemStack(Material.BEDROCK));
      this.house.sell(this.seller, 100);
      assertEquals(0, this.house.listingsOf(this.seller.getUniqueId()).size(), "blacklisted");

      this.seller.setGameMode(GameMode.CREATIVE);
      this.seller.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND));
      this.house.sell(this.seller, 100);
      assertEquals(0, this.house.listingsOf(this.seller.getUniqueId()).size(), "creative");
      assertEquals(Material.DIAMOND, this.seller.getInventory().getItemInMainHand().getType(), "kept the item");
   }

   @Test
   void listingLimit() {
      for (int i = 0; i < 7; i++) {
         this.listDiamonds(1, 10);
      }
      assertEquals(5, this.house.listingsOf(this.seller.getUniqueId()).size());
      this.seller.addAttachment(this.plugin, "adminpanel.auction.limit.vip", true);
      assertTrue(this.seller.hasPermission("adminpanel.auction.limit.vip"), "attachment works");
      assertEquals(java.util.Set.of("default", "vip", "mvp"), this.plugin.getConfig().getConfigurationSection("auction.limits").getKeys(false));
      assertEquals(10, this.house.limitFor(this.seller));
   }

   @Test
   void expiredGoesToBinAndCanBeCollected() {
      this.plugin.getConfig().set("auction.duration-hours", 1);
      this.listDiamonds(3, 100);
      // pretend an hour passed by rewriting the listing's expiry
      Listing listing = this.house.listingsOf(this.seller.getUniqueId()).get(0);
      this.house.cancel(this.seller, listing.id());
      assertTrue(this.seller.getInventory().contains(Material.DIAMOND, 3), "cancel gives it back");

      this.seller.getInventory().clear();
      this.listDiamonds(3, 100);
      Listing again = this.house.listingsOf(this.seller.getUniqueId()).get(0);
      this.replaceExpiry(again, System.currentTimeMillis() - 1);
      this.house.expire();
      assertEquals(0, this.house.listingsOf(this.seller.getUniqueId()).size());
      assertEquals(1, this.house.bin(this.seller.getUniqueId()).size());
      assertTrue(this.house.collect(this.seller, 0));
      assertTrue(this.seller.getInventory().contains(Material.DIAMOND, 3));
      assertEquals(0, this.house.bin(this.seller.getUniqueId()).size());
   }

   private void replaceExpiry(Listing listing, long expiresAt) {
      try {
         var field = AuctionHouse.class.getDeclaredField("listings");
         field.setAccessible(true);
         @SuppressWarnings("unchecked")
         var map = (java.util.Map<UUID, Listing>)field.get(this.house);
         map.put(listing.id(), new Listing(listing.id(), listing.seller(), listing.sellerName(), listing.item(), listing.price(), listing.listedAt(), expiresAt));
      } catch (ReflectiveOperationException e) {
         throw new AssertionError(e);
      }
   }

   @Test
   void fullInventoryPurchaseGoesToBin() {
      UUID id = this.listDiamonds(1, 10);
      // every slot, armor and offhand included: the test server's addItem spills into those
      for (int i = 0; i < this.buyer.getInventory().getSize(); i++) {
         this.buyer.getInventory().setItem(i, new ItemStack(Material.DIRT, 64));
      }
      this.house.buy(this.buyer, id);
      assertEquals(1, this.house.bin(this.buyer.getUniqueId()).size());
   }

   @Test
   void staffRemovalReturnsToSeller() {
      UUID id = this.listDiamonds(2, 10);
      PlayerMock staff = this.server.addPlayer("Staff");
      this.house.cancel(this.buyer, id);
      assertNotNull(this.house.listing(id), "random players can't remove listings");
      staff.setOp(true);
      this.house.cancel(staff, id);
      assertNull(this.house.listing(id));
      assertEquals(1, this.house.bin(this.seller.getUniqueId()).size());
   }

   @Test
   void offlineSellerStillGetsPaid() {
      UUID id = this.listDiamonds(1, 200);
      UUID sellerId = this.seller.getUniqueId();
      this.seller.disconnect();
      this.house.buy(this.buyer, id);
      // 1000 - 4 listing fee (2% of 200) + 190 (200 minus 5% tax)
      assertEquals(1186.0, this.economy.balance(sellerId), 0.001, "paid while offline");
   }

   @Test
   void browseFiltersAndSorts() {
      this.listDiamonds(1, 300);
      this.seller.getInventory().setItemInMainHand(new ItemStack(Material.IRON_SWORD));
      this.house.sell(this.seller, 50);
      this.seller.getInventory().setItemInMainHand(new ItemStack(Material.BREAD, 10));
      this.house.sell(this.seller, 5);
      assertEquals(3, this.house.browse(AuctionHouse.Category.ALL, AuctionHouse.Sort.NEWEST, null).size());
      assertEquals(Material.IRON_SWORD, this.house.browse(AuctionHouse.Category.COMBAT, AuctionHouse.Sort.NEWEST, null).get(0).item().getType());
      assertEquals(1, this.house.browse(AuctionHouse.Category.FOOD, AuctionHouse.Sort.NEWEST, null).size());
      assertEquals(5.0, this.house.browse(AuctionHouse.Category.ALL, AuctionHouse.Sort.PRICE_LOW, null).get(0).price());
      assertEquals(300.0, this.house.browse(AuctionHouse.Category.ALL, AuctionHouse.Sort.PRICE_HIGH, null).get(0).price());
      assertEquals(1, this.house.browse(AuctionHouse.Category.ALL, AuctionHouse.Sort.NEWEST, "diam").size());
   }

   @Test
   void menusClickWithoutErrors() {
      List<String> errors = new ArrayList<>();
      this.plugin.getLogger().addHandler(new Handler() {
         @Override
         public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
               errors.add(record.getMessage() + " " + record.getThrown());
            }
         }

         @Override
         public void flush() {
         }

         @Override
         public void close() {
         }
      });
      this.listDiamonds(2, 50);
      this.seller.getInventory().setItemInMainHand(new ItemStack(Material.IRON_SWORD));
      this.house.sell(this.seller, 20);
      this.buyer.setOp(true);
      record Opener(PlayerMock viewer, Runnable open) {
      }
      List<Opener> openers = List.of(new Opener(this.buyer, () -> AuctionMenus.open(this.buyer)), new Opener(this.seller, () -> AuctionMenus.openListings(this.seller)),
         new Opener(this.buyer, () -> AuctionMenus.openBin(this.buyer)), new Opener(this.seller, () -> AuctionMenus.open(this.seller)));
      for (Opener opener : openers) {
         opener.open().run();
         int size = opener.viewer().getOpenInventory().getTopInventory().getSize();
         for (int slot = 0; slot < size; slot++) {
            for (ClickType type : List.of(ClickType.LEFT, ClickType.RIGHT, ClickType.SHIFT_RIGHT)) {
               opener.open().run();
               opener.viewer().simulateInventoryClick(opener.viewer().getOpenInventory(), type, slot);
               this.tick(1);
            }
         }
      }
      assertTrue(errors.isEmpty(), String.valueOf(errors));
   }
}
