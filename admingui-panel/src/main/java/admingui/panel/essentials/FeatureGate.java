package admingui.panel.essentials;

import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Stops commands of turned-off features. When another plugin (or vanilla) has a command with the same name, the
 * command is passed to it instead, so turning off homes lets EssentialsX's /home work without typing
 * /essentials:home.
 */
public final class FeatureGate implements Listener {
   /** Command namespaces of the server itself. Another plugin's command is preferred over these. */
   private static final Set<String> SERVER_NAMESPACES = Set.of("minecraft", "bukkit", "paper", "spigot");
   /** Our command name and the vanilla name of the same command, where they differ. */
   private static final Map<String, String> VANILLA_NAMES = Map.of("unban", "pardon");

   private final JavaPlugin plugin;

   public FeatureGate(JavaPlugin plugin) {
      this.plugin = plugin;
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
      String message = event.getMessage();
      if (message.length() < 2 || message.charAt(0) != '/') {
         return;
      }
      String routed = this.route(event.getPlayer(), message.substring(1));
      if (routed == null) {
         return;
      }
      if (routed.isEmpty()) {
         event.setCancelled(true);
      } else {
         event.setMessage("/" + routed);
      }
   }

   @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
   public void onServerCommand(ServerCommandEvent event) {
      String command = event.getCommand();
      String routed = this.route(event.getSender(), command.startsWith("/") ? command.substring(1) : command);
      if (routed == null) {
         return;
      }
      if (routed.isEmpty()) {
         event.setCancelled(true);
      } else {
         event.setCommand(routed);
      }
   }

   /**
    * What to do with a command line (without the slash): null to leave it alone, "" when it was blocked (the
    * sender has been told), or the line rewritten to another plugin's command.
    */
   String route(CommandSender sender, String line) {
      String trimmed = line.strip();
      if (trimmed.isEmpty()) {
         return null;
      }
      int space = trimmed.indexOf(' ');
      String label = (space < 0 ? trimmed : trimmed.substring(0, space)).toLowerCase(Locale.ROOT);
      String rest = space < 0 ? "" : trimmed.substring(space);
      String ours = this.plugin.getName().toLowerCase(Locale.ROOT);
      int colon = label.indexOf(':');
      if (colon >= 0 && !label.substring(0, colon).equals(ours)) {
         return null; // addressed to another plugin on purpose
      }
      Command command = Bukkit.getCommandMap().getCommand(label);
      if (!(command instanceof PluginCommand pluginCommand) || pluginCommand.getPlugin() != this.plugin) {
         return null;
      }
      Features.Module module = Features.Module.forCommand(pluginCommand.getName());
      if (module == null || Features.enabled(module)) {
         return null;
      }
      if (colon < 0) {
         String other = this.otherOwner(label, command);
         if (other != null) {
            return other + rest;
         }
      }
      Messages.send(sender, "features.disabled", "feature", module.title());
      return "";
   }

   /** The namespaced label of another plugin's (or vanilla's) command called {@code label}, or null. */
   private String otherOwner(String label, Command ours) {
      List<String> names = new ArrayList<>();
      names.add(label);
      if (VANILLA_NAMES.containsKey(label)) {
         names.add(VANILLA_NAMES.get(label));
      }
      String ownNamespace = this.plugin.getName().toLowerCase(Locale.ROOT);
      String serverCommand = null;
      for (String name : names) {
         for (Map.Entry<String, Command> entry : Bukkit.getCommandMap().getKnownCommands().entrySet()) {
            String key = entry.getKey();
            int colon = key.indexOf(':');
            if (colon < 0 || !key.substring(colon + 1).equals(name) || entry.getValue() == ours) {
               continue;
            }
            if (entry.getValue() instanceof PluginCommand other && other.getPlugin() == this.plugin) {
               continue;
            }
            String namespace = key.substring(0, colon);
            if (namespace.equals(ownNamespace)) {
               continue;
            }
            if (!SERVER_NAMESPACES.contains(namespace)) {
               return key;
            }
            if (serverCommand == null) {
               serverCommand = key;
            }
         }
      }
      return serverCommand;
   }
}
