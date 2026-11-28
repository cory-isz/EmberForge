package emberforge.endReset;

import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

public class EndResetCommand implements TabExecutor {
    private static final List<String> SUBS = List.of("find", "clear", "fight", "all", "lock", "unlock", "hunt", "status");
    private final EndReset plugin;

    public EndResetCommand(EndReset plugin) {
        this.plugin = plugin;
    }

    private void send(CommandSender s, String msg) {
        s.sendMessage(EndReset.color(msg));
    }

    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("endreset.admin")) {
            this.send(sender, "&cYou don't have permission!");
            return true;
        }

        if (args.length == 0) {
            this.help(sender);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "find":
                List<String> found = EggScanner.scanEverything(false);
                if (found.isEmpty()) {
                    this.send(sender, "&eNo dragon eggs found online or in loaded chunks.");
                    this.send(sender, "&7Offline players can't be checked until they join. Use &f/endreset clear &7to catch them on join.");
                } else {
                    this.send(sender, "&6Found " + found.size() + " dragon egg location(s):");
                    found.forEach(line -> this.send(sender, " &7- &f" + line));
                    this.plugin.log(sender.getName() + " ran find: " + String.join(" | ", found));
                }
                break;
            case "clear":
                this.clear(sender);
                break;
            case "fight":
                FightResetter.reset(this.plugin).forEach(line -> this.send(sender, line));
                break;
            case "all":
                this.clear(sender);
                FightResetter.reset(this.plugin).forEach(line -> this.send(sender, line));
                break;
            case "lock":
                this.plugin.setEndLocked(true);
                this.send(sender, "&aThe End is now locked. Only players with &fendreset.bypass &a(ops) can enter.");
                EndListener listener = new EndListener(this.plugin);

                for (Player p : Bukkit.getOnlinePlayers()) {
                    listener.kickOutIfLocked(p);
                }
                break;
            case "unlock":
                this.plugin.setEndLocked(false);
                this.send(sender, "&aThe End is now open to everyone.");
                break;
            case "hunt":
                String mode = args.length > 1 ? args[1].toLowerCase() : "status";
                switch (mode) {
                    case "on":
                        this.plugin.startHunt();
                        this.send(sender, "&aEgg hunt on. Every player will be checked once when they next join.");
                        return true;
                    case "off":
                        this.plugin.stopHunt();
                        this.send(sender, "&aEgg hunt off.");
                        return true;
                    default:
                        this.send(
                            sender,
                            "&eEgg hunt: &f" + (this.plugin.isHuntActive() ? "on" : "off") + " &7(" + this.plugin.getCheckedCount() + " players checked)"
                        );
                        return true;
                }
            case "status":
                FightResetter.status(this.plugin).forEach(line -> this.send(sender, line));
                this.send(sender, "&eEnd locked: &f" + this.plugin.isEndLocked());
                this.send(sender, "&eEgg hunt: &f" + (this.plugin.isHuntActive() ? "on" : "off") + " &7(" + this.plugin.getCheckedCount() + " players checked)");
                break;
            default:
                this.help(sender);
        }

        return true;
    }

    private void clear(CommandSender sender) {
        this.plugin.startHunt();
        List<String> found = EggScanner.scanEverything(true);

        for (Player p : Bukkit.getOnlinePlayers()) {
            this.plugin.markChecked(p.getUniqueId());
        }

        if (found.isEmpty()) {
            this.send(sender, "&eNo eggs found online or in loaded chunks.");
        } else {
            found.forEach(line -> this.plugin.alert("&cRemoved &f" + line));
        }

        this.send(sender, "&aEgg hunt is on: offline players will have their egg taken (and named in chat) when they join.");
        this.send(sender, "&7Turn it off with &f/endreset hunt off &7once you're done.");
    }

    private void help(CommandSender s) {
        this.send(s, "&6EndReset commands:");
        this.send(s, " &f/endreset find &7- show where every dragon egg is (and who has it)");
        this.send(s, " &f/endreset clear &7- remove all eggs + take it from offline players when they join");
        this.send(s, " &f/endreset fight &7- respawn the dragon so the next kill drops a new egg");
        this.send(s, " &f/endreset all &7- clear + fight in one go");
        this.send(s, " &f/endreset lock &7/ &funlock &7- stop players entering the End");
        this.send(s, " &f/endreset hunt <on|off> &7- toggle the join check");
        this.send(s, " &f/endreset status &7- fight, lock and hunt info");
    }

    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return SUBS.stream().filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        } else {
            return args.length == 2 && args[0].equalsIgnoreCase("hunt") ? List.of("on", "off", "status") : List.of();
        }
    }
}
