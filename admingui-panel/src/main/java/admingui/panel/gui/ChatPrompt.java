package admingui.panel.gui;

import admingui.panel.text.Messages;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Asks a player to type something in chat (e.g. a team name from a menu button). Their next chat message is
 * captured instead of being sent, and handed to the callback on the main thread. Typing "cancel" or waiting
 * {@code timeoutSeconds} gives up.
 */
public final class ChatPrompt implements Listener {
   private static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();
   private static JavaPlugin plugin;

   private record Pending(Consumer<String> callback, BukkitTask timeout) {
   }

   private ChatPrompt() {
   }

   public static void register(JavaPlugin owner) {
      // Register once per plugin instance (a /reload or a test server creates a new one).
      if (plugin != owner) {
         plugin = owner;
         Bukkit.getPluginManager().registerEvents(new ChatPrompt(), owner);
      }
   }

   /** Closes any open menu, shows {@code promptKey} and waits for the player's next chat message. */
   public static void ask(Player player, String promptKey, int timeoutSeconds, Consumer<String> callback, String... placeholders) {
      cancel(player.getUniqueId());
      player.closeInventory();
      Messages.send(player, promptKey, placeholders);
      Messages.send(player, "prompt.cancel-hint");
      BukkitTask timeout = Bukkit.getScheduler().runTaskLater(plugin, () -> {
         if (PENDING.remove(player.getUniqueId()) != null) {
            Messages.send(player, "prompt.timed-out");
         }
      }, Math.max(5, timeoutSeconds) * 20L);
      PENDING.put(player.getUniqueId(), new Pending(callback, timeout));
   }

   private static void cancel(UUID player) {
      Pending pending = PENDING.remove(player);
      if (pending != null) {
         pending.timeout().cancel();
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onChat(AsyncPlayerChatEvent event) {
      Pending pending = PENDING.remove(event.getPlayer().getUniqueId());
      if (pending == null) {
         return;
      }
      event.setCancelled(true);
      String input = event.getMessage().trim();
      Bukkit.getScheduler().runTask(plugin, () -> {
         pending.timeout().cancel();
         if (input.equalsIgnoreCase("cancel")) {
            Messages.send(event.getPlayer(), "prompt.cancelled");
         } else if (event.getPlayer().isOnline()) {
            pending.callback().accept(input);
         }
      });
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent event) {
      cancel(event.getPlayer().getUniqueId());
   }
}
