package emberforge.antiLag.commands;

import emberforge.antiLag.AntiLag;
import emberforge.antiLag.manager.CleanupManager;
import java.util.List;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

public class AntiLagCommand implements TabExecutor {
    private final AntiLag plugin;

    public AntiLagCommand(AntiLag plugin) {
        this.plugin = plugin;
    }

    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(AntiLag.color("&a LagSweep v" + this.plugin.getPluginMeta().getVersion()));
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "cleanup":
                if (!this.checkPerm(sender, "antilag.cleanup")) {
                    return true;
                }

                CleanupManager.cleanup();
                sender.sendMessage(AntiLag.color("&aRemoved " + CleanupManager.removed + " entities!"));
                break;
            case "reload":
                if (!this.checkPerm(sender, "antilag.reload")) {
                    return true;
                }

                this.plugin.reloadConfig();
                this.plugin.startTimer();
                sender.sendMessage(AntiLag.color(this.plugin.getConfig().getString("messages.reload", "&aConfig reloaded!")));
                break;
            case "status":
                if (!this.checkPerm(sender, "antilag.status")) {
                    return true;
                }

                int entities = 0;

                for (World world : this.plugin.getServer().getWorlds()) {
                    entities += world.getEntities().size();
                }

                sender.sendMessage(AntiLag.color("&eEntities: &f" + entities));
                sender.sendMessage(AntiLag.color("&eNext cleanup in: &f" + this.plugin.getSecondsUntilCleanup() + "s"));
                break;
            default:
                sender.sendMessage(AntiLag.color("&cUsage: /antilag [cleanup|reload|status]"));
        }

        return true;
    }

    private boolean checkPerm(CommandSender sender, String perm) {
        if (sender.hasPermission(perm)) {
            return true;
        }

        sender.sendMessage(AntiLag.color(this.plugin.getConfig().getString("messages.no-permission", "&cNo permission!")));
        return false;
    }

    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? List.of("cleanup", "reload", "status").stream().filter(s -> s.startsWith(args[0].toLowerCase())).toList() : List.of();
    }
}
