package admingui.panel.extras;

import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.entity.Player;

public final class Teleports {
   private Teleports() {
   }

   /**
    * Paper's async teleport (loads the target chunk without freezing the server). Falls back to a normal teleport
    * on servers that don't return a future, so callers can always chain on the result.
    */
   public static CompletableFuture<Boolean> async(Player player, Location target) {
      CompletableFuture<Boolean> future;
      try {
         future = player.teleportAsync(target);
      } catch (RuntimeException e) {
         // not supported here (e.g. a test server): use a normal teleport
         future = null;
      }
      return future != null ? future : CompletableFuture.completedFuture(player.teleport(target));
   }
}
