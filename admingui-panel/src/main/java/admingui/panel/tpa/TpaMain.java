package admingui.panel.tpa;

import admingui.panel.extras.AsyncYamlSaver;
import admingui.panel.extras.PatchedMain;
import admingui.panel.rtp.RtpService;
import admingui.panel.teams.TeamManager;

public class TpaMain extends PatchedMain {
   private TpaService tpa;

   @Override
   public void onEnable() {
      super.onEnable();

      try {
         this.tpa = new TpaService(this);
         this.tpa.enable();
         this.getLogger().info("TPA module enabled (/tpa, /tpahere, /tpaccept, /tpdeny, /tpacancel, /tpatoggle).");
      } catch (Throwable var2) {
         this.tpa = null;
         this.getLogger().severe("TPA module failed to start: " + var2);
      }
   }

   @Override
   public void onDisable() {
      try {
         admingui.panel.economy.ShopService.closeSellMenus();
      } catch (Throwable error) {
         this.getLogger().warning("Couldn't close open sell menus: " + error);
      }
      if (RtpService.get() != null) {
         RtpService.get().shutdown();
      }
      admingui.panel.extras.Modules.shutdown();
      TeamManager teams = TeamManager.get();
      if (teams != null) {
         teams.shutdown();
      }

      if (this.tpa != null) {
         try {
            this.tpa.disable();
         } catch (Throwable var2) {
            this.getLogger().warning("TPA module failed to shut down cleanly: " + var2);
         }
      }

      super.onDisable();
      AsyncYamlSaver.flushAll();
      admingui.panel.extras.ExtrasBootstrap.disabled();
   }
}
