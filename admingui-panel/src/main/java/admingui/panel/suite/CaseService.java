package admingui.panel.suite;

import java.util.List;
import org.bukkit.entity.Player;

public class CaseService {
   private final SuiteData data;

   public CaseService(SuiteData var1) {
      this.data = var1;
   }

   public void add(Player var1, String var2, String var3) {
      this.data.addCase(var2, var3 + " by " + var1.getName());
      this.data.addHistory(var2, "CASE: " + var3 + " by " + var1.getName());
      var1.sendMessage(StaffService.prefix() + StaffService.color("&aCase note added for &f" + var2));
   }

   public void show(Player var1, String var2) {
      List var3 = this.data.cases(var2);
      var1.sendMessage(StaffService.prefix() + StaffService.color("&eCases for &f" + var2 + "&e:"));
      if (var3.isEmpty()) {
         var1.sendMessage(StaffService.color("&7None."));
      } else {
         for (int var4 = 0; var4 < Math.min(20, var3.size()); var4++) {
            String var5 = (String)var3.get(var4);
            String[] var6 = var5.split("\\|", 2);
            var1.sendMessage(StaffService.color("&8- &f" + (var6.length > 1 ? var6[1] : var5)));
         }
      }
   }

   public void timeline(Player var1, String var2) {
      var1.sendMessage(StaffService.prefix() + StaffService.color("&eTimeline for &f" + var2));
      this.show(var1, var2);
      List var3 = this.data.history(var2);
      var1.sendMessage(StaffService.color("&eHistory:"));
      if (var3.isEmpty()) {
         var1.sendMessage(StaffService.color("&7None."));
      } else {
         for (int var4 = 0; var4 < Math.min(15, var3.size()); var4++) {
            String var5 = (String)var3.get(var4);
            String[] var6 = var5.split("\\|", 2);
            var1.sendMessage(StaffService.color("&8- &f" + (var6.length > 1 ? var6[1] : var5)));
         }
      }
   }
}
