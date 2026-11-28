package admingui.panel.suite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import java.util.Arrays;
import java.util.Objects;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class KitServiceTest extends TestServer {
   private SuiteData data;
   private KitService kits;
   private PlayerMock admin;
   private PlayerMock player;

   @BeforeEach
   void setUp() {
      this.data = new SuiteData(this.plugin);
      this.data.load();
      this.kits = new KitService(this.plugin, this.data);
      this.admin = this.server.addPlayer("Admin");
      this.admin.setOp(true);
      this.player = this.server.addPlayer("Player");
   }

   private static long count(PlayerMock player, Material material) {
      return Arrays.stream(player.getInventory().getContents()).filter(Objects::nonNull).filter(item -> item.getType() == material).mapToInt(ItemStack::getAmount).sum();
   }

   @Test
   void armorIsGivenOnce() {
      this.admin.getInventory().addItem(new ItemStack(Material.BREAD, 16));
      this.admin.getInventory().setHelmet(new ItemStack(Material.IRON_HELMET));
      this.kits.create(this.admin, "starter", 60);

      this.kits.claim(this.player, "starter");
      assertEquals(16, count(this.player, Material.BREAD));
      assertEquals(Material.IRON_HELMET, this.player.getInventory().getHelmet().getType());
      assertEquals(1, count(this.player, Material.IRON_HELMET), "helmet once, not also as an extra item");
   }

   @Test
   void oldWholeInventoryKitsStillWork() {
      // Kits saved by older versions stored all 41 slots (storage + armor + offhand) in "items".
      ItemStack[] old = new ItemStack[41];
      old[0] = new ItemStack(Material.STONE_SWORD);
      old[39] = new ItemStack(Material.LEATHER_HELMET);
      this.data.saveKit("legacy", old, new ItemStack[4], 0);
      this.kits.claim(this.player, "legacy");
      assertEquals(Material.LEATHER_HELMET, this.player.getInventory().getHelmet().getType());
      assertEquals(1, count(this.player, Material.LEATHER_HELMET));
      assertEquals(1, count(this.player, Material.STONE_SWORD));
   }

   @Test
   void cooldownAndPermission() {
      this.admin.getInventory().addItem(new ItemStack(Material.DIAMOND));
      this.kits.create(this.admin, "vip", 3600, "group.vip");
      this.kits.claim(this.player, "vip");
      assertEquals(0, count(this.player, Material.DIAMOND), "locked without permission");

      this.player.addAttachment(this.plugin, "group.vip", true);
      this.kits.claim(this.player, "vip");
      this.kits.claim(this.player, "vip");
      assertEquals(1, count(this.player, Material.DIAMOND), "second claim blocked by cooldown");
   }

   @Test
   void onlyAdminsCanDelete() {
      this.kits.create(this.admin, "starter", 0);
      this.kits.delete(this.player, "starter");
      assertTrue(this.data.hasKit("starter"));
      this.kits.delete(this.admin, "starter");
      assertFalse(this.data.hasKit("starter"));
   }
}
