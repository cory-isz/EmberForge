package emberforge.skillranks;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.api.Subscribe;
import github.scarsz.discordsrv.api.commands.PluginSlashCommand;
import github.scarsz.discordsrv.api.commands.SlashCommand;
import github.scarsz.discordsrv.api.commands.SlashCommandProvider;
import github.scarsz.discordsrv.api.events.AccountLinkedEvent;
import github.scarsz.discordsrv.api.events.AccountUnlinkedEvent;
import github.scarsz.discordsrv.api.events.DiscordReadyEvent;
import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.Permission;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Guild;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Member;
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Role;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.SlashCommandEvent;
import github.scarsz.discordsrv.dependencies.jda.api.exceptions.ErrorResponseException;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.OptionMapping;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.OptionType;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.build.CommandData;
import github.scarsz.discordsrv.dependencies.jda.api.requests.ErrorResponse;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * Leaderboard, /stats and tier roles through DiscordSRV's own bot. Waiting on Discord happens on
 * this class's own thread, never on the server's.
 */
public class DiscordSrvBridge implements DiscordBridge, SlashCommandProvider {
    private final Plugin plugin;
    private final Ranks ranks;
    private final Settings cfg;
    private final File stateFile;
    private final YamlConfiguration state;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "SkillRanks-discord");
        t.setDaemon(true);
        return t;
    });
    private final Set<UUID> toSync = ConcurrentHashMap.newKeySet();
    /** Discord accounts that were just unlinked and lose their tier role. */
    private final Set<String> toStrip = ConcurrentHashMap.newKeySet();
    private final Set<String> warned = ConcurrentHashMap.newKeySet();
    private volatile boolean ready;
    private String lastBoard = "";

    DiscordSrvBridge(Plugin plugin, Ranks ranks, File stateFile) {
        this.plugin = plugin;
        this.ranks = ranks;
        this.cfg = ranks.settings();
        this.stateFile = stateFile;
        this.state = YamlConfiguration.loadConfiguration(stateFile);
    }

    static DiscordSrvBridge start(Plugin plugin, Ranks ranks) {
        DiscordSrvBridge bridge = new DiscordSrvBridge(plugin, ranks, new File(plugin.getDataFolder(), "discord-state.yml"));
        DiscordSRV.api.addSlashCommandProvider(bridge);
        DiscordSRV.api.subscribe(bridge);
        if (DiscordSRV.isReady) { // after /rank reload; at startup DiscordSRV registers /stats itself
            DiscordSRV.api.updateSlashCommands();
            bridge.begin();
        }
        return bridge;
    }

    @Subscribe
    public void onReady(DiscordReadyEvent event) {
        begin();
    }

    private synchronized void begin() {
        if (ready || worker.isShutdown()) {
            return;
        }
        ready = true;
        toSync.addAll(ranks.all().keySet());
        if (cfg.rolesEnabled()) {
            worker.scheduleWithFixedDelay(() -> safely("tier roles", this::syncRoles), 2, 5, TimeUnit.SECONDS);
        }
        if (!cfg.leaderboardChannel().isEmpty()) {
            worker.scheduleWithFixedDelay(() -> safely("the leaderboard", this::updateBoard), 3, cfg.leaderboardSeconds(), TimeUnit.SECONDS);
        }
        plugin.getLogger().info("Connected to DiscordSRV: /stats on, leaderboard " + (cfg.leaderboardChannel().isEmpty() ? "off" : "on")
                + ", tier roles " + (cfg.rolesEnabled() ? "on" : "off") + ".");
    }

    @Override
    public synchronized void close() {
        worker.shutdownNow();
        DiscordSRV.api.unsubscribe(this);
        DiscordSRV.api.removeSlashCommandProvider(this);
    }

    @Override
    public void changed(UUID player) {
        if (cfg.rolesEnabled()) {
            toSync.add(player);
        }
    }

    /** Keeps the timers alive: an error is logged once and the job runs again next time. */
    private void safely(String what, Runnable job) {
        try {
            job.run();
        } catch (RuntimeException e) {
            if (!worker.isShutdown()) {
                warnOnce("Discord problem with " + what + ": " + e.getMessage());
            }
        }
    }

    private void warnOnce(String text) {
        if (warned.add(text)) {
            plugin.getLogger().warning(text);
        }
    }

    // ---- /stats ----

    @Override
    public Set<PluginSlashCommand> getSlashCommands() {
        return Set.of(new PluginSlashCommand(plugin, new CommandData("stats", "See a player's tier, kills and deaths")
                .addOption(OptionType.STRING, "player", "Minecraft name (leave empty for yourself)", false)));
    }

    @SlashCommand(path = "stats")
    public void onStats(SlashCommandEvent event) {
        OptionMapping option = event.getOption("player");
        UUID id;
        if (option != null) {
            id = ranks.find(option.getAsString().trim());
        } else {
            id = DiscordSRV.getPlugin().getAccountLinkManager().getUuid(event.getUser().getId());
            if (id == null) {
                event.reply("Your Discord isn't linked yet. Type /discord link in Minecraft, or use /stats with a player name.")
                        .setEphemeral(true).queue();
                return;
            }
        }
        PlayerStats stats = id == null ? null : ranks.get(id);
        if (stats == null) {
            event.reply("No rank found for that player. They get one when they join the server.").setEphemeral(true).queue();
            return;
        }
        event.replyEmbeds(card(stats)).queue();
    }

    MessageEmbed card(PlayerStats s) {
        Tier tier = cfg.tier(s.points());
        StringBuilder text = new StringBuilder("**" + tier + " tier**, " + s.shownPoints() + " points, #" + ranks.place(s)
                + "\n" + s.kills() + " kills, " + s.deaths() + " deaths, K/D " + RankCommand.kd(s));
        if (tier.next() != null) {
            text.append("\n").append((int) Math.ceil(cfg.thresholds().get(tier.next()) - s.points()))
                    .append(" more points to ").append(tier.next()).append(" tier");
        }
        return new EmbedBuilder().setTitle(plain(s.name())).setDescription(text).setColor(tier.color()).build();
    }

    // ---- leaderboard ----

    /** Every tier from S to F with its players' names and kills, most kills first. */
    String boardText() {
        Map<Tier, List<PlayerStats>> groups = new EnumMap<>(Tier.class);
        for (PlayerStats s : ranks.top()) {
            groups.computeIfAbsent(cfg.tier(s.points()), t -> new ArrayList<>()).add(s);
        }
        groups.values().forEach(g -> g.sort(Comparator.comparingInt(PlayerStats::kills).reversed()));
        int perTier = cfg.playersPerTier();
        String text = boardText(groups, perTier);
        while (text.length() > MessageEmbed.DESCRIPTION_MAX_LENGTH && perTier > 1) {
            text = boardText(groups, --perTier); // Discord allows only so much text in one message
        }
        return text;
    }

    private static String boardText(Map<Tier, List<PlayerStats>> groups, int perTier) {
        StringBuilder text = new StringBuilder();
        Tier[] tiers = Tier.values();
        for (int i = tiers.length - 1; i >= 0; i--) {
            List<PlayerStats> group = groups.getOrDefault(tiers[i], List.of());
            text.append(text.isEmpty() ? "" : "\n").append("**").append(tiers[i]).append("**\n");
            if (group.isEmpty()) {
                text.append("Nobody yet\n");
            }
            for (PlayerStats s : group.subList(0, Math.min(perTier, group.size()))) {
                text.append(plain(s.name())).append(" · ").append(s.kills()).append(s.kills() == 1 ? " kill\n" : " kills\n");
            }
            if (group.size() > perTier) {
                text.append("+").append(group.size() - perTier).append(" more\n");
            }
        }
        return text.toString();
    }

    /** Stops Discord from turning characters in a name, like underscores, into formatting. */
    private static String plain(String name) {
        return name.replaceAll("([\\\\_*~`|>#])", "\\\\$1");
    }

    void updateBoard() {
        String text = boardText();
        if (text.equals(lastBoard)) {
            return;
        }
        TextChannel channel = channel(cfg.leaderboardChannel());
        if (channel == null) {
            warnOnce("The leaderboard channel wasn't found. Check discord.leaderboard.channel-id and that the bot can see the channel.");
            return;
        }
        MessageEmbed embed = new EmbedBuilder().setTitle("Player ranks").setDescription(text).setColor(Tier.S.color()).build();
        String messageId = channel.getId().equals(state.getString("board.channel")) ? state.getString("board.message") : null;
        if (messageId != null) {
            try {
                channel.editMessageEmbedsById(messageId, embed).complete();
                lastBoard = text;
                return;
            } catch (ErrorResponseException e) {
                if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE) {
                    throw e;
                } // someone deleted it, so post a new one
            }
        }
        String id = channel.sendMessageEmbeds(embed).complete().getId();
        state.set("board.channel", channel.getId());
        state.set("board.message", id);
        saveState();
        lastBoard = text;
    }

    TextChannel channel(String id) {
        return DiscordSRV.getPlugin().getJda().getTextChannelById(id);
    }

    // ---- roles ----

    private void syncRoles() {
        if (toSync.isEmpty() && toStrip.isEmpty()) {
            return;
        }
        Guild guild = DiscordSRV.getPlugin().getMainGuild();
        if (guild == null) {
            return;
        }
        Map<Tier, Role> roles = tierRoles(guild);
        if (roles == null) {
            return;
        }
        for (String discordId : List.copyOf(toStrip)) {
            toStrip.remove(discordId);
            safely("removing a tier role", () -> apply(guild, discordId, null, roles));
        }
        List<UUID> batch = List.copyOf(toSync);
        Map<UUID, String> linked = DiscordSRV.getPlugin().getAccountLinkManager().getManyDiscordIds(new HashSet<>(batch));
        for (UUID id : batch) {
            toSync.remove(id); // before reading the record, so a change made right now is queued again
            PlayerStats stats = ranks.get(id);
            String discordId = linked.get(id);
            if (stats != null && discordId != null) {
                safely("a member's tier role", () -> apply(guild, discordId, cfg.tier(stats.points()), roles));
            }
        }
    }

    /** Finds or creates the six roles, or returns null if the bot isn't allowed to manage them. */
    Map<Tier, Role> tierRoles(Guild guild) {
        if (!guild.getSelfMember().hasPermission(Permission.MANAGE_ROLES)) {
            warnOnce("The bot needs the Manage Roles permission in Discord before it can give tier roles.");
            return null;
        }
        Map<Tier, Role> roles = new EnumMap<>(Tier.class);
        Tier[] tiers = Tier.values();
        for (int i = tiers.length - 1; i >= 0; i--) { // S first, because Discord puts each new role at the bottom
            Tier tier = tiers[i];
            String name = cfg.roleName().replace("%tier%", tier.name());
            String saved = state.getString("roles." + tier);
            Role role = saved == null ? null : guild.getRoleById(saved);
            if (role == null) {
                role = guild.getRolesByName(name, false).stream().findFirst().orElse(null);
            }
            if (role == null) {
                role = guild.createRole().setName(name).setColor(tier.color()).setPermissions(0L).complete();
            }
            if (role.hasPermission(Permission.ADMINISTRATOR) || !guild.getSelfMember().canInteract(role)) {
                warnOnce("Can't use the Discord role \"" + role.getName() + "\": it is above the bot's own role or is an admin role.");
                return null;
            }
            if (!role.getId().equals(saved)) {
                state.set("roles." + tier, role.getId());
                saveState();
            }
            roles.put(tier, role);
        }
        return roles;
    }

    /** Gives the member the role for this tier (null for none) and takes the other tier roles away. */
    void apply(Guild guild, String discordId, Tier tier, Map<Tier, Role> roles) {
        Member member;
        try {
            member = guild.retrieveMemberById(discordId).complete();
        } catch (ErrorResponseException e) {
            if (e.getErrorResponse() == ErrorResponse.UNKNOWN_MEMBER || e.getErrorResponse() == ErrorResponse.UNKNOWN_USER) {
                return; // linked, but not in the Discord server
            }
            throw e;
        }
        Role wanted = tier == null ? null : roles.get(tier);
        List<Role> has = member.getRoles();
        Collection<Role> add = wanted == null || has.contains(wanted) ? List.of() : List.of(wanted);
        Collection<Role> remove = new ArrayList<>(roles.values());
        remove.remove(wanted);
        remove.retainAll(has);
        if (!add.isEmpty() || !remove.isEmpty()) {
            guild.modifyMemberRoles(member, add, remove).complete();
        }
    }

    @Subscribe
    public void onLink(AccountLinkedEvent event) {
        if (cfg.rolesEnabled()) {
            toStrip.remove(event.getUser().getId());
            toSync.add(event.getPlayer().getUniqueId());
        }
    }

    @Subscribe
    public void onUnlink(AccountUnlinkedEvent event) {
        if (cfg.rolesEnabled()) {
            toStrip.add(event.getDiscordId());
        }
    }

    private void saveState() {
        try {
            Storage.write(stateFile, state.saveToString());
        } catch (IOException e) {
            plugin.getLogger().warning("Couldn't save discord-state.yml: " + e.getMessage());
        }
    }
}
