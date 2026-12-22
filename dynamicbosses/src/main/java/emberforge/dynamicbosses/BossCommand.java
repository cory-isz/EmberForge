package emberforge.dynamicbosses;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class BossCommand implements TabExecutor {

    private static final List<String> SUBS = List.of("info", "claim", "spawn", "kill", "reload", "log", "gui");

    private final DynamicBosses plugin;

    BossCommand(DynamicBosses plugin) {
        this.plugin = plugin;
    }

    private static void say(CommandSender to, String text, NamedTextColor color) {
        to.sendMessage(Component.text(text, color));
    }

    private static void good(CommandSender to, String text) {
        say(to, text, NamedTextColor.GREEN);
    }

    private static void bad(CommandSender to, String text) {
        say(to, text, NamedTextColor.RED);
    }

    private static boolean may(CommandSender s, String sub) {
        return s.hasPermission("dynamicbosses." + sub);
    }

    @Override
    public boolean onCommand(CommandSender s, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "info" : args[0].toLowerCase(Locale.ROOT);
        if (!SUBS.contains(sub)) {
            bad(s, "Usage: /" + label + " <" + String.join("|", SUBS.stream().filter(x -> may(s, x)).toList()) + ">");
            return true;
        }
        if (!may(s, sub)) {
            plugin.messages().send(s, "no-permission");
            return true;
        }
        switch (sub) {
            case "info" -> info(s);
            case "claim" -> claim(s);
            case "spawn" -> spawn(s, label, args);
            case "kill" -> kill(s);
            case "reload" -> {
                List<String> problems = plugin.reload();
                if (problems.isEmpty()) good(s, "Reloaded.");
                else bad(s, "Reloaded with " + problems.size() + " problem(s), see the console. First: " + problems.getFirst());
            }
            case "gui" -> {
                if (s instanceof Player p) plugin.gui().open(p);
                else bad(s, "Only players can open the menu.");
            }
            case "log" -> {
                List<String> lines = plugin.manager().history();
                if (lines.isEmpty()) say(s, "Nothing has happened yet.", NamedTextColor.GRAY);
                lines.forEach(l -> say(s, l, NamedTextColor.GRAY));
            }
            default -> throw new IllegalStateException(sub);
        }
        return true;
    }

    private void info(CommandSender s) {
        Messages m = plugin.messages();
        Boss b = plugin.manager().boss();
        if (b == null) {
            if (plugin.manager().searching()) m.send(s, "info.searching");
            else if (!plugin.settings().scheduleEnabled()) m.send(s, "info.none");
            else {
                long min = Math.max(0, (plugin.manager().nextSpawn() - System.currentTimeMillis()) / 60_000);
                m.send(s, "info.next", Messages.with("time", (min >= 60 ? min / 60 + "h " : "") + min % 60 + "min"));
            }
            return;
        }
        Component line = m.get("info.boss", Messages.with("boss", b.def().name()), Messages.with("health", Math.round(b.health())),
            Messages.with("max", Math.round(b.maxHealth())), b.place(), Messages.with("direction", s instanceof Player p ? plugin.manager().direction(p, b) : b.worldName()));
        if (may(s, "coords")) line = line.append(Component.text(" [" + b.where() + (b.hasBody() ? "" : ", chunk not loaded") + "]", NamedTextColor.GRAY));
        s.sendMessage(line);
    }

    private void claim(CommandSender s) {
        if (!(s instanceof Player p)) {
            bad(s, "Only players can claim loot.");
            return;
        }
        if (plugin.loot().waiting(p.getUniqueId()) == 0) plugin.messages().send(s, "loot.none");
        else if (p.isDead()) plugin.messages().send(s, "loot.dead");
        else plugin.loot().deliver(p);
    }

    private void kill(CommandSender s) {
        Boss b = plugin.manager().boss();
        if (b == null) {
            bad(s, "There is no boss right now.");
            return;
        }
        plugin.manager().end(b.def().id() + " was removed by " + s.getName(), true);
        good(s, "Boss removed. No loot was given.");
    }

    private void spawn(CommandSender s, String label, String[] args) {
        BossDef def = args.length < 2 ? null : plugin.bosses().get(args[1].toLowerCase(Locale.ROOT));
        if (def == null) {
            bad(s, "Usage: /" + label + " spawn <" + String.join("|", plugin.bosses().keySet()) + "> [here|natural|<x> <y> <z> [world]]");
            return;
        }
        if (plugin.manager().boss() != null || plugin.manager().searching()) {
            bad(s, "There is already a boss, or one is about to appear.");
            return;
        }
        String how = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : s instanceof Player ? "here" : "natural";
        if (how.equals("natural")) {
            if (SpotFinder.anchors(plugin.settings()).isEmpty()) {
                bad(s, "Nobody is online in a boss world, so there is nothing to spawn near. Use coordinates instead.");
                return;
            }
            say(s, "Looking for a good spot...", NamedTextColor.GRAY);
            plugin.manager().spawnNaturally(def, r -> tell(s, r));
            return;
        }
        Location at;
        if (how.equals("here")) {
            if (!(s instanceof Player p)) {
                bad(s, "Only players can use 'here'.");
                return;
            }
            at = p.getLocation();
        } else at = coordinates(s, args);
        if (at == null) return;
        if (at.getWorld().getDifficulty() == org.bukkit.Difficulty.PEACEFUL) {
            bad(s, "Bosses can't live in a peaceful world.");
            return;
        }
        if (!at.getWorld().getWorldBorder().isInside(at)) {
            bad(s, "That is outside the world border.");
            return;
        }
        if (plugin.protection().isNearProtected(at)) {
            bad(s, "That is in or next to a protected region or claim.");
            return;
        }
        tell(s, plugin.manager().spawnAt(def, at));
    }

    private Location coordinates(CommandSender s, String[] args) {
        World w = args.length > 5 ? Bukkit.getWorld(args[5]) : s instanceof Player p ? p.getWorld() : Bukkit.getWorlds().getFirst();
        if (args.length < 5 || w == null) {
            bad(s, w == null ? "No such world." : "Give x, y and z.");
            return null;
        }
        try {
            Location at = new Location(w, Double.parseDouble(args[2]), Double.parseDouble(args[3]), Double.parseDouble(args[4]));
            if (at.isFinite() && Math.abs(at.getX()) < 3e7 && Math.abs(at.getZ()) < 3e7 && at.getY() >= w.getMinHeight() && at.getY() < w.getMaxHeight()) return at;
        } catch (NumberFormatException e) {
            // same message
        }
        bad(s, "Those are not valid coordinates.");
        return null;
    }

    private static void tell(CommandSender s, BossManager.SpawnResult r) {
        switch (r) {
            case OK -> good(s, "The boss has appeared.");
            case ALREADY_ONE -> bad(s, "There is already a boss.");
            case NO_SPOT -> bad(s, "No good spot was found. Try again, or use 'here'.");
            case BLOCKED -> bad(s, "Another plugin stopped the mob from spawning there.");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command command, String label, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 1) SUBS.stream().filter(x -> may(s, x)).forEach(options::add);
        else if (args[0].equalsIgnoreCase("spawn") && may(s, "spawn")) {
            if (args.length == 2) options.addAll(plugin.bosses().keySet());
            else if (args.length == 3) options.addAll(s instanceof Player ? List.of("here", "natural") : List.of("natural"));
            else if (args.length == 6) Bukkit.getWorlds().forEach(w -> options.add(w.getName()));
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }
}
