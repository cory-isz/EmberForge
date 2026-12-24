package emberforge.skillranks;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

final class RankCommand implements TabExecutor {
    private static final String ADMIN = "skillranks.admin";
    private static final int PAGE = 10;

    private final SkillRanksPlugin plugin;
    private final Ranks ranks;

    RankCommand(SkillRanksPlugin plugin, Ranks ranks) {
        this.plugin = plugin;
        this.ranks = ranks;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        String first = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        boolean admin = sender.hasPermission(ADMIN);
        switch (first) {
            case "" -> {
                if (sender instanceof Player p) {
                    show(sender, p.getUniqueId());
                } else {
                    error(sender, "From the console, use /rank <player> or /rank top.");
                }
            }
            case "top" -> top(sender, args.length > 1 ? number(args[1]) : 1);
            case "help" -> help(sender, admin);
            case "reload", "set", "reset" -> {
                if (admin) {
                    admin(sender, first, args);
                } else {
                    error(sender, "You don't have permission for that.");
                }
            }
            default -> show(sender, ranks.find(args[0]));
        }
        return true;
    }

    private void show(CommandSender to, UUID id) {
        PlayerStats s = id == null ? null : ranks.get(id);
        if (s == null) {
            error(to, "No rank found for that player. They get one when they join.");
            return;
        }
        Settings cfg = ranks.settings();
        Tier tier = cfg.tier(s.points());
        to.sendMessage(Component.text(s.name() + ": ", NamedTextColor.WHITE).append(SkillRanksPlugin.tierText(tier))
                .append(Component.text(", " + s.shownPoints() + " points, #" + ranks.place(s), NamedTextColor.GRAY)));
        to.sendMessage(Component.text(s.kills() + " kills, " + s.deaths() + " deaths, K/D " + kd(s), NamedTextColor.GRAY));
        if (tier.next() != null) {
            int left = (int) Math.ceil(cfg.thresholds().get(tier.next()) - s.points());
            to.sendMessage(Component.text(left + " more points to ", NamedTextColor.GRAY).append(SkillRanksPlugin.tierText(tier.next())));
        }
    }

    private void top(CommandSender to, int page) {
        List<PlayerStats> all = ranks.top();
        int pages = Math.max(1, (all.size() + PAGE - 1) / PAGE);
        if (page < 1 || page > pages) {
            error(to, "Pick a page from 1 to " + pages + ".");
            return;
        }
        to.sendMessage(Component.text("Top players, page " + page + " of " + pages, NamedTextColor.GOLD));
        for (int i = (page - 1) * PAGE; i < Math.min(all.size(), page * PAGE); i++) {
            PlayerStats s = all.get(i);
            to.sendMessage(Component.text("#" + (i + 1) + " ", NamedTextColor.GRAY)
                    .append(Component.text(s.name() + " ", NamedTextColor.WHITE))
                    .append(SkillRanksPlugin.tierText(ranks.settings().tier(s.points())))
                    .append(Component.text(" " + s.shownPoints() + " points, " + s.kills() + "/" + s.deaths(), NamedTextColor.GRAY)));
        }
    }

    private void help(CommandSender to, boolean admin) {
        Settings cfg = ranks.settings();
        to.sendMessage(Component.text("How ranks work", NamedTextColor.GOLD));
        line(to, "Everyone starts in F tier. Kill players to win points, and lose points when a player kills you.");
        line(to, "Stronger players are worth more. Weak or repeat kills are worth little or nothing.");
        line(to, "You can climb at most " + (int) cfg.maxClimbPerDay() + " points a day.");
        Component tiers = Component.empty();
        for (Tier t : Tier.values()) {
            tiers = tiers.append(SkillRanksPlugin.tierText(t)).append(Component.text(" " + cfg.thresholds().get(t) + "  ", NamedTextColor.GRAY));
        }
        to.sendMessage(tiers);
        line(to, "/rank, /rank <player>, /rank top [page]");
        if (admin) {
            line(to, "Staff: /rank set <player> <points>, /rank reset <player>, /rank reload");
        }
    }

    private void admin(CommandSender to, String action, String[] args) {
        if (action.equals("reload")) {
            plugin.reload();
            done(to, "SkillRanks config reloaded.");
            return;
        }
        boolean set = action.equals("set");
        if (args.length != (set ? 3 : 2)) {
            error(to, set ? "Use /rank set <player> <points>" : "Use /rank reset <player>");
            return;
        }
        UUID id = ranks.find(args[1]);
        if (id == null) {
            error(to, "No rank found for that player.");
            return;
        }
        if (set) {
            int points = number(args[2]);
            if (points < 0) {
                error(to, "Points must be a whole number, 0 or more.");
                return;
            }
            ranks.setPoints(id, points, SkillRanksPlugin.today());
        } else {
            ranks.reset(id, SkillRanksPlugin.today());
        }
        plugin.changed(id);
        PlayerStats s = ranks.get(id);
        done(to, s.name() + " is now " + ranks.settings().tier(s.points()) + " tier with " + s.shownPoints() + " points.");
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        boolean admin = sender.hasPermission(ADMIN);
        Stream<String> names = plugin.getServer().getOnlinePlayers().stream()
                .filter(p -> !(sender instanceof Player viewer) || viewer.canSee(p)).map(Player::getName);
        Stream<String> options = Stream.empty();
        if (args.length == 1) {
            options = Stream.concat(Stream.of("top", "help"), names);
            if (admin) {
                options = Stream.concat(options, Stream.of("set", "reset", "reload"));
            }
        } else if (args.length == 2 && admin && (args[0].equalsIgnoreCase("set") || args[0].equalsIgnoreCase("reset"))) {
            options = names;
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }

    static String kd(PlayerStats s) {
        return String.format(Locale.ROOT, "%.2f", s.kd());
    }

    /** The whole number in the text, or -1. */
    private static int number(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void line(CommandSender to, String text) {
        to.sendMessage(Component.text(text, NamedTextColor.GRAY));
    }

    private static void done(CommandSender to, String text) {
        to.sendMessage(Component.text(text, NamedTextColor.GREEN));
    }

    private static void error(CommandSender to, String text) {
        to.sendMessage(Component.text(text, NamedTextColor.RED));
    }
}
