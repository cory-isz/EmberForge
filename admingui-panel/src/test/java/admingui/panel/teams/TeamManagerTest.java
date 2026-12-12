package admingui.panel.teams;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import admingui.panel.extras.AsyncYamlSaver;
import org.bukkit.Material;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class TeamManagerTest extends TestServer {
   private TeamManager teams;
   private PlayerMock owner;
   private PlayerMock alice;
   private PlayerMock bob;

   @BeforeEach
   void setUp() {
      this.teams = new TeamManager(this.plugin);
      this.teams.load();
      this.server.getPluginManager().registerEvents(new TeamListener(this.teams), this.plugin);
      this.owner = this.server.addPlayer("Owner");
      this.alice = this.server.addPlayer("Alice");
      this.bob = this.server.addPlayer("Bob");
   }

   private Team teamWithMembers() {
      this.teams.create(this.owner, "Wolves", "WLF");
      this.teams.invite(this.owner, this.alice);
      this.teams.accept(this.alice, null);
      this.teams.invite(this.owner, this.bob);
      this.teams.accept(this.bob, "Wolves");
      messages(this.owner);
      messages(this.alice);
      messages(this.bob);
      return this.teams.teamOf(this.owner.getUniqueId());
   }

   @Test
   void createsTeamWithOwner() {
      this.teams.create(this.owner, "Wolves", null);
      Team team = this.teams.teamOf(this.owner.getUniqueId());
      assertNotNull(team, () -> String.valueOf(messages(this.owner)));
      assertEquals("Wolves", team.name());
      assertEquals("WOLVE", team.tag(), "tag defaults to the first letters of the name");
      assertEquals(TeamRole.OWNER, team.role(this.owner.getUniqueId()));
      assertTrue(received(this.owner, "Wolves"));
   }

   @Test
   void rejectsBadNames() {
      this.teams.create(this.owner, "ab", null);
      assertNull(this.teams.teamOf(this.owner.getUniqueId()), "too short");
      this.teams.create(this.owner, "bad name!", null);
      assertNull(this.teams.teamOf(this.owner.getUniqueId()), "bad characters");
      this.teams.create(this.owner, "TheAdmins", null);
      assertNull(this.teams.teamOf(this.owner.getUniqueId()), "blocked word");

      this.teams.create(this.owner, "Wolves", "WLF");
      this.teams.create(this.alice, "wolves", "ABC");
      assertNull(this.teams.teamOf(this.alice.getUniqueId()), "name taken, case-insensitive");
      this.teams.create(this.alice, "Bears", "wlf");
      assertNull(this.teams.teamOf(this.alice.getUniqueId()), "tag taken, case-insensitive");
   }

   @Test
   void inviteAndAcceptJoinsAsRecruit() {
      this.teams.create(this.owner, "Wolves", "WLF");
      this.teams.invite(this.owner, this.alice);
      assertTrue(received(this.alice, "invited you to Wolves"));
      this.teams.accept(this.alice, null);
      Team team = this.teams.teamOf(this.alice.getUniqueId());
      assertNotNull(team);
      assertEquals(TeamRole.RECRUIT, team.role(this.alice.getUniqueId()));
   }

   @Test
   void cannotJoinWithoutInviteUnlessOpen() {
      this.teams.create(this.owner, "Wolves", "WLF");
      this.teams.joinOpen(this.alice, "Wolves");
      assertNull(this.teams.teamOf(this.alice.getUniqueId()));
      this.teams.toggleOpen(this.owner);
      this.teams.joinOpen(this.alice, "Wolves");
      assertNotNull(this.teams.teamOf(this.alice.getUniqueId()));
   }

   @Test
   void teamSizeLimit() {
      this.plugin.getConfig().set("teams.max-members", 2);
      this.teams.create(this.owner, "Wolves", "WLF");
      this.teams.invite(this.owner, this.alice);
      this.teams.accept(this.alice, null);
      this.teams.invite(this.owner, this.bob);
      assertNull(this.teams.teamOf(this.bob.getUniqueId()));
      assertTrue(received(this.owner, "full"));
   }

   @Test
   void rolesLimitWhoCanKickAndPromote() {
      Team team = this.teamWithMembers();
      // recruits can't kick
      this.teams.kick(this.alice, "Bob");
      assertSame(team, this.teams.teamOf(this.bob.getUniqueId()));

      // owner promotes alice to mod; mods can kick recruits
      this.teams.promote(this.owner, "Alice", true);
      this.teams.promote(this.owner, "Alice", true);
      assertEquals(TeamRole.MOD, team.role(this.alice.getUniqueId()));
      // a mod can't promote someone to mod (their own level)
      this.teams.promote(this.alice, "Bob", true);
      assertEquals(TeamRole.RECRUIT, team.role(this.bob.getUniqueId()), "mods lack PROMOTE by default");
      this.teams.kick(this.alice, "Bob");
      assertNull(this.teams.teamOf(this.bob.getUniqueId()));

      // nobody can kick the owner
      this.teams.kick(this.alice, "Owner");
      assertSame(team, this.teams.teamOf(this.owner.getUniqueId()));
   }

   @Test
   void adminCannotPromoteToAdmin() {
      Team team = this.teamWithMembers();
      this.teams.promote(this.owner, "Alice", true);
      this.teams.promote(this.owner, "Alice", true);
      this.teams.promote(this.owner, "Alice", true);
      assertEquals(TeamRole.ADMIN, team.role(this.alice.getUniqueId()));
      this.teams.promote(this.owner, "Alice", true);
      assertEquals(TeamRole.ADMIN, team.role(this.alice.getUniqueId()), "only one owner; promote stops at admin");

      this.teams.promote(this.alice, "Bob", true);
      this.teams.promote(this.alice, "Bob", true);
      assertEquals(TeamRole.MOD, team.role(this.bob.getUniqueId()));
      this.teams.promote(this.alice, "Bob", true);
      assertEquals(TeamRole.MOD, team.role(this.bob.getUniqueId()), "an admin can't make another admin");
   }

   @Test
   void ownerMustTransferBeforeLeaving() {
      Team team = this.teamWithMembers();
      this.teams.leave(this.owner);
      assertSame(team, this.teams.teamOf(this.owner.getUniqueId()));
      this.teams.transfer(this.owner, "Alice");
      assertEquals(TeamRole.OWNER, team.role(this.alice.getUniqueId()));
      assertEquals(TeamRole.ADMIN, team.role(this.owner.getUniqueId()));
      this.teams.leave(this.owner);
      assertNull(this.teams.teamOf(this.owner.getUniqueId()));
   }

   @Test
   void permissionTogglesRespectRank() {
      Team team = this.teamWithMembers();
      assertFalse(team.can(this.alice.getUniqueId(), TeamPermission.CHEST), "recruits can't use the chest by default");
      this.teams.togglePermission(this.owner, TeamRole.RECRUIT, TeamPermission.CHEST);
      assertTrue(team.can(this.alice.getUniqueId(), TeamPermission.CHEST));

      // an admin can't hand out SETTINGS to admins (own role)
      this.teams.promote(this.owner, "Bob", true);
      this.teams.promote(this.owner, "Bob", true);
      this.teams.promote(this.owner, "Bob", true);
      boolean before = team.permissions(TeamRole.ADMIN).contains(TeamPermission.SETTINGS);
      this.teams.togglePermission(this.bob, TeamRole.ADMIN, TeamPermission.SETTINGS);
      assertEquals(before, team.permissions(TeamRole.ADMIN).contains(TeamPermission.SETTINGS));
   }

   /** Fires a real melee damage event (the test server's damage() skips events) and says whether it went through. */
   @SuppressWarnings({"deprecation", "removal"})
   private boolean hit(PlayerMock attacker, PlayerMock victim) {
      EntityDamageByEntityEvent event = new EntityDamageByEntityEvent(attacker, victim, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 4.0);
      this.server.getPluginManager().callEvent(event);
      return !event.isCancelled();
   }

   @Test
   void friendlyFireBlockedUnlessEnabled() {
      this.teamWithMembers();
      assertFalse(this.hit(this.alice, this.bob), "teammates can't hurt each other");
      PlayerMock outsider = this.server.addPlayer("Outsider");
      assertTrue(this.hit(outsider, this.bob), "people outside the team still can");
      this.teams.toggleFriendlyFire(this.owner);
      assertTrue(this.hit(this.alice, this.bob), "friendly fire on");
   }

   @Test
   void alliesCantHurtEachOther() {
      this.teams.create(this.owner, "Wolves", "WLF");
      this.teams.create(this.alice, "Bears", "BRS");
      this.teams.ally(this.owner, "Bears");
      assertFalse(this.teams.allied(this.teams.byName("Wolves"), this.teams.byName("Bears")), "needs the other side to accept");
      this.teams.ally(this.alice, "Wolves");
      assertTrue(this.teams.allied(this.teams.byName("Wolves"), this.teams.byName("Bears")));

      assertFalse(this.hit(this.owner, this.alice), "allies can't hurt each other");

      this.teams.neutral(this.owner, "Bears");
      assertFalse(this.teams.allied(this.teams.byName("Bears"), this.teams.byName("Wolves")), "ending an alliance ends it for both");
   }

   @Test
   void chestIsSharedAndSurvivesUpgradeAndReload() {
      Team team = this.teamWithMembers();
      this.teams.openChest(this.owner);
      this.owner.getOpenInventory().getTopInventory().setItem(0, new ItemStack(Material.DIAMOND, 5));
      this.teams.togglePermission(this.owner, TeamRole.RECRUIT, TeamPermission.CHEST);
      this.teams.openChest(this.alice);
      assertSame(this.owner.getOpenInventory().getTopInventory(), this.alice.getOpenInventory().getTopInventory(), "one shared inventory, no duping");

      int rowsBefore = this.teams.chestRows(team);
      this.teams.unlockUpgrade(this.owner, TeamUpgrade.CHEST);
      assertEquals(rowsBefore + 1, this.teams.chestRows(team));
      assertEquals(5, team.chest.getItem(0).getAmount(), "items kept when the chest grows");
      // (The test server can't read its own fake items back from YAML, so chest items aren't checked after reload.)
      team.chest.clear();

      this.teams.save();
      this.tick(1);
      AsyncYamlSaver.flushAll();
      TeamManager reloaded = new TeamManager(this.plugin);
      reloaded.load();
      Team loaded = reloaded.byName("Wolves");
      assertNotNull(loaded);
      assertEquals(3, loaded.members().size());
      assertEquals(TeamRole.OWNER, loaded.role(this.owner.getUniqueId()));
      assertEquals(1, loaded.upgrade(TeamUpgrade.CHEST));
      assertTrue(loaded.permissions(TeamRole.RECRUIT).contains(TeamPermission.CHEST));
      assertEquals(this.teams.chestRows(team) * 9, loaded.chest.getSize());
   }

   @Test
   void upgradeUnlocksFreeAtTeamLevel() {
      Team team = this.teamWithMembers();
      this.teams.unlockUpgrade(this.owner, TeamUpgrade.MEMBERS);
      assertEquals(0, team.upgrade(TeamUpgrade.MEMBERS), "members level 1 needs team level 2");
      this.teams.addXp(team, this.teams.xpForLevel(1));
      assertEquals(2, this.teams.level(team));
      assertTrue(received(this.alice, "LEVEL UP"));
      this.teams.unlockUpgrade(this.alice, TeamUpgrade.MEMBERS);
      assertEquals(0, team.upgrade(TeamUpgrade.MEMBERS), "recruits can't unlock upgrades");
      this.teams.unlockUpgrade(this.owner, TeamUpgrade.MEMBERS);
      assertEquals(1, team.upgrade(TeamUpgrade.MEMBERS));
      assertEquals(10, this.teams.maxMembers(team));
      this.teams.unlockUpgrade(this.owner, TeamUpgrade.MEMBERS);
      assertEquals(1, team.upgrade(TeamUpgrade.MEMBERS), "members level 2 needs team level 5");
   }

   @Test
   void disbandGivesChestItemsBack() {
      Team team = this.teamWithMembers();
      team.chest.setItem(3, new ItemStack(Material.GOLD_INGOT, 12));
      this.teams.disband(this.owner);
      assertNull(this.teams.byName("Wolves"));
      assertNull(this.teams.teamOf(this.alice.getUniqueId()));
      assertTrue(this.owner.getInventory().contains(Material.GOLD_INGOT, 12));
   }

   @Test
   void inviteButtonRunsRealCommand() {
      this.teams.create(this.owner, "Wolves", "WLF");
      messages(this.alice);
      this.teams.invite(this.owner, this.alice);
      net.kyori.adventure.text.Component message = this.alice.nextComponentMessage();
      String json = net.kyori.adventure.text.serializer.gson.GsonComponentSerializer.gson().serialize(message);
      assertTrue(json.contains("/team accept Wolves"), json);
   }
}
