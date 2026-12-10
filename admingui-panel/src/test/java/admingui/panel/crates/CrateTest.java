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
      assertEquals(30.0, common.chance(common.rewards.get("bread")), 0.001);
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
   void buyVirtualOrPhysical() {
      CrateKey key = this.common();
      // virtual: nothing in the inventory, all in storage
      assertTrue(this.crates.buy(this.alice, key, new CrateKey.Bundle(5, 4500), false));
      assertEquals(5, this.crates.storedKeys(this.alice.getUniqueId(), "common"));
      assertEquals(0, this.crates.carriedKeys(this.alice, "common"));
      // physical: key items
      assertTrue(this.crates.buy(this.alice, key, key.offers().get(0), true));
      assertEquals(1, this.crates.carriedKeys(this.alice, "common"));
      assertEquals(5, this.crates.storedKeys(this.alice.getUniqueId(), "common"));
      assertEquals(100_000 - 4500 - 1000, VaultHook.balance(this.alice), 0.001);
      assertEquals(1, this.crates.data.transactions().stream().filter(t -> t.type().equals("BUY_VIRTUAL")).count());
   }

   @Test
   void physicalKeysTurnIntoVirtualKeys() {
      this.crates.giveKeys(this.alice, this.common(), 6, "test");
      this.crates.giveKeys(this.alice, this.crates.key("rare"), 2, "test");
      // look-alikes are left alone
      this.alice.getInventory().addItem(new ItemStack(Material.TRIPWIRE_HOOK, 5));
      assertEquals(2, this.crates.depositKeys(this.alice, this.common(), 2));
      assertEquals(4, this.crates.carriedKeys(this.alice, "common"));
      assertEquals(2, this.crates.storedKeys(this.alice.getUniqueId(), "common"));
      // everything at once
      assertEquals(6, this.crates.depositKeys(this.alice, null, Integer.MAX_VALUE));
      assertEquals(0, this.crates.carriedKeys(this.alice, "common"));
      assertEquals(6, this.crates.storedKeys(this.alice.getUniqueId(), "common"));
      assertEquals(2, this.crates.storedKeys(this.alice.getUniqueId(), "rare"));
      assertTrue(this.alice.getInventory().contains(Material.TRIPWIRE_HOOK, 5), "plain hooks stay");
      // nothing left to move
      assertEquals(0, this.crates.depositKeys(this.alice, null, Integer.MAX_VALUE));
      // and back again
      assertEquals(3, this.crates.withdrawKeys(this.alice, this.common(), 3));
      assertEquals(3, this.crates.carriedKeys(this.alice, "common"));
      // virtual keys open crates too
      this.crates.takeKeys(this.alice, this.common(), 100, "test");
      this.crates.buy(this.alice, this.common(), this.common().offers().get(0), false);
      assertTrue(this.crates.open(this.alice, this.testCrate(), false));
      assertEquals(0, this.crates.totalKeys(this.alice, "common"));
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
      // the test server's addItem also uses armor, off-hand and extra slots, so fill every slot
      for (int slot = 0; slot < this.alice.getInventory().getSize(); slot++) {
         if (this.alice.getInventory().getItem(slot) == null) {
            this.alice.getInventory().setItem(slot, new ItemStack(Material.STONE, 64));
         }
      }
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
      this.common().buyPrice = 123;
      this.crates.saveDefinitions();
      this.crates.shutdown();
      AsyncYamlSaver.flushAll();

      this.crates = new CrateService(this.plugin);
      this.crates.start();
      assertEquals("<red>Renamed", this.crates.crate("test").name);
      assertEquals(2, this.crates.crate("test").rewards.get("diamond").item.getAmount());
      assertEquals(123, this.crates.key("common").buyPrice, 0.001);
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
      org.bukkit.inventory.Inventory top = this.alice.getOpenInventory().getTopInventory();
      // exactly one crate section, on slot 24
      assertEquals(Material.ENDER_CHEST, top.getItem(24).getType());
      long crateButtons = java.util.stream.IntStream.range(0, top.getSize())
         .filter(slot -> top.getItem(slot) != null && (top.getItem(slot).getType() == Material.ENDER_CHEST || top.getItem(slot).getType() == Material.TRIPWIRE_HOOK))
         .count();
      assertEquals(1, crateButtons);
      // left-click: crates, right-click: buy keys
      this.alice.simulateInventoryClick(this.alice.getOpenInventory(), org.bukkit.event.inventory.ClickType.LEFT, 24);
      assertTrue(this.alice.getOpenInventory().getTopInventory().getHolder() instanceof PlayerMenus.CratesMenu);
      shop.openShop(this.alice);
      this.alice.simulateInventoryClick(this.alice.getOpenInventory(), org.bukkit.event.inventory.ClickType.RIGHT, 24);
      assertTrue(this.alice.getOpenInventory().getTopInventory().getHolder() instanceof PlayerMenus.BuyKeysMenu);
   }

   @Test
   void oldShopFileGetsTheNewLayout() throws Exception {
      java.io.File file = new java.io.File(this.plugin.getDataFolder(), "shop.yml");
      org.bukkit.configuration.file.YamlConfiguration old = new org.bukkit.configuration.file.YamlConfiguration();
      old.set("rows", 4);
      old.set("categories.blocks.slot", 10);
      old.set("categories.blocks.icon", "BRICKS");
      old.set("categories.blocks.items", List.of(java.util.Map.of("material", "STONE", "amount", 16, "buy", 50, "sell", -1)));
      old.set("categories.utility.slot", 24);
      old.set("categories.spawners.slot", 4);
      old.set("categories.keys.slot", 2);
      old.set("categories.mine.slot", 30);
      old.save(file);
      ShopService shop = new ShopService(this.plugin);
      shop.start();
      assertEquals(22, shop.categories().get("utility").slot());
      assertEquals(23, shop.categories().get("spawners").slot());
      assertEquals(-1, shop.categories().get("keys").slot(), "old crate keys section hidden");
      assertEquals(30, shop.categories().get("mine").slot(), "own categories stay put");
      assertEquals(1, shop.categories().get("blocks").items().size(), "items untouched");
      assertTrue(new java.io.File(this.plugin.getDataFolder(), "shop.yml.old").exists());
      assertEquals(2, org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file).getInt("layout-version"));
      shop.openShop(this.alice);
      assertEquals(Material.ENDER_CHEST, this.alice.getOpenInventory().getTopInventory().getItem(24).getType());
      file.delete();
      new java.io.File(this.plugin.getDataFolder(), "shop.yml.old").delete();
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
