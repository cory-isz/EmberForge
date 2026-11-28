package admingui.panel.suite;

import org.bukkit.entity.Player;

public class LiveService {
   private final SuiteData data;

   public LiveService(SuiteData var1) {
      this.data = var1;
   }

   public void toggle(Player var1) {
      boolean var2 = !this.data.isLive(var1.getUniqueId());
      this.data.setLive(var1.getUniqueId(), var2);
      if (var2) {
         String var3 = StaffService.color("&c&l[LIVE] &f") + var1.getName();

         try {
            var1.setPlayerListName(var3);
            var1.setDisplayName(var3);
         } catch (Throwable var6) {
         }

         var1.sendMessage(StaffService.prefix() + StaffService.color("&aLIVE badge &aON"));
      } else {
         try {
            var1.setPlayerListName(var1.getName());
            var1.setDisplayName(var1.getName());
         } catch (Throwable var5) {
         }

         var1.sendMessage(StaffService.prefix() + StaffService.color("&eLIVE badge &cOFF"));
      }
   }
}
