package admingui.panel.extras;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Rank rules from config.yml, without LuckPerms installed (ranks are stored in AdminGUIPanel only). */
class RankManagerTest extends TestServer {
   private RankManager ranks;
   private DataStore data;
   private PlayerMock staff;
   private PlayerMock target;

   @BeforeEach
   void setUp() {
      CombinedPlugin.bind(this.plugin);
      this.data = new DataStore(this.plugin);
      this.data.load();
      this.ranks = new RankManager(CombinedPlugin.getExtras(), this.data);
      CombinedPlugin.getExtras().wire(null, null, this.ranks, this.data, null, null);
      this.staff = this.server.addPlayer("Staff");
      this.target = this.server.addPlayer("Target");
      this.staff.addAttachment(this.plugin, "adminpanel.ranks", true);
      this.data.setRank(this.staff.getUniqueId(), "admin");
      this.data.setRank(this.target.getUniqueId(), "vip");
   }

   private boolean assign(org.bukkit.command.CommandSender editor, PlayerMock who, String rank) {
      List<Boolean> result = new ArrayList<>();
      this.ranks.assign(editor, who.getUniqueId(), who.getName(), rank, result::add);
      return result.equals(List.of(true));
   }

   @Test
   void hierarchyAndDisplayComeFromConfig() {
      YamlConfiguration shipped = YamlConfiguration.loadConfiguration(new java.io.File("src/main/resources/config.yml"));
      assertEquals(shipped.getStringList("ranks.hierarchy"), this.ranks.hierarchy(), "same ranks, same order");
      for (String rank : this.ranks.hierarchy()) {
         assertEquals(shipped.getString("ranks.display." + rank), this.ranks.displayRaw(rank), rank + " display (glyph included)");
      }
      assertTrue(this.ranks.position("owner") < this.ranks.position("admin"), "order comes from the list, not the alphabet");
      assertTrue(this.ranks.position("vip") < this.ranks.position("member"));

      this.plugin.getConfig().set("ranks.hierarchy", List.of("king", "peasant"));
      this.plugin.getConfig().set("ranks.display.king", "&6[KING]");
      assertEquals(List.of("king", "peasant"), this.ranks.hierarchy(), "no built-in rank list");
      assertEquals("&6[KING]", this.ranks.displayRaw("king"));
   }

   @Test
   void staffCanOnlyGiveRanksBelowTheirOwn() {
      assertNull(this.ranks.denyReason(this.staff, this.target.getUniqueId(), "vip", "moderator"));
      assertEquals("ranks.too-high", this.ranks.denyReason(this.staff, this.target.getUniqueId(), "vip", "admin"), "not their own rank");
      assertEquals("ranks.too-high", this.ranks.denyReason(this.staff, this.target.getUniqueId(), "vip", "owner"));
      assertEquals("ranks.too-high", this.ranks.denyReason(this.staff, this.target.getUniqueId(), "owner", "vip"), "can't demote someone above them");
      assertEquals("ranks.self", this.ranks.denyReason(this.staff, this.staff.getUniqueId(), "admin", "helper"));
      assertEquals("ranks.unknown-rank", this.ranks.denyReason(this.staff, this.target.getUniqueId(), "vip", "emperor"));

      PlayerMock nobody = this.server.addPlayer("Nobody");
      assertEquals("no-permission", this.ranks.denyReason(nobody, this.target.getUniqueId(), "vip", "member"));

      this.staff.setOp(true);
      assertNull(this.ranks.denyReason(this.staff, this.target.getUniqueId(), "vip", "owner"), "OP can give any rank");
      assertNull(this.ranks.denyReason(this.staff, this.staff.getUniqueId(), "admin", "owner"), "OP can change their own rank");
      assertNull(this.ranks.denyReason(this.server.getConsoleSender(), this.target.getUniqueId(), "vip", "owner"), "console can");

      this.plugin.getConfig().set("ranks.enabled", false);
      assertEquals("ranks.disabled", this.ranks.denyReason(this.server.getConsoleSender(), this.target.getUniqueId(), "vip", "owner"));
   }

   @Test
   void assignChecksEveryTime() {
      assertTrue(this.assign(this.staff, this.target, "moderator"));
      assertEquals("moderator", this.ranks.getRank(this.target.getUniqueId()));
      assertTrue(received(this.staff, "Target"));
      assertTrue(received(this.target, "Your rank is now"));

      assertFalse(this.assign(this.staff, this.target, "owner"), "too high");
      assertEquals("moderator", this.ranks.getRank(this.target.getUniqueId()), "unchanged");
      assertFalse(this.assign(this.staff, this.staff, "helper"), "own rank");
      assertEquals("admin", this.ranks.getRank(this.staff.getUniqueId()));
   }

   @Test
   void operatorsCanChangeTheirOwnRank() {
      assertFalse(this.assign(this.staff, this.staff, "helper"), "not as plain staff");
      this.staff.setOp(true);
      assertTrue(this.assign(this.staff, this.staff, "owner"));
      assertEquals("owner", this.ranks.getRank(this.staff.getUniqueId()));
   }

   @Test
   void offlinePlayersCanBeRanked() {
      java.util.UUID offline = java.util.UUID.randomUUID();
      List<Boolean> result = new ArrayList<>();
      this.ranks.assign(this.server.getConsoleSender(), offline, "Away", "vip", result::add);
      assertEquals(List.of(true), result);
      assertEquals("vip", this.ranks.getRank(offline));
   }

   @Test
   void guiShowsEveryRankAndChangesIt() {
      admingui.panel.gui.MenuListener.register(this.plugin);
      RankGui.openRanks(this.staff, this.target, CombinedPlugin.getExtras());
      org.bukkit.inventory.Inventory menu = this.staff.getOpenInventory().getTopInventory();
      List<String> hierarchy = this.ranks.hierarchy();
      for (int slot = 0; slot < hierarchy.size(); slot++) {
         String shown = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection()
            .serialize(menu.getItem(slot).getItemMeta().displayName());
         assertTrue(shown.contains(this.ranks.display(hierarchy.get(slot)).replaceAll("§.", "").trim().replaceAll("^.*\\[", "[")),
            "slot " + slot + " shows " + hierarchy.get(slot) + ": " + shown);
      }
      int moderator = hierarchy.indexOf("moderator");
      this.staff.simulateInventoryClick(this.staff.getOpenInventory(), org.bukkit.event.inventory.ClickType.LEFT, moderator);
      assertEquals("moderator", this.ranks.getRank(this.target.getUniqueId()));
      assertTrue(menu.getItem(moderator).getItemMeta().hasEnchantmentGlintOverride() || menu.getItem(moderator).getItemMeta().hasEnchants(),
         "the menu redraws with moderator marked as current");

      int owner = hierarchy.indexOf("owner");
      this.staff.simulateInventoryClick(this.staff.getOpenInventory(), org.bukkit.event.inventory.ClickType.LEFT, owner);
      assertEquals("moderator", this.ranks.getRank(this.target.getUniqueId()), "owner is above the staff member, so nothing changes");
   }
}
