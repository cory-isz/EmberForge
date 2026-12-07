package emberforge.antiLag.commands;

import emberforge.antiLag.AntiLag;
import emberforge.antiLag.manager.CleanupManager;
import emberforge.antiLag.util.Msg;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;

public class AntiLagCommand implements TabExecutor {
    private static final List<String> SUBS = List.of(
        "cleanup", "preview", "status", "chunks", "pause", "resume", "skip", "timer", "interval", "bar", "lost", "reload", "help");

    private final AntiLag plugin;

    public AntiLagCommand(AntiLag plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            help(sender, label);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "cleanup" -> {
                if (!perm(sender, "antilag.cleanup")) return true;
                if (args.length > 1) {
                    World world = Bukkit.getWorld(args[1]);
                    if (world == null) {
                        Msg.send(sender, "&cNo world called &f" + args[1]);
                        return true;
                    }
                    CleanupManager.Result r = CleanupManager.run(world, false);
                    plugin.getLostItems().add(r.items());
                    Msg.send(sender, "&aRemoved &f" + r.total() + " &aentities from &f" + world.getName() + "&a.");
                } else {
                    CleanupManager.Result r = plugin.doCleanup();
                    Msg.send(sender, "&aRemoved &f" + r.total() + " &aentities!" + breakdown(r));
                    plugin.announce(r, !(sender instanceof Player) || plugin.getConfig().getBoolean("settings.broadcast", true));
                }
            }
            case "preview" -> {
                if (!perm(sender, "antilag.status")) return true;
                Msg.send(sender, "&eA cleanup right now would remove &f" + CleanupManager.count() + " &eentities.");
            }
            case "status" -> {
                if (!perm(sender, "antilag.status")) return true;
                status(sender);
            }
            case "chunks" -> {
                if (!perm(sender, "antilag.chunks")) return true;
                chunks(sender);
            }
            case "pause" -> {
                if (!perm(sender, "antilag.timer")) return true;
                plugin.setPaused(true);
                Msg.send(sender, "&eAutomatic cleanups paused. &7Resume with &f/" + label + " resume");
            }
            case "resume" -> {
                if (!perm(sender, "antilag.timer")) return true;
                plugin.setPaused(false);
                Msg.send(sender, "&aAutomatic cleanups resumed. Next one in &f" + Msg.time(plugin.getSecondsUntilCleanup()));
            }
            case "skip" -> {
                if (!perm(sender, "antilag.timer")) return true;
                plugin.setSecondsUntilCleanup(plugin.getInterval());
                Msg.send(sender, "&eSkipped. Next cleanup in &f" + Msg.time(plugin.getInterval()));
            }
            case "timer" -> {
                if (!perm(sender, "antilag.timer")) return true;
                Long seconds = args.length > 1 ? parseTime(args[1]) : null;
                if (seconds == null) {
                    Msg.send(sender, "&cUsage: /" + label + " timer <time>  &7e.g. 30s, 2m");
                    return true;
                }
                plugin.setSecondsUntilCleanup(seconds);
                Msg.send(sender, "&aNext cleanup in &f" + Msg.time(seconds));
            }
            case "interval" -> {
                if (!perm(sender, "antilag.timer")) return true;
                Long seconds = args.length > 1 ? parseTime(args[1]) : null;
                if (seconds == null || seconds < 10) {
                    Msg.send(sender, "&cUsage: /" + label + " interval <time>  &7e.g. 6m (at least 10s)");
                    return true;
                }
                plugin.getConfig().set("settings.cleanup-interval", seconds);
                plugin.saveConfig();
                plugin.startTimer();
                Msg.send(sender, "&aCleanups now run every &f" + Msg.time(seconds) + "&a (saved to config).");
            }
            case "bar" -> {
                if (!(sender instanceof Player p)) {
                    Msg.send(sender, "&cOnly players can do that.");
                    return true;
                }
                if (!perm(sender, "antilag.bar")) return true;
                Msg.send(sender, plugin.toggleBar(p) ? "&7Countdown boss bar hidden." : "&aCountdown boss bar shown.");
            }
            case "lost" -> {
                if (!(sender instanceof Player p)) {
                    Msg.send(sender, "&eLost & Found: &f" + plugin.getLostItems().size() + " &estacks.");
                    return true;
                }
                if (!perm(sender, "antilag.lostitems")) return true;
                plugin.getLostItems().open(p, 0);
            }
            case "reload" -> {
                if (!perm(sender, "antilag.reload")) return true;
                plugin.reloadConfig();
                plugin.getConfig().options().copyDefaults(true);
                plugin.setPaused(!plugin.getConfig().getBoolean("settings.auto-cleanup", true));
                plugin.startTimer();
                sender.sendMessage(Msg.get("reload"));
            }
            case "tp" -> {
                if (!(sender instanceof Player p) || !perm(sender, "antilag.chunks") || args.length < 4) return true;
                World world = Bukkit.getWorld(args[1]);
                try {
                    int x = Integer.parseInt(args[2]);
                    int z = Integer.parseInt(args[3]);
                    if (world != null) {
                        p.teleportAsync(world.getHighestBlockAt(x, z).getLocation().add(0.5, 1, 0.5));
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            default -> help(sender, label);
        }
        return true;
    }

    private String breakdown(CleanupManager.Result r) {
        if (r.perWorld().size() <= 1) {
            return "";
        }
        StringBuilder sb = new StringBuilder(" &7(");
        r.perWorld().forEach((w, n) -> sb.append(w).append(": ").append(n).append(", "));
        sb.setLength(sb.length() - 2);
        return sb.append(")").toString();
    }

    private void status(CommandSender s) {
        Msg.send(s, "&6LagSweep v" + plugin.getPluginMeta().getVersion());
        double[] tps = Bukkit.getTPS();
        Msg.send(s, "&eTPS: " + tps(tps[0]) + "&7, " + tps(tps[1]) + "&7, " + tps(tps[2])
            + " &7(1m, 5m, 15m)  &eMSPT: &f" + String.format("%.1f", Bukkit.getAverageTickTime()));
        Runtime rt = Runtime.getRuntime();
        long used = (rt.totalMemory() - rt.freeMemory()) / 1048576;
        Msg.send(s, "&eMemory: &f" + used + " / " + rt.maxMemory() / 1048576 + " MB");
        for (World w : Bukkit.getWorlds()) {
            Msg.send(s, " &7" + w.getName() + ": &f" + w.getEntityCount() + " &7entities, &f"
                + w.getEntitiesByClass(Item.class).size() + " &7items, &f" + w.getLoadedChunks().length + " &7chunks");
        }
        String next = plugin.isPaused() ? "&cpaused" : "&f" + Msg.time(plugin.getSecondsUntilCleanup());
        Msg.send(s, "&eNext cleanup: " + next + " &7(every " + Msg.time(plugin.getInterval()) + ")");
        Msg.send(s, "&eLast cleanup removed: &f" + CleanupManager.removed + " &7| total since start: &f" + CleanupManager.totalRemoved);
        if (plugin.getLostItems().hasItems()) {
            Msg.send(s, "&eLost & Found: &f" + plugin.getLostItems().size() + " &estacks for another &f"
                + Msg.time(plugin.getLostItems().secondsLeft()));
        }
    }

    private String tps(double v) {
        String color = v >= 19.5 ? "&a" : v >= 15 ? "&e" : "&c";
        return color + String.format("%.1f", Math.min(20.0, v));
    }

    /** Top 10 loaded chunks by entity count, click to teleport. */
    private void chunks(CommandSender s) {
        record Entry(Chunk chunk, int entities, int items) {
        }
        List<Entry> list = new ArrayList<>();
        for (World w : Bukkit.getWorlds()) {
            for (Chunk c : w.getLoadedChunks()) {
                Entity[] es = c.getEntities();
                if (es.length > 0) {
                    int items = 0;
                    for (Entity e : es) {
                        if (e instanceof Item) items++;
                    }
                    list.add(new Entry(c, es.length, items));
                }
            }
        }
        list.sort(Comparator.comparingInt(Entry::entities).reversed());
        if (list.isEmpty()) {
            Msg.send(s, "&7No entities in loaded chunks.");
            return;
        }
        Msg.send(s, "&6Busiest chunks" + (s instanceof Player ? " &7(click to teleport)" : "") + ":");
        for (Entry e : list.subList(0, Math.min(10, list.size()))) {
            int x = e.chunk().getX() * 16 + 8;
            int z = e.chunk().getZ() * 16 + 8;
            String world = e.chunk().getWorld().getName();
            Component line = Msg.color(" &f" + e.entities() + " &7entities (" + e.items() + " items) &8- &e"
                + world + " " + x + ", " + z);
            if (s instanceof Player) {
                line = line.clickEvent(ClickEvent.runCommand("/antilag tp " + world + " " + x + " " + z))
                    .hoverEvent(HoverEvent.showText(Msg.color("&eTeleport there")));
            }
            s.sendMessage(line);
        }
    }

    /** "90", "90s", "5m", "1h" -> seconds */
    static Long parseTime(String text) {
        try {
            String t = text.toLowerCase(Locale.ROOT).trim();
            long mult = 1;
            if (t.endsWith("s")) {
                t = t.substring(0, t.length() - 1);
            } else if (t.endsWith("m")) {
                mult = 60;
                t = t.substring(0, t.length() - 1);
            } else if (t.endsWith("h")) {
                mult = 3600;
                t = t.substring(0, t.length() - 1);
            }
            long v = Long.parseLong(t) * mult;
            return v > 0 ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void help(CommandSender s, String label) {
        Msg.send(s, "&6LagSweep v" + plugin.getPluginMeta().getVersion() + " &7- click a command to fill it in");
        helpLine(s, label, "cleanup [world]", "clear the ground now");
        helpLine(s, label, "preview", "how many entities a cleanup would remove");
        helpLine(s, label, "status", "TPS, memory, entities per world, timer");
        helpLine(s, label, "chunks", "busiest chunks, click to teleport");
        helpLine(s, label, "pause", "stop automatic cleanups");
        helpLine(s, label, "resume", "start them again");
        helpLine(s, label, "skip", "skip the next cleanup");
        helpLine(s, label, "timer <time>", "set time until the next cleanup (e.g. 30s)");
        helpLine(s, label, "interval <time>", "change how often it cleans (e.g. 6m)");
        helpLine(s, label, "bar", "hide/show the countdown boss bar for you");
        helpLine(s, label, "reload", "reload config.yml");
        Msg.send(s, " &f/lostitems &7- take back items from the last cleanup");
    }

    private void helpLine(CommandSender s, String label, String usage, String desc) {
        String base = "/" + label + " " + usage.split(" ")[0];
        s.sendMessage(Msg.color(" &f/" + label + " " + usage + " &7- " + desc)
            .clickEvent(ClickEvent.suggestCommand(base + (usage.contains(" ") ? " " : "")))
            .hoverEvent(HoverEvent.showText(Msg.color("&e" + base))));
    }

    private boolean perm(CommandSender sender, String perm) {
        if (sender.hasPermission(perm)) {
            return true;
        }
        sender.sendMessage(Msg.get("no-permission"));
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return SUBS.stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2) {
            return switch (args[0].toLowerCase(Locale.ROOT)) {
                case "cleanup" -> Bukkit.getWorlds().stream().map(World::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
                case "timer" -> List.of("30s", "1m", "5m");
                case "interval" -> List.of("3m", "5m", "6m", "10m");
                default -> List.of();
            };
        }
        return Stream.<String>empty().toList();
    }
}
