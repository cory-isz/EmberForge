package admingui.panel.extras;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import admingui.panel.admin.Tools;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** /authadmin (console and staff password tools) and the adminpanel.tools.* permission names. */
class AuthAdminTest extends TestServer {
   private AuthManager auth;
   private DataStore data;
   private PlayerMock player;

   @BeforeEach
   void setUp() {
      CombinedPlugin.bind(this.plugin);
      this.data = new DataStore(this.plugin);
      this.data.load();
      this.auth = new AuthManager(CombinedPlugin.getExtras(), this.data);
      this.player = this.server.addPlayer("Newbie");
      this.data.setPasswordHash("Newbie", PasswordHasher.hash("secret123"));
   }

   @Test
   void consoleCanForceLogin() {
      assertFalse(this.auth.isAuthenticated(this.player), "starts logged out");
      this.auth.handleAdmin(this.server.getConsoleSender(), new String[]{"forcelogin", "Newbie"});
      assertTrue(this.auth.isAuthenticated(this.player));
      assertTrue(received(this.player, "logged you in"));
   }

   @Test
   void resetPasswordMakesThemRegisterAgain() {
      this.auth.handleAdmin(this.server.getConsoleSender(), new String[]{"forcelogin", "Newbie"});
      this.auth.handleAdmin(this.server.getConsoleSender(), new String[]{"resetpassword", "Newbie"});
      assertFalse(this.data.hasPassword("Newbie"), "password gone");
      assertFalse(this.auth.isAuthenticated(this.player), "logged out until they register a new one");
      assertTrue(received(this.player, "/register"));
   }

   @Test
   void onlyStaffWithPermission() {
      PlayerMock other = this.server.addPlayer("Random");
      this.auth.handleAdmin(other, new String[]{"forcelogin", "Newbie"});
      assertFalse(this.auth.isAuthenticated(this.player));
      assertTrue(received(other, "No permission"));

      other.addAttachment(this.plugin, "adminpanel.auth.admin", true);
      this.auth.handleAdmin(other, new String[]{"forcelogin", "Newbie"});
      assertTrue(this.auth.isAuthenticated(this.player));
   }

   @Test
   void toolPermissions() {
      PlayerMock staff = this.server.addPlayer("Staff");
      assertFalse(Tools.can(staff, "heal"));
      staff.addAttachment(this.plugin, "adminpanel.tools.heal", true);
      assertTrue(Tools.can(staff, "heal"), "single tool");
      assertFalse(Tools.can(staff, "ban"), "only that tool");

      PlayerMock boss = this.server.addPlayer("Boss");
      boss.addAttachment(this.plugin, "adminpanel.tools.*", true);
      assertTrue(Tools.can(boss, "ban"), "adminpanel.tools.* covers everything");
      assertFalse(Tools.can(this.player, "heal"), "regular players get nothing");
   }
}
