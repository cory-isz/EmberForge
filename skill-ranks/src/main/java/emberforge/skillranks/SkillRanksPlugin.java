package emberforge.skillranks;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.Statistic;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class SkillRanksPlugin extends JavaPlugin implements Listener {
    private static final int TICKS_PER_MINUTE = 20 * 60;

    private Ranks ranks;
    private File dataFile;
    private boolean loaded;
    private boolean unsaved;
    private ExecutorService writer;
    private DiscordBridge discord;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        ranks = new Ranks(Settings.load(getConfig(), getLogger()::warning));
        dataFile = new File(getDataFolder(), "data.yml");
        try {
            Storage.load(dataFile, ranks);
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().log(Level.SEVERE, "Can't read data.yml, so SkillRanks is off and the file is left as it is.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        loaded = true;
        writer = Executors.newSingleThreadExecutor(r -> new Thread(r, "SkillRanks-save"));
        PluginCommand command = getCommand("rank");
        if (command != null) {
            RankCommand handler = new RankCommand(this, ranks);
            command.setExecutor(handler);
            command.setTabCompleter(handler);
        }
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::saveIfNeeded, 200, 200);
        getServer().getOnlinePlayers().forEach(this::welcome);
        startDiscord();
        warnIfFast();
    }

    @Override
    public void onDisable() {
        stopDiscord();
        if (!loaded) {
            return;
        }
        writer.shutdown();
        try {
            if (!writer.awaitTermination(10, TimeUnit.SECONDS)) {
                getLogger().warning("A save is still running; writing the final one anyway.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        write(Storage.toText(ranks));
    }

    void reload() {
        reloadConfig();
        ranks.settings(Settings.load(getConfig(), getLogger()::warning));
        stopDiscord();
        startDiscord();
        warnIfFast();
    }

    private void warnIfFast() {
        if (ranks.settings().daysToS() < 2) {
            getLogger().warning("With these settings a player can reach S tier in one day. Raise tiers.S or lower points.max-climb-per-day.");
        }
    }

    private void startDiscord() {
        if (!getServer().getPluginManager().isPluginEnabled("DiscordSRV")) {
            return;
        }
        try {
            discord = DiscordSrvBridge.start(this, ranks);
        } catch (RuntimeException | LinkageError e) {
            getLogger().log(Level.WARNING, "The Discord side couldn't start. Ranks still work in game.", e);
        }
    }

    private void stopDiscord() {
        if (discord != null) {
            try {
                discord.close();
            } catch (RuntimeException | LinkageError e) {
                getLogger().log(Level.WARNING, "The Discord side didn't stop cleanly.", e);
            }
            discord = null;
        }
    }

    // ---- saving ----

    /** Call after any change to a player's record. */
    void changed(UUID id) {
        unsaved = true;
        if (discord != null) {
            discord.changed(id);
        }
    }

    private void saveIfNeeded() {
        if (unsaved) {
            unsaved = false;
            ranks.forgetOldKills(System.currentTimeMillis());
            String text = Storage.toText(ranks);
            writer.execute(() -> write(text));
        }
    }

    private void write(String text) {
        try {
            Storage.write(dataFile, text);
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Couldn't save data.yml", e);
        }
    }

    static long today() {
        return LocalDate.now().toEpochDay();
    }

    // ---- events ----

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        welcome(event.getPlayer());
    }

    private void welcome(Player player) {
        boolean isNew = ranks.join(player.getUniqueId(), player.getName(), today());
        changed(player.getUniqueId());
        if (isNew) {
            getServer().getScheduler().runTaskLater(this, () -> {
                if (player.isOnline()) {
                    player.sendMessage(Component.text("You start in ", NamedTextColor.GRAY).append(tierText(Tier.F))
                            .append(Component.text(". Win fights to climb to S. ", NamedTextColor.GRAY))
                            .append(Component.text("/rank help", NamedTextColor.YELLOW)));
                }
            }, 100);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        Settings cfg = ranks.settings();
        if (cfg.ignoredWorlds().contains(victim.getWorld().getName())) {
            return;
        }
        if (killer == null || killer.getUniqueId().equals(victim.getUniqueId())) {
            ranks.otherDeath(victim.getUniqueId(), victim.getName(), today());
            changed(victim.getUniqueId());
            return;
        }
        if (killer.getGameMode() == GameMode.CREATIVE || killer.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        Ranks.Outcome blocked = null;
        if (cfg.blockSameIp() && sameIp(killer, victim)) {
            blocked = Ranks.Outcome.SAME_IP;
        } else if (victim.getStatistic(Statistic.PLAY_ONE_MINUTE) < (long) cfg.minPlaytimeMinutes() * TICKS_PER_MINUTE) {
            blocked = Ranks.Outcome.NEW_PLAYER; // despite its name, the statistic counts ticks
        }
        Ranks.KillResult r = ranks.kill(killer.getUniqueId(), killer.getName(), victim.getUniqueId(), victim.getName(),
                blocked, System.currentTimeMillis(), today());
        changed(killer.getUniqueId());
        changed(victim.getUniqueId());
        if (cfg.showPoints()) {
            killer.sendActionBar(killerLine(r));
            if (r.lost() > 0) {
                victim.sendActionBar(Component.text("-" + shown(r.lost()) + " points", NamedTextColor.RED));
            }
        }
        announce(killer, r.killerBefore(), r.killerAfter());
        announce(victim, r.victimBefore(), r.victimAfter());
    }

    private static boolean sameIp(Player a, Player b) {
        InetSocketAddress x = a.getAddress();
        InetSocketAddress y = b.getAddress();
        return x != null && y != null && x.getAddress() != null && x.getAddress().equals(y.getAddress());
    }

    private static Component killerLine(Ranks.KillResult r) {
        return switch (r.outcome()) {
            case SCORED -> Component.text("+" + shown(r.gained()) + " points", NamedTextColor.GREEN);
            case REPEAT -> Component.text("No points: you killed this player too often today", NamedTextColor.GRAY);
            case SAME_IP -> Component.text("No points: same connection as you", NamedTextColor.GRAY);
            case NEW_PLAYER -> Component.text("No points: that player is too new", NamedTextColor.GRAY);
            case DAILY_LIMIT -> Component.text("You reached today's climb limit", NamedTextColor.GRAY);
        };
    }

    private static String shown(double points) {
        return points < 1 ? "<1" : String.valueOf(Math.round(points));
    }

    private static void announce(Player player, Tier before, Tier after) {
        if (before == after) {
            return;
        }
        boolean up = after.compareTo(before) > 0;
        player.sendMessage(Component.text(up ? "You climbed to " : "You dropped to ", up ? NamedTextColor.GREEN : NamedTextColor.RED)
                .append(tierText(after)));
        if (up) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        }
    }

    static Component tierText(Tier tier) {
        return Component.text(tier + " tier", TextColor.color(tier.color()), TextDecoration.BOLD);
    }
}
