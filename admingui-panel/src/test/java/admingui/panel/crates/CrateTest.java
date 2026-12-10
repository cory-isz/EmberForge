package admingui.panel.crates;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import admingui.panel.economy.EconomyStore;
import admingui.panel.economy.ShopService;
import admingui.panel.extras.AsyncYamlSaver;
import admingui.panel.gui.Menu;
import admingui.panel.hooks.VaultHook;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class CrateTest extends TestServer {
   private EconomyStore economy;
   private CrateService crates;
   private PlayerMock alice;

   @BeforeEach
   void setUp() throws Exception {
      Files.copy(Path.of("src/main/resources/crates.yml"), this.plugin.getDataFolder().toPath().resolve("crates.yml"), StandardCopyOption.REPLACE_EXISTING);
      this.economy = new EconomyStore(this.plugin);
      this.economy.start();
      VaultHook.reset();
      this.crates = new CrateService(this.plugin);
      this.crates.start();
      this.crates.random = new Random(42L);
      this.alice = this.server.addPlayer("Alice");
      this.economy.ensureAccount(this.alice);
      this.economy.set(this.alice.getUniqueId(), 100_000);
      messages(this.alice);
   }

   @AfterEach
   void tearDown() {
      if (this.crates != null) {
         this.crates.shutdown();
      }
      this.economy.shutdown();
      VaultHook.reset();
   }

   /** A crate with one diamond prize and the "common" key, opening instantly. */
   private Crate testCrate() {
      Crate crate = new Crate("test");
      crate.keyId = "common";
      crate.animation = Crate.Animation.INSTANT;
      CrateReward diamond = new CrateReward("diamond");
      diamond.item = new ItemStack(Material.DIAMOND, 2);
      diamond.weight = 1;
      crate.rewards.put(diamond.id, diamond);
      this.crates.crates.put(crate.id, crate);
      return crate;
   }

   private CrateKey common() {
      return this.crates.key("common");
   }

   @Test
   void bundledFileLoads() {
      assertEquals(List.of("common", "rare", "legendary"), new ArrayList<>(this.crates.crates.keySet()));
      assertEquals(List.of("common", "rare", "legendary"), new ArrayList<>(this.crates.keys.keySet()));
      Crate common = this.crates.crate("common");
      assertEquals(5, common.rewards.size());
      assertEquals(100.0, common.totalWeight(), 0.001);
      assertEquals(40.0, common.chance(common.rewards.get("bread")), 0.001);
      assertEquals(3, this.common().offers().size());
   }

   @Test
   void onlySignedItemsAreKeys() {
      ItemStack real = this.crates.keyItem(this.common(), 3);
      assertEquals("common", this.crates.keyIdOf(real));

      // same look, no signature
      ItemStack renamed = new ItemStack(Material.TRIPWIRE_HOOK);
      ItemMeta meta = renamed.getItemMeta();
      meta.displayName(real.getItemMeta().displayName());
      renamed.setItemMeta(meta);
      assertNull(this.crates.keyIdOf(renamed));

      // the id tag copied onto another key type's signature
      ItemStack forged = this.crates.keyItem(this.common(), 1);
      ItemMeta forgedMeta = forged.getItemMeta();
      forgedMeta.getPersistentDataContainer().set(new NamespacedKey(this.plugin, "crate_key"), PersistentDataType.STRING, "legendary");
      forged.setItemMeta(forgedMeta);
      assertNull(this.crates.keyIdOf(forged));

      // signed with another server's secret
      ItemStack foreign = new KeyItems(this.plugin, "another-secret").create(this.common(), 1);
      assertNull(this.crates.keyIdOf(foreign));

      this.alice.getInventory().addItem(renamed, forged, foreign);
      assertEquals(0, this.crates.carriedKeys(this.alice, "common"));
      this.alice.getInventory().addItem(real);
      assertEquals(3, this.crates.carriedKeys(this.alice, "common"));
   }

   @Test
   void buyChargesAndDeliversKeys() {
      CrateKey key = this.common();
      assertTrue(this.crates.buy(this.alice, key, key.offers().get(0)));
      assertEquals(99_000, VaultHook.balance(this.alice), 0.001);
      assertTrue(this.crates.buy(this.alice, key, new CrateKey.Bundle(5, 4500)));
      assertEquals(94_500, VaultHook.balance(this.alice), 0.001);
      assertEquals(6, this.crates.totalKeys(this.alice, "common"));

      // an offer that isn't one of the key's current offers is refused
      assertFalse(this.crates.buy(this.alice, key, new CrateKey.Bundle(100, 1)));
      assertEquals(94_500, VaultHook.balance(this.alice), 0.001);

      // not enough money: nothing changes
      this.economy.set(this.alice.getUniqueId(), 10);
      assertFalse(this.crates.buy(this.alice, key, key.offers().get(0)));
      assertEquals(10, VaultHook.balance(this.alice), 0.001);
      assertEquals(6, this.crates.totalKeys(this.alice, "common"));
      assertEquals(2, this.crates.data.transactions().stream().filter(t -> t.type().equals("BUY")).count());
   }

   @Test
   void sellRespectsSettingsAndLimits() {
      CrateKey common = this.common();
      this.crates.giveKeys(this.alice, common, 5, "test");
      assertTrue(this.crates.sell(this.alice, common, 3));
      assertEquals(100_000 + 3 * 400, VaultHook.balance(this.alice), 0.001);
      assertEquals(2, this.crates.totalKeys(this.alice, "common"));
      assertFalse(this.crates.sell(this.alice, common, 0));

      // legendary keys can't be sold
      CrateKey legendary = this.crates.key("legendary");
      this.crates.giveKeys(this.alice, legendary, 1, "test");
      assertFalse(this.crates.sell(this.alice, legendary, 1));
      assertEquals(1, this.crates.totalKeys(this.alice, "legendary"));

      // rare: 16 at once, 32 a day
      CrateKey rare = this.crates.key("rare");
      this.crates.giveKeys(this.alice, rare, 50, "test");
      assertEquals(16, this.crates.sellable(this.alice, rare));
      assertTrue(this.crates.sell(this.alice, rare, 16));
      assertTrue(this.crates.sell(this.alice, rare, 16));
      assertEquals(0, this.crates.sellable(this.alice, rare));
      assertFalse(this.crates.sell(this.alice, rare, 1));
      assertEquals(18, this.crates.totalKeys(this.alice, "rare"));

      // a look-alike item is never bought back
      ItemStack fake = new ItemStack(Material.TRIPWIRE_HOOK, 10);
      this.alice.getInventory().addItem(fake);
      this.crates.takeKeys(this.alice, common, 100, "test");
      assertEquals(0, this.crates.sellable(this.alice, common));
      assertFalse(this.crates.sell(this.alice, common, 1));
   }

   @Test
   void openingUsesOneKeyAndGivesThePrizeOnce() {
      Crate crate = this.testCrate();
      this.crates.giveKeys(this.alice, this.common(), 2, "test");
      assertTrue(this.crates.open(this.alice, crate, false));
      assertEquals(1, this.crates.totalKeys(this.alice, "common"));
      assertTrue(this.alice.getInventory().contains(Material.DIAMOND, 2));
      CrateData.PlayerData data = this.crates.data.existing(this.alice.getUniqueId());
      assertNull(data.pending);
      assertEquals(1, data.history.size());
      assertEquals(1, data.opened);

      // finishing again (e.g. a second close event) must not give the prize again
      this.crates.finish(this.alice, crate, crate.rewards.get("diamond"), null);
      int diamonds = 0;
      for (ItemStack item : this.alice.getInventory().getStorageContents()) {
         if (item != null && item.getType() == Material.DIAMOND) {
            diamonds += item.getAmount();
         }
      }
      assertEquals(2, diamonds);
   }

   @Test
   void noKeyNoOpening() {
      Crate crate = this.testCrate();
      assertFalse(this.crates.open(this.alice, crate, false));
      assertFalse(this.alice.getInventory().contains(Material.DIAMOND));
      crate.enabled = false;
      this.crates.giveKeys(this.alice, this.common(), 1, "test");
      assertFalse(this.crates.open(this.alice, crate, false));
      assertEquals(1, this.crates.totalKeys(this.alice, "common"));
   }

   @Test
   void prizeIsSavedBeforeTheAnimationAndDoubleOpenIsBlocked() throws Exception {
      Crate crate = this.testCrate();
      crate.animation = Crate.Animation.ROULETTE;
      crate.duration = 3.0;
      this.crates.giveKeys(this.alice, this.common(), 3, "test");
      assertTrue(this.crates.open(this.alice, crate, false));
      assertFalse(this.crates.open(this.alice, crate, false));
      assertEquals(2, this.crates.totalKeys(this.alice, "common"));

      // the pick is on disk before the animation ends
      AsyncYamlSaver.flushAll();
      CrateData fromDisk = new CrateData(this.plugin);
      fromDisk.load();
      assertNotNull(fromDisk.existing(this.alice.getUniqueId()).pending);
      assertEquals("diamond", fromDisk.existing(this.alice.getUniqueId()).pending.reward());
      assertFalse(this.alice.getInventory().contains(Material.DIAMOND));

      this.tick(200);
      assertTrue(this.alice.getInventory().contains(Material.DIAMOND, 2));
      assertNull(this.crates.data.existing(this.alice.getUniqueId()).pending);
      assertTrue(this.crates.opening.isEmpty());
   }

   @Test
   void closingTheAnimationStillGivesThePrize() {
      Crate crate = this.testCrate();
      crate.animation = Crate.Animation.ROULETTE;
      this.crates.giveKeys(this.alice, this.common(), 1, "test");
      assertTrue(this.crates.open(this.alice, crate, false));
      this.alice.closeInventory();
      this.tick(2);
      assertTrue(this.alice.getInventory().contains(Material.DIAMOND, 2));
      assertTrue(this.crates.opening.isEmpty());
   }

   @Test
   void interruptedPrizeIsDeliveredLater() {
      Crate crate = this.testCrate();
      CrateData.PlayerData data = this.crates.data.player(this.alice.getUniqueId());
      data.pending = new CrateData.Pending(crate.id, "diamond", "common");
      this.crates.deliverPending(this.alice);
      this.crates.deliverPending(this.alice);
      int diamonds = 0;
      for (ItemStack item : this.alice.getInventory().getStorageContents()) {
         if (item != null && item.getType() == Material.DIAMOND) {
            diamonds += item.getAmount();
         }
      }
      assertEquals(2, diamonds);
      assertNull(data.pending);

      // a prize that was deleted meanwhile gives the key back instead
      data.pending = new CrateData.Pending(crate.id, "gone", "common");
      this.crates.deliverPending(this.alice);
      assertNull(data.pending);
      assertEquals(1, this.crates.totalKeys(this.alice, "common"));
   }

   @Test
   void fullInventory() {
      Crate crate = this.testCrate();
      this.crates.giveKeys(this.alice, this.common(), 2, "test");
      for (int slot = 0; slot < 36; slot++) {
         if (this.alice.getInventory().getItem(slot) == null) {
            this.alice.getInventory().setItem(slot, new ItemStack(Material.STONE, 64));
         }
      }
      // the test server's addItem also uses armor and off-hand slots, so fill those too
      this.alice.getInventory().setArmorContents(new ItemStack[]{new ItemStack(Material.STONE), new ItemStack(Material.STONE),
         new ItemStack(Material.STONE), new ItemStack(Material.STONE)});
      this.alice.getInventory().setItemInOffHand(new ItemStack(Material.STONE, 64));
      // needs a free slot by default, and the key isn't used
      int before = this.crates.totalKeys(this.alice, "common");
      assertFalse(this.crates.open(this.alice, crate, false));
      assertEquals(before, this.crates.totalKeys(this.alice, "common"));

      // without that rule the prize waits in /crate claim
      this.crates.requireFreeSlot = false;
      messages(this.alice);
      assertTrue(this.crates.open(this.alice, crate, false));
      assertEquals(1, this.crates.data.existing(this.alice.getUniqueId()).unclaimed.size(),
         () -> java.util.Arrays.toString(this.alice.getInventory().getContents()) + " " + messages(this.alice));
      this.crates.claim(this.alice);
      assertEquals(1, this.crates.data.existing(this.alice.getUniqueId()).unclaimed.size());
      this.alice.getInventory().setItem(0, null);
      this.crates.claim(this.alice);
      assertTrue(this.crates.data.existing(this.alice.getUniqueId()).unclaimed.isEmpty());
      assertTrue(this.alice.getInventory().contains(Material.DIAMOND, 2));
   }

   @Test
   void rollFollowsWeights() {
      Crate crate = new Crate("weights");
      CrateReward often = new CrateReward("often");
      often.weight = 90;
      CrateReward rarely = new CrateReward("rarely");
      rarely.weight = 10;
      CrateReward never = new CrateReward("never");
      never.weight = 0;
      CrateReward once = new CrateReward("once");
      once.weight = 1000;
      once.oncePerPlayer = true;
      crate.rewards.put(often.id, often);
      crate.rewards.put(rarely.id, rarely);
      crate.rewards.put(never.id, never);
      crate.rewards.put(once.id, once);
      this.crates.data.player(this.alice.getUniqueId()).won.add("weights:once");

      List<CrateReward> pool = this.crates.pool(this.alice.getUniqueId(), crate);
      assertEquals(List.of(often, rarely), pool);
      int rare = 0;
      for (int i = 0; i < 20_000; i++) {
         if (this.crates.roll(pool) == rarely) {
            rare++;
         }
      }
      assertTrue(rare > 1600 && rare < 2400, "rare=" + rare);
   }

   @Test
   void keysAndHistorySurviveARestart() {
      Crate crate = this.testCrate();
      this.crates.giveKeys(this.alice, this.common(), 4, "test");
      this.crates.withdrawKeys(this.alice, this.common(), 1);
      this.crates.open(this.alice, crate, false);
      int stored = this.crates.storedKeys(this.alice.getUniqueId(), "common");
      this.crates.shutdown();
      AsyncYamlSaver.flushAll();

      this.crates = new CrateService(this.plugin);
      this.crates.start();
      assertEquals(stored, this.crates.storedKeys(this.alice.getUniqueId(), "common"));
      assertEquals(1, this.crates.data.existing(this.alice.getUniqueId()).history.size());
      assertFalse(this.crates.data.transactions().isEmpty());
      // keys handed out before the restart still work
      assertTrue(this.crates.carriedKeys(this.alice, "common") > 0);
   }

   @Test
   void adminEditsAreSaved() {
      Crate crate = this.testCrate();
      crate.name = "<red>Renamed";
      this.common().sellPrice = 123;
      this.crates.saveDefinitions();
      this.crates.shutdown();
      AsyncYamlSaver.flushAll();

      this.crates = new CrateService(this.plugin);
      this.crates.start();
      assertEquals("<red>Renamed", this.crates.crate("test").name);
      assertEquals(2, this.crates.crate("test").rewards.get("diamond").item.getAmount());
      assertEquals(123, this.crates.key("common").sellPrice, 0.001);
   }

   @Test
   void bundlesParse() {
      assertEquals(List.of(new CrateKey.Bundle(5, 4500), new CrateKey.Bundle(10, 8000)), AdminMenus.parseBundles("5:4500, 10=8000"));
      assertTrue(AdminMenus.parseBundles("none").isEmpty());
      assertNull(AdminMenus.parseBundles("5"));
      assertNull(AdminMenus.parseBundles("0:10"));
      assertNull(AdminMenus.parseBundles("5:-1"));
   }

   @Test
   void shopShowsCrateButtons() {
      ShopService shop = new ShopService(this.plugin);
      shop.start();
      shop.openShop(this.alice);
      for (int slot : new int[]{6, 7, 8}) {
         ItemStack item = this.alice.getOpenInventory().getTopInventory().getItem(slot);
         assertNotNull(item);
         assertTrue(item.getType() != Material.GRAY_STAINED_GLASS_PANE && item.getType() != Material.BLACK_STAINED_GLASS_PANE, "slot " + slot);
      }
   }

   /** Clicks every slot (left, right, shift) in every crate menu and fails on any logged error. */
   @Test
   void everyButtonWorks() {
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
      this.alice.setOp(true);
      this.crates.giveKeys(this.alice, this.common(), 64, "test");
      this.crates.giveKeys(this.alice, this.crates.key("rare"), 64, "test");
      // the test server has no /eco, so prizes that run commands would log "unknown command"
      this.crates.crates.values().forEach(crate -> {
         crate.animation = Crate.Animation.INSTANT;
         crate.rewards.values().removeIf(reward -> !reward.commands.isEmpty());
      });
      this.crates.saveDefinitions();
      AsyncYamlSaver.flushAll();
      ShopService shop = new ShopService(this.plugin);
      shop.start();

      List<Supplier<Menu>> menus = new ArrayList<>();
      menus.add(() -> new PlayerMenus.CratesMenu(this.crates, this.alice, null));
      menus.add(() -> new PlayerMenus.PreviewMenu(this.crates, this.alice, this.crates.crate("common"), null));
      menus.add(() -> new PlayerMenus.HistoryMenu(this.crates, this.alice, this.alice.getUniqueId(), "Alice", null));
      menus.add(() -> new PlayerMenus.KeysMenu(this.crates, this.alice, null));
      menus.add(() -> new PlayerMenus.BuyKeysMenu(this.crates, this.alice, null));
      menus.add(() -> new PlayerMenus.BuyOffersMenu(this.crates, this.alice, this.common(), null));
      menus.add(() -> new PlayerMenus.SellKeysMenu(this.crates, this.alice, null));
      menus.add(() -> new PlayerMenus.SellAmountMenu(this.crates, this.alice, this.crates.key("rare"), null));
      menus.add(() -> new AdminMenus.Hub(this.crates, this.alice, null));
      menus.add(() -> new AdminMenus.CrateList(this.crates, this.alice, null));
      menus.add(() -> new AdminMenus.CrateEdit(this.crates, this.alice, this.crates.crate("rare"), null));
      menus.add(() -> new AdminMenus.LocationList(this.crates, this.alice, this.crates.crate("rare"), null));
      menus.add(() -> new AdminMenus.RewardList(this.crates, this.alice, this.crates.crate("rare"), null));
      menus.add(() -> new AdminMenus.RewardEdit(this.crates, this.alice, this.crates.crate("rare"), this.crates.crate("rare").rewards.get("sword"), null));
      menus.add(() -> new AdminMenus.KeyList(this.crates, this.alice, null));
      menus.add(() -> new AdminMenus.KeyEdit(this.crates, this.alice, this.crates.key("rare"), null));
      menus.add(() -> new AdminMenus.LogMenu(this.crates, this.alice, null, null, null));
      menus.add(() -> new AdminMenus.PlayerList(this.crates, this.alice, null));
      menus.add(() -> new AdminMenus.PlayerEdit(this.crates, this.alice, this.alice.getUniqueId(), "Alice", null));
      menus.add(() -> {
         shop.openShop(this.alice);
         return (Menu) this.alice.getOpenInventory().getTopInventory().getHolder();
      });

      for (Supplier<Menu> factory : menus) {
         factory.get().open();
         int size = this.alice.getOpenInventory().getTopInventory().getSize();
         for (int slot = 0; slot < size; slot++) {
            for (ClickType type : List.of(ClickType.LEFT, ClickType.RIGHT, ClickType.SHIFT_LEFT, ClickType.SHIFT_RIGHT)) {
               factory.get().open();
               if (this.alice.getOpenInventory().getTopInventory().getHolder() instanceof Menu) {
                  this.alice.simulateInventoryClick(this.alice.getOpenInventory(), type, slot);
                  this.tick(1);
               }
            }
         }
      }
      assertTrue(errors.isEmpty(), String.valueOf(errors));
   }
}
