package emberforge.keyall;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.logging.Level;

public final class KeyAllPlugin extends JavaPlugin implements TabExecutor {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    private static final String ADMIN = "keyall.admin";
    private static final String USE = "keyall.use";

    private final Random random = new Random();
    private WeightedPicker<Reward> picker = new WeightedPicker<>();
    private long intervalMinutes = 60;
    private boolean alignToClock = true;
    private ZoneId zone = ZoneId.systemDefault();
    private int minPlayers = 1;
    private boolean sameForAll;
    private boolean dropWhenFull = true;
    private KeyDrops drops;
    private Set<Long> countdown = Set.of();
    private long nextRunMillis;
    private long lastSecondsLeft;
    private BukkitTask task;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();
        drops = new KeyDrops(this);
        getServer().getPluginManager().registerEvents(drops, this);
        PluginCommand command = getCommand("keyall");
        if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
        }
        startTimer();
    }

    @Override
    public void onDisable() {
        stopTimer();
    }

    private void loadSettings() {
        reloadConfig();
        FileConfiguration config = getConfig();

        long minutes = config.getLong("interval-minutes", 60);
        if (minutes < 1) {
            getLogger().warning("interval-minutes must be 1 or more, using 1.");
            minutes = 1;
        }
        intervalMinutes = minutes;
        alignToClock = config.getBoolean("align-to-clock", true);
        String zoneName = config.getString("timezone", "");
        zone = ZoneId.systemDefault();
        if (zoneName != null && !zoneName.isBlank()) {
            try {
                zone = ZoneId.of(zoneName.trim());
            } catch (DateTimeException e) {
                getLogger().warning("Unknown timezone '" + zoneName + "', using " + zone + ".");
            }
        }
        minPlayers = Math.max(0, config.getInt("min-players", 1));

        String mode = config.getString("mode", "per-player").toLowerCase(Locale.ROOT);
        if (!mode.equals("per-player") && !mode.equals("same-for-all")) {
            getLogger().warning("mode must be per-player or same-for-all, using per-player.");
            mode = "per-player";
        }
        sameForAll = mode.equals("same-for-all");
        dropWhenFull = config.getBoolean("drop-when-full", true);

        Set<Long> warnings = new HashSet<>();
        for (Object value : config.getList("countdown", List.of())) {
            if (value instanceof Number number && number.longValue() > 0) {
                warnings.add(number.longValue());
            }
        }
        countdown = Set.copyOf(warnings);

        WeightedPicker<Reward> rewards = new WeightedPicker<>();
        ConfigurationSection section = config.getConfigurationSection("rewards");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                ConfigurationSection reward = section.getConfigurationSection(id);
                if (reward == null) {
                    continue;
                }
                List<String> commands = reward.getStringList("commands");
                if (commands.isEmpty()) {
                    getLogger().warning("Reward '" + id + "' has no commands, skipping it.");
                    continue;
                }
                Reward entry = new Reward(id, reward.getString("display", id), commands);
                if (!rewards.add(entry, reward.getDouble("chance", 0))) {
                    getLogger().warning("Reward '" + id + "' needs a chance above 0, skipping it.");
                }
            }
        }
        if (rewards.isEmpty()) {
            getLogger().warning("No usable rewards in config.yml, so no keys will be given.");
        }
        picker = rewards;
    }

    private void startTimer() {
        stopTimer();
        scheduleNext(System.currentTimeMillis());
        task = getServer().getScheduler().runTaskTimer(this, this::tick, 20L, 20L);
    }

    private void scheduleNext(long now) {
        if (alignToClock) {
            ZonedDateTime current = ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone);
            nextRunMillis = ClockAlign.next(current, intervalMinutes).toInstant().toEpochMilli();
        } else {
            nextRunMillis = now + intervalMinutes * 60_000L;
        }
        lastSecondsLeft = secondsLeft(now);
    }

    private long secondsLeft(long now) {
        long millis = nextRunMillis - now;
        return millis <= 0 ? 0 : (millis + 999) / 1000;
    }

    private void stopTimer() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        if (now >= nextRunMillis) {
            scheduleNext(now);
            runKeyAll(false);
            return;
        }
        long left = secondsLeft(now);
        // a warning fires when the time left crosses it, so a laggy second can't skip it
        long crossed = -1;
        for (long warning : countdown) {
            if (left <= warning && lastSecondsLeft > warning && warning > crossed) {
                crossed = warning;
            }
        }
        lastSecondsLeft = left;
        if (crossed > 0 && enoughPlayers()) {
            broadcast(message("countdown").replace("%time%", TimeFormat.format(crossed)));
        }
    }

    private boolean enoughPlayers() {
        int online = Bukkit.getOnlinePlayers().size();
        return online > 0 && online >= minPlayers;
    }

    /** Gives the keys. Returns how many players got one. A forced run ignores min-players. */
    private int runKeyAll(boolean forced) {
        if (picker.isEmpty()) {
            getLogger().warning("Keyall skipped: no usable rewards in config.yml.");
            return 0;
        }
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        if (players.isEmpty() || (!forced && players.size() < minPlayers)) {
            return 0;
        }
        // Commands run once per player, so a full inventory can be handled for each of them.
        Reward shared = sameForAll ? picker.pick(random) : null;
        for (Player player : players) {
            if (!player.isOnline()) {
                continue;
            }
            Reward reward = shared != null ? shared : picker.pick(random);
            List<String> commands = reward.commandsFor(player.getName(), player.getUniqueId().toString());
            boolean dropped = drops.give(player, commands, dropWhenFull, this::run);
            String note = message(dropped ? "dropped" : "received");
            send(player, note.replace("%reward%", reward.display()));
        }
        if (shared != null) {
            broadcast(message("broadcast-same").replace("%reward%", shared.display()));
        } else {
            broadcast(message("broadcast"));
        }
        return players.size();
    }

    private void run(List<String> commands) {
        for (String command : commands) {
            try {
                if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command)) {
                    getLogger().warning("Command not found: /" + command);
                }
            } catch (RuntimeException e) {
                getLogger().log(Level.WARNING, "Command failed: /" + command, e);
            }
        }
    }

    private String message(String key) {
        return getConfig().getString("messages." + key, "");
    }

    private void broadcast(String text) {
        if (!text.isEmpty()) {
            Bukkit.broadcast(color(text));
        }
    }

    private void send(CommandSender to, String text) {
        if (!text.isEmpty()) {
            to.sendMessage(color(text));
        }
    }

    private static Component color(String text) {
        return LEGACY.deserialize(text);
    }

    private static String percent(double value) {
        String text = String.format(Locale.ROOT, "%.1f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "time" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "time" -> {
                if (!check(sender, USE)) return true;
                send(sender, message("time").replace("%time%", TimeFormat.format(secondsLeft(System.currentTimeMillis()))));
            }
            case "chances" -> {
                if (!check(sender, USE)) return true;
                if (picker.isEmpty()) {
                    send(sender, "&cNo rewards are set up.");
                    return true;
                }
                for (Reward reward : picker.items()) {
                    send(sender, "&7- " + reward.display() + "&7: &f" + percent(picker.percent(reward)) + "%");
                }
            }
            case "now" -> {
                if (!check(sender, ADMIN)) return true;
                int given = runKeyAll(true);
                send(sender, "&aKeyall done, " + given + " player(s) got a key.");
            }
            case "reload" -> {
                if (!check(sender, ADMIN)) return true;
                loadSettings();
                startTimer();
                send(sender, "&aKeyAll reloaded with " + picker.size() + " reward(s). Next keyall in "
                        + TimeFormat.format(secondsLeft(System.currentTimeMillis())) + ".");
            }
            default -> send(sender, "&eUsage: /" + label + " <time|chances|now|reload>");
        }
        return true;
    }

    private boolean check(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return true;
        }
        send(sender, "&cYou don't have permission to do that.");
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        List<String> options = new ArrayList<>(List.of("time", "chances"));
        if (sender.hasPermission(ADMIN)) {
            options.add("now");
            options.add("reload");
        }
        String typed = args[0].toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.startsWith(typed)).toList();
    }
}
