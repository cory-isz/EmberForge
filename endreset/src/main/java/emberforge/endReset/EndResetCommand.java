package emberforge.endReset;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public class EndResetCommand implements TabExecutor {
    private static final List<String> SUBS = List.of("find", "deepscan", "clear", "fight", "all", "give", "reserve", "unreserve",
        "lock", "unlock", "allow", "disallow", "hunt", "history", "status", "reload", "help");

    private final EndReset plugin;
    private final Map<String, Pending> pending = new HashMap<>();

    private record Pending(String what, Runnable action, long expires) {
    }

    public EndResetCommand(EndReset plugin) {
        this.plugin = plugin;
    }

    private void send(CommandSender s, String msg) {
        EndReset.send(s, msg);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("endreset.admin")) {
            send(sender, "&cYou don't have permission!");
            return true;
        }
        if (args.length == 0) {
            help(sender, label);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "find" -> find(sender);
            case "deepscan" -> deepScan(sender);
            case "clear" -> confirm(sender, label, "remove every dragon egg the server can see", () -> clear(sender));
            case "all" -> confirm(sender, label, "remove every egg AND respawn the dragon", () -> {
                clear(sender);
                FightResetter.reset(plugin).forEach(line -> send(sender, line));
            });
            case "confirm" -> {
                Pending p = pending.remove(sender.getName());
                if (p == null || p.expires() < System.currentTimeMillis()) {
                    send(sender, "&cNothing to confirm (it expires after 30 seconds).");
                } else {
                    p.action().run();
                }
            }
            case "fight" -> FightResetter.reset(plugin).forEach(line -> send(sender, line));
            case "give" -> give(sender, args);
            case "reserve" -> reserve(sender, args);
            case "unreserve" -> {
                plugin.setReservedFor(null);
                send(sender, "&aThe egg is no longer reserved. Anyone can take it.");
            }
            case "lock" -> lock(sender, args);
            case "unlock" -> {
                boolean silent = args.length > 1 && args[1].equalsIgnoreCase("silent");
                plugin.unlock(!silent);
                send(sender, "&aThe End is now open to everyone." + (silent ? " &7(no announcement)" : ""));
            }
            case "allow", "disallow" -> allow(sender, args, args[0].equalsIgnoreCase("allow"));
            case "hunt" -> hunt(sender, args);
            case "history" -> {
                int n = 10;
                if (args.length > 1) {
                    try {
                        n = Math.max(1, Math.min(100, Integer.parseInt(args[1])));
                    } catch (NumberFormatException ignored) {
                    }
                }
                List<String> lines = plugin.history(n);
                if (lines.isEmpty()) {
                    send(sender, "&7The egg log is empty.");
                } else {
                    send(sender, "&6Last " + lines.size() + " egg log entries:");
                    lines.forEach(l -> send(sender, " &7" + l));
                }
            }
            case "status" -> status(sender);
            case "tp" -> tp(sender, args);
            case "reload" -> {
                plugin.reloadConfig();
                plugin.getConfig().options().copyDefaults(true);
                send(sender, "&aEndReset config reloaded.");
            }
            default -> help(sender, label);
        }
        return true;
    }

    // ---------- egg finding ----------

    private void find(CommandSender sender) {
        List<EggScanner.Found> found = EggScanner.scanEverything(false);
        if (found.isEmpty()) {
            send(sender, "&eNo dragon eggs found online or in loaded chunks.");
            send(sender, "&7Try &f/endreset deepscan &7to also check offline players and unloaded chunks.");
            return;
        }
        send(sender, "&6Found " + found.size() + " dragon egg location(s)" + (sender instanceof Player ? " &7(click to teleport)" : "") + ":");
        for (EggScanner.Found f : found) {
            sender.sendMessage(clickable(sender, " &7- &f" + f.text(), f.location()));
            if (f.holder() != null) {
                plugin.setLastHolder(f.holder());
            }
        }
        plugin.log(sender.getName() + " ran find: " + String.join(" | ", found.stream().map(EggScanner.Found::text).toList()));
    }

    private Component clickable(CommandSender sender, String text, Location at) {
        Component line = EndReset.color(text);
        if (at == null || !(sender instanceof Player)) {
            return line;
        }
        String cmd = "/endreset tp " + at.getWorld().getName() + " " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ();
        return line.clickEvent(ClickEvent.runCommand(cmd)).hoverEvent(HoverEvent.showText(EndReset.color("&eTeleport there")));
    }

    private void deepScan(CommandSender sender) {
        boolean started = DeepScanner.start(plugin, result -> {
            send(sender, "&6Deep scan done &7(" + result.playerFiles() + " offline players, " + result.regionFiles()
                + " region files, " + String.format("%.1f", result.millis() / 1000.0) + "s)");
            if (result.hits().isEmpty()) {
                send(sender, "&eNo dragon eggs found on disk.");
            }
            int shown = 0;
            for (DeepScanner.Hit hit : result.hits()) {
                if (shown++ >= 40) {
                    send(sender, "&7... and " + (result.hits().size() - 40) + " more (see egg-log.txt)");
                    break;
                }
                if (hit.player() != null) {
                    OfflinePlayer p = Bukkit.getOfflinePlayer(hit.player());
                    String name = p.getName() != null ? p.getName() : hit.player().toString();
                    send(sender, " &7- &foffline player &e" + name + " &7(inventory, ender chest or a shulker inside)");
                } else {
                    int x = hit.chunkX() * 16 + 8;
                    int z = hit.chunkZ() * 16 + 8;
                    String what = hit.entities() ? "dropped item, item frame or mob" : "placed egg or a container";
                    Location at = new Location(hit.world(), x, Double.NaN, z);
                    Component line = EndReset.color(" &7- &f" + what + " in chunk near &e" + hit.world().getName() + " " + x + ", " + z);
                    if (sender instanceof Player) {
                        line = line.clickEvent(ClickEvent.runCommand("/endreset tp " + at.getWorld().getName() + " " + x + " ~ " + z))
                            .hoverEvent(HoverEvent.showText(EndReset.color("&eTeleport there")));
                    }
                    sender.sendMessage(line);
                }
            }
            if (result.skippedChunks() > 0) {
                send(sender, "&7(" + result.skippedChunks() + " chunks use a compression this scan can't read and were skipped)");
            }
            List<String> log = new ArrayList<>();
            for (DeepScanner.Hit hit : result.hits()) {
                log.add(hit.player() != null ? "player " + Bukkit.getOfflinePlayer(hit.player()).getName()
                    : hit.world().getName() + " chunk " + hit.chunkX() + "," + hit.chunkZ());
            }
            plugin.log(sender.getName() + " ran deepscan: " + (log.isEmpty() ? "nothing found" : String.join(" | ", log)));
            send(sender, "&7Online players and loaded chunks are checked by &f/endreset find&7. Offline players lose the egg on join if the egg hunt is on.");
        });
        send(sender, started ? "&eDeep scan started. Checking offline players and every saved chunk, this can take a moment..."
            : "&cA deep scan is already running.");
    }

    private void clear(CommandSender sender) {
        plugin.startHunt();
        List<EggScanner.Found> found = EggScanner.scanEverything(true);
        for (Player p : Bukkit.getOnlinePlayers()) {
            plugin.markChecked(p.getUniqueId());
        }
        if (found.isEmpty()) {
            send(sender, "&eNo eggs found online or in loaded chunks.");
        } else {
            found.forEach(f -> plugin.alert("&cRemoved &f" + f.text()));
        }
        send(sender, "&aEgg hunt is on: offline players will have their egg taken (and named in chat) when they join.");
        send(sender, "&7It turns itself off when the next dragon dies. Or use &f/endreset hunt off&7.");
    }

    private void confirm(CommandSender sender, String label, String what, Runnable action) {
        pending.put(sender.getName(), new Pending(what, action, System.currentTimeMillis() + 30_000));
        Component msg = EndReset.color("&eThis will " + what + ". Type &f/" + label + " confirm &ewithin 30s to go ahead.");
        if (sender instanceof Player) {
            msg = msg.append(EndReset.color(" &a&l[CONFIRM]"))
                .clickEvent(ClickEvent.runCommand("/" + label + " confirm"))
                .hoverEvent(HoverEvent.showText(EndReset.color("&aClick to confirm")));
        }
        sender.sendMessage(msg);
    }

    // ---------- egg owner tools ----------

    private OfflinePlayer findPlayer(CommandSender sender, String[] args, String usage) {
        if (args.length < 2) {
            send(sender, "&cUsage: " + usage);
            return null;
        }
        Player online = Bukkit.getPlayerExact(args[1]);
        if (online != null) {
            return online;
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(args[1]);
        if (cached == null) {
            send(sender, "&c" + args[1] + " has never played on this server.");
        }
        return cached;
    }

    private void give(CommandSender sender, String[] args) {
        if (args.length < 2) {
            send(sender, "&cUsage: /endreset give <player>  &7- gives them the egg (removes the one on the portal)");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            send(sender, "&c" + args[1] + " isn't online.");
            return;
        }
        World end = plugin.getEndWorld();
        Block onPortal = end == null ? null : EndListener.portalEgg(end);
        if (onPortal != null) {
            onPortal.setType(Material.AIR, false);
        }
        for (ItemStack overflow : target.getInventory().addItem(new ItemStack(Material.DRAGON_EGG)).values()) {
            target.getWorld().dropItem(target.getLocation(), overflow);
        }
        if (plugin.getReservedFor() != null) {
            plugin.setReservedFor(null);
        }
        plugin.setLastHolder(target.getName());
        plugin.alert("&e" + sender.getName() + " &fgave the dragon egg to &e" + target.getName()
            + (onPortal != null ? " &7(removed the egg on the portal)" : ""));
        Bukkit.broadcast(plugin.prefixed("egg-claimed", "player", target.getName()));
    }

    private void reserve(CommandSender sender, String[] args) {
        OfflinePlayer target = findPlayer(sender, args, "/endreset reserve <player>  &7- only they can take the egg");
        if (target == null) {
            return;
        }
        plugin.setReservedFor(target.getUniqueId());
        plugin.alert("&e" + sender.getName() + " &freserved the dragon egg for &e" + target.getName());
        send(sender, "&aOnly &f" + target.getName() + " &acan now pick up, break or move the dragon egg.");
        send(sender, "&7Others can't click it, push it with pistons, make it fall or pick it up. Ops (endreset.bypass) still can.");
    }

    // ---------- lock ----------

    private void lock(CommandSender sender, String[] args) {
        long seconds = 0;
        int reasonStart = 1;
        if (args.length > 1) {
            long t = EndReset.parseTime(args[1]);
            if (t > 0) {
                seconds = t;
                reasonStart = 2;
            }
        }
        String reason = String.join(" ", Arrays.copyOfRange(args, Math.min(reasonStart, args.length), args.length));
        plugin.lock(seconds, reason);
        String time = seconds > 0 ? plugin.raw("locked-time", "time", EndReset.time(seconds)) : "";
        Bukkit.broadcast(plugin.prefixed("locked-broadcast", "time", time, "reason", reason));
        send(sender, "&aLocked" + (seconds > 0 ? " for &f" + EndReset.time(seconds) : " until &f/endreset unlock") + "&a. "
            + "&7Ops and &f/endreset allow &7players can still enter.");
    }

    private void allow(CommandSender sender, String[] args, boolean allow) {
        if (args.length < 2) {
            List<String> names = plugin.getAllowed().stream().map(u -> Bukkit.getOfflinePlayer(u).getName()).toList();
            send(sender, "&eAllowed into a locked End: &f" + (names.isEmpty() ? "nobody" : String.join(", ", names)));
            send(sender, "&7/endreset allow <player>, /endreset disallow <player>");
            return;
        }
        OfflinePlayer target = findPlayer(sender, args, "/endreset " + (allow ? "allow" : "disallow") + " <player>");
        if (target == null) {
            return;
        }
        plugin.setAllowed(target.getUniqueId(), allow);
        send(sender, allow ? "&a" + target.getName() + " can now enter the End while it's locked."
            : "&e" + target.getName() + " is no longer allowed in while it's locked.");
        if (!allow && target.getPlayer() != null) {
            plugin.getListener().kickOutIfLocked(target.getPlayer());
        }
    }

    private void hunt(CommandSender sender, String[] args) {
        String mode = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (mode) {
            case "on" -> {
                plugin.startHunt();
                send(sender, "&aEgg hunt on. Every player will be checked once when they next join.");
            }
            case "off" -> {
                plugin.stopHunt();
                send(sender, "&aEgg hunt off.");
            }
            default -> send(sender, "&eEgg hunt: &f" + (plugin.isHuntActive() ? "on" : "off")
                + " &7(" + plugin.getCheckedCount() + " players checked)");
        }
    }

    // ---------- info ----------

    private void status(CommandSender sender) {
        send(sender, "&6EndReset v" + plugin.getPluginMeta().getVersion());
        FightResetter.status(plugin).forEach(line -> send(sender, line));
        if (plugin.isEndLocked()) {
            long left = plugin.lockSecondsLeft();
            send(sender, "&eEnd locked: &cyes" + (left > 0 ? " &7(" + EndReset.time(left) + " left)" : " &7(until unlocked)")
                + (plugin.getLockReason().isEmpty() ? "" : " &7- " + plugin.getLockReason()));
            send(sender, "&eAllowed while locked: &f" + plugin.getAllowed().size() + " &7players");
        } else {
            send(sender, "&eEnd locked: &ano");
        }
        send(sender, "&eEgg hunt: &f" + (plugin.isHuntActive() ? "on" : "off") + " &7(" + plugin.getCheckedCount() + " players checked)");
        send(sender, "&eEgg reserved for: &f" + (plugin.getReservedFor() == null ? "nobody" : plugin.reservedName()));
        if (!plugin.getLastHolder().isEmpty()) {
            send(sender, "&eLast known egg holder: &f" + plugin.getLastHolder() + " &7("
                + new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(plugin.getLastHolderTime())) + ")");
        }
    }

    private void tp(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player) || args.length < 5) {
            return;
        }
        World world = Bukkit.getWorld(args[1]);
        if (world == null) {
            send(sender, "&cNo world " + args[1]);
            return;
        }
        try {
            int x = Integer.parseInt(args[2]);
            int z = Integer.parseInt(args[4]);
            Location to = args[3].equals("~")
                ? world.getHighestBlockAt(x, z).getLocation().add(0.5, 1, 0.5)
                : new Location(world, x + 0.5, Integer.parseInt(args[3]) + 1, z + 0.5);
            player.teleportAsync(to);
        } catch (NumberFormatException e) {
            send(sender, "&cBad coordinates.");
        }
    }

    private void help(CommandSender s, String label) {
        send(s, "&6EndReset v" + plugin.getPluginMeta().getVersion() + " &7- click a command to fill it in");
        line(s, label, "find", "where every egg is (online players + loaded chunks)");
        line(s, label, "deepscan", "also check offline players and unloaded chunks");
        line(s, label, "clear", "remove all eggs + take them from offline players on join");
        line(s, label, "fight", "respawn the dragon so the next kill drops a new egg");
        line(s, label, "all", "clear + fight in one go");
        line(s, label, "give <player>", "hand the egg to a player");
        line(s, label, "reserve <player>", "only this player can take the egg");
        line(s, label, "unreserve", "anyone can take the egg again");
        line(s, label, "lock [time] [reason]", "close the End, e.g. lock 2h Dragon fight at 8pm");
        line(s, label, "unlock [silent]", "open the End (announced)");
        line(s, label, "allow <player>", "let a player into a locked End (disallow to undo)");
        line(s, label, "hunt <on|off>", "toggle the join check");
        line(s, label, "history [lines]", "recent egg log entries");
        line(s, label, "status", "fight, lock, hunt and egg info");
        line(s, label, "reload", "reload config.yml");
    }

    private void line(CommandSender s, String label, String usage, String desc) {
        String base = "/" + label + " " + usage.split(" ")[0];
        s.sendMessage(EndReset.color(" &f/" + label + " " + usage + " &7- " + desc)
            .clickEvent(ClickEvent.suggestCommand(base + (usage.contains(" ") ? " " : "")))
            .hoverEvent(HoverEvent.showText(EndReset.color("&e" + base))));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("endreset.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            return SUBS.stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2) {
            String a = args[1].toLowerCase(Locale.ROOT);
            List<String> options = switch (args[0].toLowerCase(Locale.ROOT)) {
                case "hunt" -> List.of("on", "off", "status");
                case "unlock" -> List.of("silent");
                case "lock" -> List.of("30m", "1h", "2h", "1d");
                case "history" -> List.of("10", "25", "50");
                case "give", "reserve", "allow" -> Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
                case "disallow" -> plugin.getAllowed().stream().map(u -> Bukkit.getOfflinePlayer(u).getName())
                    .filter(n -> n != null).toList();
                default -> List.of();
            };
            return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(a)).toList();
        }
        return List.of();
    }
}
