package admingui.panel.suite;

import java.util.ArrayList;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class RulesService {
   private final JavaPlugin plugin;
   private final SuiteData data;

   public RulesService(JavaPlugin var1, SuiteData var2) {
      this.plugin = var1;
      this.data = var2;
   }

   public void show(Player var1) {
      var1.sendMessage(StaffService.color("&8&m----------&r &bServer Rules &8&m----------"));

      for (String var3 : this.data.rules()) {
         var1.sendMessage(StaffService.color(var3));
      }

      var1.sendMessage(StaffService.color("&8&m------------------------------"));
   }

   public void add(Player var1, String var2) {
      if (!var1.isOp() && !var1.hasPermission("adminpanel.rules.admin")) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&cNo permission."));
      } else {
         ArrayList var3 = new ArrayList<>(this.data.rules());
         var3.add(var2);
         this.data.setRules(var3);
         var1.sendMessage(StaffService.prefix() + StaffService.color("&aRule added."));
      }
   }

   public void clear(Player var1) {
      if (var1.isOp() || var1.hasPermission("adminpanel.rules.admin")) {
         this.data.setRules(new ArrayList<>());
         var1.sendMessage(StaffService.prefix() + StaffService.color("&aRules cleared."));
      }
   }
}
