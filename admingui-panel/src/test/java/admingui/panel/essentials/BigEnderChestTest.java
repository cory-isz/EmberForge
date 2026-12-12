package admingui.panel.essentials;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import admingui.panel.TestServer;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class BigEnderChestTest extends TestServer {
   private BigEnderChest chest;
   private PlayerMock owner;

   @BeforeEach
   void setUp() {
      Features.init(this.plugin);
      this.chest = new BigEnderChest(this.plugin);
      this.server.getPluginManager().registerEvents(this.chest, this.plugin);
      this.owner = this.server.addPlayer("Owner");
   }

   private Inventory top(PlayerMock player) {
      return player.getOpenInventory().getTopInventory();
   }

   private int count(Inventory inventory, Material material) {
      int total = 0;
      for (ItemStack item : inventory.getContents()) {
         if (item != null && item.getType() == material) {
            total += item.getAmount();
         }
      }
      return total;
   }

   @Test
   void existingItemsShowInTheFirstThreeRows() {
      this.owner.getEnderChest().setItem(0, new ItemStack(Material.DIAMOND, 10));
      this.owner.getEnderChest().setItem(26, new ItemStack(Material.EMERALD, 5));
      this.chest.open(this.owner, this.owner);
      Inventory big = this.top(this.owner);
      assertEquals(54, big.getSize());
      assertInstanceOf(BigEnderChest.Holder.class, big.getHolder());
      assertEquals(10, big.getItem(0).getAmount());
      assertEquals(Material.EMERALD, big.getItem(26).getType());
   }

   @Test
   void closingSavesBothHalvesWithoutDuplicates() {
      this.owner.getEnderChest().setItem(0, new ItemStack(Material.DIAMOND, 10));
      this.chest.open(this.owner, this.owner);
      Inventory big = this.top(this.owner);
      big.setItem(0, null); // move the diamonds to the extra rows
      big.setItem(40, new ItemStack(Material.DIAMOND, 10));
      big.setItem(5, new ItemStack(Material.GOLD_INGOT, 3));
      this.owner.closeInventory();
      assertNull(this.chest.openCopy(this.owner.getUniqueId()));
      assertEquals(0, this.count(this.owner.getEnderChest(), Material.DIAMOND), "diamonds left the vanilla rows");
      assertEquals(3, this.count(this.owner.getEnderChest(), Material.GOLD_INGOT));
      assertEquals(10, this.chest.loadExtra(this.owner.getUniqueId())[40 - 27].getAmount(), "diamonds saved in row 5");

      this.chest.open(this.owner, this.owner);
      Inventory again = this.top(this.owner);
      assertEquals(10, this.count(again, Material.DIAMOND), "reopening shows them exactly once");
      assertEquals(3, this.count(again, Material.GOLD_INGOT));
   }

   @Test
   void staffAndOwnerShareOneCopy() {
      PlayerMock staff = this.server.addPlayer("Staff");
      this.chest.open(this.owner, this.owner);
      this.chest.open(staff, this.owner);
      assertSame(this.top(this.owner), this.top(staff), "same inventory, so nothing can be duplicated between copies");
      this.top(staff).setItem(30, new ItemStack(Material.IRON_INGOT, 4));
      staff.closeInventory();
      assertNotNull(this.chest.openCopy(this.owner.getUniqueId()), "still open for the owner");
      this.owner.closeInventory();
      assertEquals(4, this.chest.loadExtra(this.owner.getUniqueId())[3].getAmount());
   }

   @Test
   void quittingWhileOpenSaves() {
      this.chest.open(this.owner, this.owner);
      this.top(this.owner).setItem(2, new ItemStack(Material.BREAD, 7));
      this.top(this.owner).setItem(50, new ItemStack(Material.APPLE, 2));
      this.server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerQuitEvent(this.owner, (net.kyori.adventure.text.Component)null,
         org.bukkit.event.player.PlayerQuitEvent.QuitReason.DISCONNECTED));
      assertNull(this.chest.openCopy(this.owner.getUniqueId()));
      assertEquals(7, this.owner.getEnderChest().getItem(2).getAmount());
      assertEquals(2, this.chest.loadExtra(this.owner.getUniqueId())[50 - 27].getAmount());
   }

   @Test
   void serverStopSaves() {
      this.chest.open(this.owner, this.owner);
      this.top(this.owner).setItem(1, new ItemStack(Material.COAL, 9));
      this.top(this.owner).setItem(53, new ItemStack(Material.TNT, 1));
      this.chest.shutdown();
      assertNull(this.chest.openCopy(this.owner.getUniqueId()));
      assertEquals(9, this.owner.getEnderChest().getItem(1).getAmount());
      assertEquals(Material.TNT, this.chest.loadExtra(this.owner.getUniqueId())[26].getType());
   }

   @Test
   void openingTheVanillaChestOpensTheBigOne() {
      this.owner.openInventory(this.owner.getEnderChest());
      this.server.getScheduler().performOneTick();
      assertEquals(54, this.top(this.owner).getSize());
   }

   @Test
   void turnedOffLeavesTheVanillaChestAlone() {
      Features.set(Features.Module.ENDERCHEST, false);
      this.owner.openInventory(this.owner.getEnderChest());
      this.server.getScheduler().performOneTick();
      assertEquals(27, this.top(this.owner).getSize());
   }
}
