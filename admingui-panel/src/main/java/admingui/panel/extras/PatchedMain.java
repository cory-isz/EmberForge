package admingui.panel.extras;

import admingui.panel.admin.Tools;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.command.PluginCommand;

public class PatchedMain extends JavaPlugin {
   private FeatureManager features;
   private LuckPermsGroupPermissionBridge permissionBridge;

   @Override
   public void onEnable() {
      this.saveDefaultConfig();
      {
         this.features = new FeatureManager(this);
         this.getServer().getPluginManager().registerEvents(this.features, this);
         this.getServer().getPluginManager().registerEvents(new AuthEnforcementListener(), this);
         this.permissionBridge = new LuckPermsGroupPermissionBridge(this);
         this.getServer().getPluginManager().registerEvents(this.permissionBridge, this);
         this.permissionBridge.start();
         PluginCommand var1 = this.getCommand("combat");
         if (var1 != null) {
            var1.setExecutor(this.features);
         }

         this.features.start();
         ExtrasBootstrap.enable(this);
         Tools.enable(this);
      }
   }

   @Override
   public void onDisable() {
      if (this.features != null) {
         this.features.shutdown();
      }

      if (this.permissionBridge != null) {
         this.permissionBridge.shutdown();
      }

   }
}
