package admingui.panel.tpa;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.admin.AdminMenu;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Loads the whole plugin the way a server does and runs /panel. */
class PanelCommandTest {
   private ServerMock server;
   private PlayerMock admin;
   private org.bukkit.plugin.java.JavaPlugin plugin;

   @BeforeEach
   void start() {
      this.server = MockBukkit.mock();
      this.plugin = MockBukkit.load(TpaMain.class);
      // the test server doesn't implement fly/walk speed, which the panel shows
      this.admin = new PlayerMock(this.server, "Admin") {
         @Override
         public float getFlySpeed() {
            return 0.1F;
         }

         @Override
         public float getWalkSpeed() {
            return 0.2F;
         }
      };
      this.server.addPlayer(this.admin);
      this.admin.setOp(true);
      this.server.getScheduler().performTicks(60);
   }

   @AfterEach
   void stop() {
      MockBukkit.unmock();
   }

   @Test
   void panelOpens() {
      for (String label : new String[]{"panel", "admintools", "adminpanel", "at"}) {
         this.admin.closeInventory();
         assertDoesNotThrow(() -> this.admin.performCommand(label));
         assertInstanceOf(AdminMenu.class, this.admin.getOpenInventory().getTopInventory().getHolder(), "/" + label);
      }
   }

   @Test
   void brokenPanelGivesAMessageInsteadOfLooping() {
      // a player the panel can't be built for (walk speed throws), like an error on a real server
      PlayerMock broken = new PlayerMock(this.server, "Broken") {
         @Override
         public float getWalkSpeed() {
            throw new UnsupportedOperationException("broken on purpose");
         }
      };
      this.server.addPlayer(broken);
      broken.setOp(true);
      assertDoesNotThrow(() -> broken.performCommand("panel"));
      String message = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(broken.nextComponentMessage());
      assertTrue(message.contains("couldn't open"), message);
   }

   @Test
   void everyButtonHasItsOwnSlot() {
      this.admin.performCommand("panel");
      org.bukkit.inventory.Inventory panel = this.admin.getOpenInventory().getTopInventory();
      java.util.Map<Integer, org.bukkit.Material> expected = new java.util.LinkedHashMap<>();
      // the panel's own extras buttons
      expected.put(AdminMenu.SLOT_RANKS, org.bukkit.Material.GOLDEN_HELMET);
      expected.put(AdminMenu.SLOT_NAME_COLOR, org.bukkit.Material.NAME_TAG);
      expected.put(AdminMenu.SLOT_KITS, org.bukkit.Material.CHEST);
      expected.put(AdminMenu.SLOT_RTP, org.bukkit.Material.ENDER_PEARL);
      expected.put(AdminMenu.SLOT_LOBBY, org.bukkit.Material.COMPASS);
      expected.put(AdminMenu.SLOT_AUTH, org.bukkit.Material.IRON_DOOR);
      // a few tools
      expected.put(10, org.bukkit.Material.PLAYER_HEAD);
      expected.put(12, org.bukkit.Material.COMMAND_BLOCK);
      expected.put(28, org.bukkit.Material.CRAFTING_TABLE);
      expected.put(16, org.bukkit.Material.TRIPWIRE_HOOK);
      expected.put(29, org.bukkit.Material.ENDER_CHEST);
      expected.put(9, org.bukkit.Material.LIGHT_BLUE_STAINED_GLASS_PANE);
      expected.put(43, org.bukkit.Material.LODESTONE);
      expected.forEach((slot, material) -> org.junit.jupiter.api.Assertions.assertEquals(material, panel.getItem(slot).getType(), "slot " + slot));

      // no two buttons share a slot: header + 22 tools (crates and server features included) + 6 extras + close are all on screen
      long buttons = java.util.stream.IntStream.range(0, panel.getSize())
         .filter(slot -> panel.getItem(slot) != null && !panel.getItem(slot).getType().name().endsWith("STAINED_GLASS_PANE"))
         .count();
      org.junit.jupiter.api.Assertions.assertEquals(30, buttons);
   }

   @Test
   void regularPlayersOnlySeeWhatTheyMayUse() {
      PlayerMock helper = new PlayerMock(this.server, "Helper") {
         @Override
         public float getFlySpeed() {
            return 0.1F;
         }

         @Override
         public float getWalkSpeed() {
            return 0.2F;
         }
      };
      this.server.addPlayer(helper);
      helper.addAttachment(this.server.getPluginManager().getPlugins()[0], "adminpanel.panel", true);
      helper.addAttachment(this.server.getPluginManager().getPlugins()[0], "adminpanel.tools.heal", true);
      // staff log in before using the panel; a bypass stands in for that here
      helper.addAttachment(this.server.getPluginManager().getPlugins()[0], "adminpanel.auth.bypass", true);
      helper.performCommand("panel");
      org.bukkit.inventory.Inventory panel = helper.getOpenInventory().getTopInventory();
      org.junit.jupiter.api.Assertions.assertEquals(org.bukkit.Material.GOLDEN_APPLE, panel.getItem(21).getType(), "heal is there");
      org.junit.jupiter.api.Assertions.assertEquals(org.bukkit.Material.GRAY_STAINED_GLASS_PANE, panel.getItem(12).getType(), "server tools are hidden");
   }

   @Test
   void toggleButtonsRedrawWhereTheyAre() {
      this.plugin.getConfig().set("staff-mode-only.enabled", false); // this test is about the button, not the lock
      this.admin.performCommand("panel");
      org.bukkit.inventory.Inventory panel = this.admin.getOpenInventory().getTopInventory();
      org.bukkit.inventory.ItemStack before = panel.getItem(19).clone();
      this.admin.simulateInventoryClick(this.admin.getOpenInventory(), org.bukkit.event.inventory.ClickType.LEFT, 19);
      assertTrue(this.admin.getAllowFlight(), "fly turned on");
      org.junit.jupiter.api.Assertions.assertNotEquals(before, panel.getItem(19), "fly button redrawn in its own slot");
      org.junit.jupiter.api.Assertions.assertEquals(org.bukkit.Material.GRAY_STAINED_GLASS_PANE, panel.getItem(3).getType(), "divider untouched");
   }

   @Test
   void panelMessagesWithoutPlaceholdersArrive() {
      // e.g. "Healed" and "No permission": these went through a method that called itself forever
      this.admin.performCommand("panel");
      while (this.admin.nextMessage() != null) {
      }
      assertDoesNotThrow(() -> this.admin.simulateInventoryClick(this.admin.getOpenInventory(), org.bukkit.event.inventory.ClickType.LEFT, 21));
      String message = this.admin.nextMessage();
      org.junit.jupiter.api.Assertions.assertNotNull(message, "the heal message was sent");
      assertDoesNotThrow(() -> admingui.panel.text.Messages.send(this.admin, "no-permission"));
      org.junit.jupiter.api.Assertions.assertNotNull(this.admin.nextMessage(), "the no-permission message was sent");
   }

   /** Creative and advantage commands and panel buttons only work in staff mode, even for ops. */
   @Test
   void advantageCommandsOnlyWorkInStaffMode() {
      this.admin.performCommand("panel");
      this.admin.simulateInventoryClick(this.admin.getOpenInventory(), org.bukkit.event.inventory.ClickType.LEFT, 19);
      org.junit.jupiter.api.Assertions.assertFalse(this.admin.getAllowFlight(), "fly button locked outside staff mode");

      String[] locked = {"give Admin diamond 64", "minecraft:enchant @s sharpness", "execute as @s run give @s diamond",
         "gamemode creative", "gm c", "heal", "eco give Admin 100", "crate give Admin vote 5"};
      for (String line : locked) {
         assertTrue(admingui.panel.suite.StaffModeLock.blocksCommand(this.admin, line), line);
      }
      String[] open = {"gamemode survival", "gm s", "eco take Admin 1", "home", "spawn", "panel", "staffmode"};
      for (String line : open) {
         org.junit.jupiter.api.Assertions.assertFalse(admingui.panel.suite.StaffModeLock.blocksCommand(this.admin, line), line);
      }

      admingui.panel.suite.SuiteBootstrap.staff().toggleStaffMode(this.admin);
      for (String line : locked) {
         org.junit.jupiter.api.Assertions.assertFalse(admingui.panel.suite.StaffModeLock.blocksCommand(this.admin, line), "in staff mode: " + line);
      }
   }
}
