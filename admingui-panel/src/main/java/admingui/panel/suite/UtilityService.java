package admingui.panel.suite;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

public class UtilityService {
   private final JavaPlugin plugin;

   public UtilityService(JavaPlugin var1) {
      this.plugin = var1;
   }

   public void echest(Player var1) {
      var1.openInventory(var1.getEnderChest());
   }

   public void craft(Player var1) {
      var1.openWorkbench(null, true);
   }

   public void anvil(Player var1) {
      var1.openAnvil(null, true);
   }

   public void heal(Player var1, Player var2) {
      var2.setHealth(var2.getMaxHealth());
      var2.setFoodLevel(20);
      var2.setSaturation(20.0F);
      var2.setFireTicks(0);
      var2.sendMessage(StaffService.prefix() + StaffService.color("&aHealed."));
      if (var1 != var2) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&aHealed &f" + var2.getName()));
      }
   }

   public void hat(Player var1) {
      ItemStack var2 = var1.getInventory().getItemInMainHand();
      if (var2 != null && !var2.getType().isAir()) {
         ItemStack var3 = var1.getInventory().getHelmet();
         var1.getInventory().setHelmet(var2.clone());
         var2.setAmount(var2.getAmount() - 1);
         if (var2.getAmount() <= 0) {
            var1.getInventory().setItemInMainHand(null);
         }

         if (var3 != null) {
            var1.getInventory().addItem(new ItemStack[]{var3});
         }

         var1.sendMessage(StaffService.prefix() + StaffService.color("&aHat equipped."));
      } else {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&cHold an item."));
      }
   }

   public void flySpeed(Player var1, float var2) {
      if (Float.isNaN(var2)) {
         var2 = 0.2F; // "/flyspeed NaN" used to throw an error
      }
      var2 = Math.max(0.1F, Math.min(1.0F, var2));
      var1.setFlySpeed(var2);
      var1.sendMessage(StaffService.prefix() + StaffService.color("&aFly speed set to &f" + var2));
   }

   public void repair(Player var1) {
      for (ItemStack var5 : var1.getInventory().getContents()) {
         this.repairItem(var5);
      }

      for (ItemStack var9 : var1.getInventory().getArmorContents()) {
         this.repairItem(var9);
      }

      this.repairItem(var1.getInventory().getItemInOffHand());
      var1.sendMessage(StaffService.prefix() + StaffService.color("&aRepaired all items."));
   }

   private void repairItem(ItemStack var1) {
      if (var1 != null && var1.hasItemMeta()) {
         ItemMeta var2 = var1.getItemMeta();
         if (var2 instanceof Damageable var3) {
            var3.setDamage(0);
            var1.setItemMeta(var2);
         }
      }
   }

   public void gm(Player var1, Player var2, GameMode var3) {
      var2.setGameMode(var3);
      var2.sendMessage(StaffService.prefix() + StaffService.color("&aGamemode: &f" + var3.name()));
      if (var1 != var2) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&aSet &f" + var2.getName() + " &ato &f" + var3.name()));
      }
   }
}
