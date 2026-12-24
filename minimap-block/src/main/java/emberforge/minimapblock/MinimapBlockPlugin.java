package emberforge.minimapblock;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Sends the "no minimap" code that the author of Xaero's Minimap publishes for servers. Only the minimap
 * reads it; World Map doesn't. Seeing which mods a player has is a separate, optional extra.
 *
 * This plugin must never register Xaero's channels itself: the minimap ignores the code when the
 * server looks like it runs the mod.
 */
public final class MinimapBlockPlugin extends JavaPlugin implements Listener {
    /** The section signs have to arrive as plain text, so this must not go through a legacy color parser. */
    private static final Component NO_MINIMAP = Component.text("§n§o§m§i§n§i§m§a§p");
    private static final String MINIMAP_CHANNEL = "xaerominimap:";
    private static final String WORLD_MAP_CHANNEL = "xaeroworldmap:";

    private enum OnDetect { NONE, LOG, KICK }

    private final Set<UUID> handled = new HashSet<>();
    private boolean hide;
    private boolean asChat;
    private OnDetect onDetect = OnDetect.LOG;
    private Component kickMessage = Component.empty();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        load();
        getServer().getPluginManager().registerEvents(this, this);
        applyToEveryone();
    }

    private void load() {
        reloadConfig();
        hide = getConfig().getBoolean("hide-minimap", true);
        asChat = "chat".equalsIgnoreCase(getConfig().getString("send-as", "actionbar"));
        String action = getConfig().getString("when-detected", "log");
        try {
            onDetect = OnDetect.valueOf(action.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            onDetect = OnDetect.LOG;
            getLogger().warning("when-detected must be none, log or kick, not '" + action + "'. Using log.");
        }
        kickMessage = Component.text(getConfig().getString("kick-message", "Xaero's Minimap isn't allowed here."));
    }

    private void applyToEveryone() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            sendCode(player);
            check(player);
        }
    }

    private void sendCode(Player player) {
        if (!hide || !player.isOnline()) return;
        if (asChat) player.sendMessage(NO_MINIMAP);
        else player.sendActionBar(NO_MINIMAP);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        sendCode(player);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!asChat) sendCode(player); // a second copy costs nothing, and covers a slow client
            check(player);
        }, 40L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        if (!asChat) sendCode(event.getPlayer());
    }

    @EventHandler
    public void onRegisterChannel(PlayerRegisterChannelEvent event) {
        if (!event.getChannel().startsWith(MINIMAP_CHANNEL)) return;
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(this, () -> check(player));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        handled.remove(event.getPlayer().getUniqueId());
    }

    private static boolean has(Player player, String channelPrefix) {
        for (String channel : player.getListeningPluginChannels()) {
            if (channel.startsWith(channelPrefix)) return true;
        }
        return false;
    }

    /** Does the when-detected step, once per join. */
    private void check(Player player) {
        if (onDetect == OnDetect.NONE || !player.isOnline() || !has(player, MINIMAP_CHANNEL)) return;
        if (!handled.add(player.getUniqueId())) return;
        getLogger().info(player.getName() + " has Xaero's Minimap" + (onDetect == OnDetect.KICK ? ", kicked." : "."));
        if (onDetect == OnDetect.KICK) player.kick(kickMessage);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 1 ? args[0].toLowerCase(Locale.ROOT) : "";
        if (sub.equals("reload")) {
            load();
            handled.clear();
            applyToEveryone();
            sender.sendMessage(Component.text("MinimapBlock config reloaded."));
            return true;
        }
        if (!sub.equals("status")) return false;
        sender.sendMessage(Component.text("Hiding the minimap: " + (hide ? "on" : "off")
                + ". When detected: " + onDetect.name().toLowerCase(Locale.ROOT) + "."));
        boolean any = false;
        for (Player player : Bukkit.getOnlinePlayers()) {
            boolean minimap = has(player, MINIMAP_CHANNEL);
            boolean worldMap = has(player, WORLD_MAP_CHANNEL);
            if (!minimap && !worldMap) continue;
            any = true;
            sender.sendMessage(Component.text(player.getName() + ": "
                    + (minimap && worldMap ? "Minimap and World Map" : minimap ? "Minimap" : "World Map")));
        }
        if (!any) sender.sendMessage(Component.text("No one online reports a Xaero mod."));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String typed = args[0].toLowerCase(Locale.ROOT);
        return List.of("status", "reload").stream().filter(s -> s.startsWith(typed)).toList();
    }
}
