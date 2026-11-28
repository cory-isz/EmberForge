package admingui.panel.extras;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

public class ChatPrefixListener implements Listener {
   private final CombinedPlugin plugin;

   public ChatPrefixListener(CombinedPlugin var1) {
      this.plugin = var1;
   }

   @EventHandler(
      priority = EventPriority.HIGH,
      ignoreCancelled = true
   )
   public void onChat(AsyncPlayerChatEvent var1) {
      // LPC formats chat (with the LuckPerms prefix) when it's installed
      if (RankManager.lpcInstalled()) {
         return;
      }
      if (this.plugin.nameColors() == null || !this.plugin.nameColors().isEnabled() || !this.plugin.getConfig().getBoolean("name-color.apply-to-chat", true)) {
         String var2 = "";

         try {
            if (this.plugin.ranks() != null && this.plugin.ranks().isEnabled()) {
               var2 = this.plugin.ranks().display(this.plugin.ranks().getRank(var1.getPlayer().getUniqueId())) + " ";
            }
         } catch (Throwable var4) {
         }

         var1.setFormat(var2 + "%1$s§r§7: §f%2$s");
      }
   }
}
