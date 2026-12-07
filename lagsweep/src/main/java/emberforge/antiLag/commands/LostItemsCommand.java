package emberforge.antiLag.commands;

import emberforge.antiLag.AntiLag;
import emberforge.antiLag.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class LostItemsCommand implements CommandExecutor {
    private final AntiLag plugin;

    public LostItemsCommand(AntiLag plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.send(sender, "&cOnly players can open Lost & Found.");
            return true;
        }
        if (!plugin.getLostItems().enabled()) {
            Msg.send(sender, "&cLost & Found is turned off on this server.");
            return true;
        }
        plugin.getLostItems().open(player, 0);
        return true;
    }
}
