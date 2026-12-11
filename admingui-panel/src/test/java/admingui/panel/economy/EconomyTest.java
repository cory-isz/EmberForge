package admingui.panel.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import admingui.panel.extras.AsyncYamlSaver;
import admingui.panel.hooks.VaultHook;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class EconomyTest extends TestServer {
   private EconomyStore store;
   private ShopService shop;
   private EconomyCommands commands;
   private PlayerMock alice;
   private PlayerMock bob;

   @BeforeEach
   void setUp() {
      this.store = new EconomyStore(this.plugin);
      this.store.start();
      VaultHook.reset();
      this.commands = new EconomyCommands(this.store);
      this.shop = new ShopService(this.plugin);
      this.shop.start();
      this.alice = this.server.addPlayer("Alice");
      this.bob = this.server.addPlayer("Bob");
      this.store.ensureAccount(this.alice);
      this.store.ensureAccount(this.bob);
      messages(this.alice);
   }

   @AfterEach
   void tearDown() {
      this.store.shutdown();
      VaultHook.reset();
   }

   private void run(PlayerMock player, String command, String... args) {
      this.commands.onCommand(player, this.server.getPluginCommand(command) != null ? this.server.getPluginCommand(command)
         : new org.bukkit.command.defaults.BukkitCommand(command) {
            @Override
            public boolean execute(org.bukkit.command.CommandSender sender, String label, String[] arguments) {
               return true;
            }
         }, command, args);
   }

   @Test
   void startingBalanceAndPay() {
      assertEquals(100.0, this.store.balance(this.alice.getUniqueId()));
      this.run(this.alice, "pay", "Bob", "40");
      assertEquals(60.0, this.store.balance(this.alice.getUniqueId()));
      assertEquals(140.0, this.store.balance(this.bob.getUniqueId()));
      assertTrue(received(this.bob, "Alice sent you"));
   }

   @Test
   void payRules() {
      this.run(this.alice, "pay", "Bob", "1000");
      this.run(this.alice, "pay", "Bob", "-5");
      this.run(this.alice, "pay", "Bob", "NaN");
      this.run(this.alice, "pay", "Alice", "5");
      this.run(this.alice, "pay", "Bob", "0.5");
      assertEquals(100.0, this.store.balance(this.alice.getUniqueId()), "nothing went through");
      assertEquals(100.0, this.store.balance(this.bob.getUniqueId()));
      this.run(this.alice, "pay", "Bob", "1.5k");
      assertEquals(100.0, this.store.balance(this.alice.getUniqueId()), "1.5k = 1500 is more than she has");
   }

   @Test
   void payWithShortNumbers() {
      this.store.set(this.alice.getUniqueId(), 5_000_000_000.0);
      this.run(this.alice, "pay", "Bob", "100m");
      assertEquals(100_000_100.0, this.store.balance(this.bob.getUniqueId()), "100m = 100,000,000");
      this.run(this.alice, "pay", "Bob", "1.5B");
      assertEquals(1_600_000_100.0, this.store.balance(this.bob.getUniqueId()), "upper case and decimals work");
      this.run(this.alice, "pay", "Bob", "2.5k");
      assertEquals(1_600_002_600.0, this.store.balance(this.bob.getUniqueId()));
      assertEquals(5_000_000_000.0 - 1_600_002_500.0, this.store.balance(this.alice.getUniqueId()), 0.001);
      assertTrue(received(this.bob, "Alice sent you"));

      while (this.alice.nextMessage() != null) {
      }
      this.run(this.alice, "pay", "Bob", "lots");
      assertTrue(received(this.alice, "not a valid amount"), "says the amount is wrong, not that it's too small");
   }

   @Test
   void neverGoesNegativeUnderConcurrentWithdrawals() throws Exception {
      this.store.set(this.alice.getUniqueId(), 100.0);
      ExecutorService pool = Executors.newFixedThreadPool(8);
      CountDownLatch go = new CountDownLatch(1);
      int[] successes = {0};
      for (int i = 0; i < 1000; i++) {
         pool.submit(() -> {
            go.await();
            if (this.store.withdraw(this.alice.getUniqueId(), 1.0)) {
               synchronized (successes) {
                  successes[0]++;
               }
            }
            return null;
         });
      }
      go.countDown();
      pool.shutdown();
      assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
      assertEquals(100, successes[0]);
      assertEquals(0.0, this.store.balance(this.alice.getUniqueId()));
   }

   @Test
   void balancesSurviveRestart() {
      this.store.set(this.alice.getUniqueId(), 4321.5);
      this.store.shutdown();
      this.tick(1);
      AsyncYamlSaver.flushAll();
      EconomyStore reloaded = new EconomyStore(this.plugin);
      reloaded.start();
      assertEquals(4321.5, reloaded.balance(this.alice.getUniqueId()));
      assertEquals("Alice", reloaded.top().get(0).name());
      reloaded.shutdown();
      this.store.start();
   }

   @Test
   void registersWithVault() {
      MockBukkit.createMockPlugin("Vault");
      VaultProvider.register(this.plugin, this.store);
      VaultHook.reset();
      Economy vault = this.server.getServicesManager().getRegistration(Economy.class).getProvider();
      assertEquals("AdminGUIPanel", vault.getName());
      assertTrue(vault.withdrawPlayer(this.alice, 30).transactionSuccess());
      assertFalse(vault.withdrawPlayer(this.alice, 9999).transactionSuccess());
      assertEquals(70.0, vault.getBalance(this.alice));
      assertTrue(VaultProvider.ours());
   }

   @Test
   void buyChargesAndGivesItems() {
      ShopService.ShopItem cobble = this.shop.categories().get("blocks").items().stream()
         .filter(item -> item.material() == Material.COBBLESTONE).findFirst().orElseThrow();
      this.store.set(this.alice.getUniqueId(), 10_000.0);
      this.shop.buy(this.alice, cobble, 1);
      assertEquals(10_000.0 - cobble.buy(), this.store.balance(this.alice.getUniqueId()), 0.001);
      assertTrue(this.alice.getInventory().contains(Material.COBBLESTONE, 16));

      this.store.set(this.alice.getUniqueId(), 5.0);
      this.shop.buy(this.alice, cobble, 1);
      assertEquals(5.0, this.store.balance(this.alice.getUniqueId()), "can't afford");
   }

   @Test
   void sellOnlyPlainItems() {
      this.alice.getInventory().addItem(new ItemStack(Material.DIAMOND, 4));
      ItemStack named = new ItemStack(Material.DIAMOND, 1);
      ItemMeta meta = named.getItemMeta();
      meta.displayName(net.kyori.adventure.text.Component.text("Event diamond"));
      named.setItemMeta(meta);
      // own slot: the test server's addItem merges stacks without comparing names
      this.alice.getInventory().setItem(20, named);
      assertEquals(-1.0, this.shop.worthOf(named), "named items have no sell value");
      this.alice.getInventory().addItem(new ItemStack(Material.DIRT, 32));

      double diamond = this.shop.worthOf(new ItemStack(Material.DIAMOND));
      double dirt = this.shop.worthOf(new ItemStack(Material.DIRT));
      this.shop.sellAll(this.alice);
      assertEquals(EconomyStore.round(100.0 + 4 * diamond + 32 * dirt), this.store.balance(this.alice.getUniqueId()), 0.001);
      assertTrue(this.alice.getInventory().containsAtLeast(named, 1), "named diamond kept");
      assertFalse(this.alice.getInventory().contains(Material.DIRT));
   }

   @Test
   void sellMenuReturnsUnsellables() {
      this.shop.openSellMenu(this.alice);
      this.alice.getOpenInventory().getTopInventory().addItem(new ItemStack(Material.DIAMOND, 2), new ItemStack(Material.DIAMOND_SWORD));
      this.alice.closeInventory();
      assertEquals(100.0 + 2 * this.shop.worthOf(new ItemStack(Material.DIAMOND)), this.store.balance(this.alice.getUniqueId()), 0.001);
      assertTrue(this.alice.getInventory().contains(Material.DIAMOND_SWORD));
   }

   private static int count(PlayerMock player, Material material) {
      int total = 0;
      for (ItemStack item : player.getInventory().getContents()) {
         if (item != null && item.getType() == material) {
            total += item.getAmount();
         }
      }
      return total;
   }

   /** If the money can't be paid (here: Alice is already at the balance limit), the items stay with the player. */
   @Test
   void failedPaymentKeepsTheItems() {
      this.plugin.getConfig().set("economy.max-balance", 100.0);
      this.alice.getInventory().setItem(3, new ItemStack(Material.DIAMOND, 4));
      this.shop.sellAll(this.alice);
      assertEquals(4, count(this.alice, Material.DIAMOND), "sell all");
      this.shop.sellMaterial(this.alice, Material.DIAMOND, 64);
      assertEquals(4, count(this.alice, Material.DIAMOND), "sell one kind");
      this.alice.getInventory().setHeldItemSlot(0);
      this.alice.getInventory().setItem(0, new ItemStack(Material.DIRT, 8));
      this.shop.sellHand(this.alice);
      assertEquals(8, count(this.alice, Material.DIRT), "sell hand");

      this.shop.openSellMenu(this.alice);
      this.alice.getOpenInventory().getTopInventory().addItem(new ItemStack(Material.DIAMOND, 2));
      this.alice.closeInventory();
      assertEquals(6, count(this.alice, Material.DIAMOND), "sell menu gives everything back");
      assertEquals(100.0, this.store.balance(this.alice.getUniqueId()), 0.001);
   }

   /** Items left in an open /sell menu are sold when the plugin shuts down, not lost. */
   @Test
   void openSellMenuIsSettledOnShutdown() {
      this.shop.openSellMenu(this.alice);
      this.alice.getOpenInventory().getTopInventory().addItem(new ItemStack(Material.DIAMOND, 2));
      ShopService.closeSellMenus();
      assertEquals(100.0 + 2 * this.shop.worthOf(new ItemStack(Material.DIAMOND)), this.store.balance(this.alice.getUniqueId()), 0.001);
   }

   /** The shipped shop.yml loads cleanly and can't be used to print money. */
   @Test
   void shippedPricesAreSafe() {
      java.util.List<String> warnings = new java.util.ArrayList<>();
      java.util.logging.Handler catcher = new java.util.logging.Handler() {
         @Override
         public void publish(java.util.logging.LogRecord record) {
            if (record.getLevel().intValue() >= java.util.logging.Level.WARNING.intValue()) {
               warnings.add(record.getMessage());
            }
         }

         @Override
         public void flush() {
         }

         @Override
         public void close() {
         }
      };
      this.plugin.getLogger().addHandler(catcher);
      this.shop.reload();
      this.plugin.getLogger().removeHandler(catcher);
      assertTrue(warnings.isEmpty(), "unknown materials or sell > buy: " + warnings);

      double kelp = this.shop.worthOf(new ItemStack(Material.KELP));
      for (ShopService.ShopItem item : this.shop.categories().get("farming").items()) {
         if (item.material() != Material.KELP && item.sell() >= 0) {
            assertTrue(kelp > item.sell() / item.amount(), "kelp should out-sell " + item.material());
         }
      }
      // one bone meal grows one kelp, so it must cost at least what one kelp sells for
      ShopService.ShopItem boneMeal = this.shop.categories().get("farming").items().stream()
         .filter(item -> item.material() == Material.BONE_MEAL).findFirst().orElseThrow();
      assertTrue(boneMeal.buy() / boneMeal.amount() >= kelp, "bone meal must cost at least one kelp");
      assertTrue(this.shop.worthOf(new ItemStack(Material.BONE)) >= 0 && this.shop.categories().get("mobs").items().stream()
         .noneMatch(item -> item.material() == Material.BONE && item.buyable()), "bones are sell-only");
   }

   private ShopService.ShopItem spawner(String mob) {
      return this.shop.categories().get("spawners").items().stream()
         .filter(item -> item.commands().get(0).endsWith(" " + mob + " 1")).findFirst().orElseThrow();
   }

   @Test
   void spawnerPurchaseRunsSmartSpawnerCommand() {
      List<String> ran = new java.util.ArrayList<>();
      MockBukkit.createMockPlugin("SmartSpawner");
      this.server.getCommandMap().register("smartspawner", new org.bukkit.command.Command("smartspawner") {
         @Override
         public boolean execute(org.bukkit.command.CommandSender sender, String label, String[] args) {
            ran.add(String.join(" ", args));
            return true;
         }
      });
      ShopService.ShopItem zombie = this.spawner("zombie");
      this.store.set(this.alice.getUniqueId(), 1_000_000);
      this.shop.buy(this.alice, zombie, 1);
      assertEquals(List.of("give Alice zombie 1"), ran);
      assertEquals(1_000_000 - zombie.buy(), this.store.balance(this.alice.getUniqueId()), 0.001);
      assertTrue(received(this.alice, "Zombie Spawner"));

      this.store.set(this.alice.getUniqueId(), 100);
      this.shop.buy(this.alice, zombie, 1);
      assertEquals(1, ran.size(), "can't afford it, so nothing runs");
      assertEquals(-1.0, this.shop.worthOf(new ItemStack(Material.SPAWNER)), "spawners can't be sold back");
   }

   @Test
   void noSmartSpawnerMeansNoCharge() {
      this.store.set(this.alice.getUniqueId(), 1_000_000);
      this.shop.buy(this.alice, this.spawner("zombie"), 1);
      assertEquals(1_000_000, this.store.balance(this.alice.getUniqueId()), 0.001);
      assertTrue(received(this.alice, "isn't installed"));
   }

   @Test
   void missingCommandRefunds() {
      MockBukkit.createMockPlugin("SmartSpawner"); // installed, but its command isn't registered
      this.store.set(this.alice.getUniqueId(), 1_000_000);
      this.shop.buy(this.alice, this.spawner("zombie"), 1);
      assertEquals(1_000_000, this.store.balance(this.alice.getUniqueId()), 0.001);
      assertTrue(received(this.alice, "refunded"));
   }
}
