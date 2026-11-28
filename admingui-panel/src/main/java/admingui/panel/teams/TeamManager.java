package admingui.panel.teams;

import admingui.panel.extras.FeatureManager;
import admingui.panel.hooks.VaultHook;
import admingui.panel.text.Messages;
import admingui.panel.text.Text;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * All team rules live here: every action checks permissions, sends the player a message and saves.
 * Main thread only.
 */
public final class TeamManager {
   private static final Pattern HEX = Pattern.compile("#[0-9a-fA-F]{6}");
   private static TeamManager instance;

   private final JavaPlugin plugin;
   private final TeamStore store;
   private final Map<UUID, Team> teams = java.util.Collections.synchronizedMap(new LinkedHashMap<>());
   // Read from the async chat thread, so these two are concurrent maps.
   private final Map<UUID, UUID> teamByPlayer = new java.util.concurrent.ConcurrentHashMap<>();
   /** player -> (team -> invite expiry millis) */
   private final Map<UUID, Map<UUID, Long>> invites = new HashMap<>();
   /** team that was asked -> teams asking to ally */
   private final Map<UUID, Map<UUID, Long>> allyRequests = new HashMap<>();
   private final Map<UUID, ChatMode> chatModes = new java.util.concurrent.ConcurrentHashMap<>();
   private final Map<UUID, Warmup> warmups = new HashMap<>();
   private BukkitTask autosave;
   private boolean dirty;

   public enum ChatMode {
      PUBLIC,
      TEAM,
      ALLY
   }

   record Warmup(BukkitTask task, Location start) {
   }

   /** Marks an inventory as a team chest so the listener can save it when closed. */
   public record ChestHolder(UUID teamId) implements InventoryHolder {
      @Override
      public Inventory getInventory() {
         TeamManager manager = TeamManager.get();
         Team team = manager == null ? null : manager.teams.get(this.teamId);
         return team == null ? null : team.chest;
      }
   }

   public TeamManager(JavaPlugin plugin) {
      this.plugin = plugin;
      this.store = new TeamStore(plugin);
      instance = this;
   }

   /** The running manager, or null if teams are disabled. */
   public static TeamManager get() {
      return instance;
   }

   public void load() {
      this.teams.clear();
      this.teamByPlayer.clear();
      for (TeamStore.Loaded loaded : this.store.load()) {
         Team team = loaded.team();
         this.teams.put(team.id(), team);
         for (UUID member : team.members().keySet()) {
            this.teamByPlayer.put(member, team.id());
         }
         team.chest = this.newChest(team, loaded.chest());
      }
      // drop relations pointing at teams that no longer exist
      for (Team team : this.teams.values()) {
         team.alliesMutable().removeIf(id -> !this.teams.containsKey(id));
         team.enemiesMutable().removeIf(id -> !this.teams.containsKey(id));
      }
      this.plugin.getLogger().info("Loaded " + this.teams.size() + " team(s).");
   }

   public void save() {
      this.dirty = false;
      this.store.save(this.teams.values());
   }

   /** For frequent small changes (XP, kill counts): saved by the autosave timer instead of right away. */
   void markDirty() {
      this.dirty = true;
   }

   /** Starts the autosave timer. */
   public void start() {
      this.autosave = Bukkit.getScheduler().runTaskTimer(this.plugin, () -> {
         if (this.dirty) {
            this.save();
         }
      }, 600L, 600L);
   }

   public void shutdown() {
      if (this.autosave != null) {
         this.autosave.cancel();
      }
      for (Warmup warmup : this.warmups.values()) {
         warmup.task().cancel();
      }
      this.warmups.clear();
      for (Team team : this.teams.values()) {
         if (team.chest != null) {
            for (HumanEntity viewer : new ArrayList<>(team.chest.getViewers())) {
               viewer.closeInventory();
            }
         }
      }
      this.save();
      if (instance == this) {
         instance = null;
      }
   }

   FileConfiguration config() {
      return this.plugin.getConfig();
   }

   JavaPlugin plugin() {
      return this.plugin;
   }

   // ---------------------------------------------------------------- lookups

   public Team teamOf(UUID player) {
      UUID id = this.teamByPlayer.get(player);
      return id == null ? null : this.teams.get(id);
   }

   public Team team(UUID id) {
      return id == null ? null : this.teams.get(id);
   }

   public Team byName(String name) {
      if (name == null) {
         return null;
      }
      for (Team team : this.teams.values()) {
         if (team.name().equalsIgnoreCase(name)) {
            return team;
         }
      }
      return null;
   }

   public Collection<Team> all() {
      return this.teams.values();
   }

   public static String nameOf(UUID player) {
      OfflinePlayer offline = Bukkit.getOfflinePlayer(player);
      return offline.getName() == null ? player.toString().substring(0, 8) : offline.getName();
   }

   private UUID memberByName(Team team, String name) {
      for (UUID member : team.members().keySet()) {
         if (nameOf(member).equalsIgnoreCase(name)) {
            return member;
         }
      }
      return null;
   }

   public List<Player> onlineMembers(Team team) {
      List<Player> out = new ArrayList<>();
      for (UUID member : team.members().keySet()) {
         Player player = Bukkit.getPlayer(member);
         if (player != null) {
            out.add(player);
         }
      }
      return out;
   }

   /** {@code [TAG]} in the team's color, as MiniMessage. */
   public String tagMini(Team team) {
      return "<" + team.color() + ">[" + team.tag() + "]</" + team.color() + ">";
   }

   /** The team tag as old-style § text, for chat formats that still use it. */
   public String tagLegacy(Team team) {
      return LegacyComponentSerializer.legacySection().serialize(Text.parse(this.tagMini(team)));
   }

   public boolean allied(Team a, Team b) {
      return a != null && b != null && a.allies().contains(b.id());
   }

   // ---------------------------------------------------------------- levels and limits

   /** XP needed to go from {@code level} to {@code level + 1}. */
   public long xpForLevel(int level) {
      double base = this.config().getDouble("teams.levels.base-xp", 500.0);
      double growth = this.config().getDouble("teams.levels.growth", 1.25);
      return Math.round(base * Math.pow(growth, Math.max(0, level - 1)));
   }

   public int level(Team team) {
      int max = this.config().getInt("teams.levels.max-level", 50);
      long xp = team.xp();
      int level = 1;
      while (level < max) {
         long need = this.xpForLevel(level);
         if (xp < need) {
            break;
         }
         xp -= need;
         level++;
      }
      return level;
   }

   /** XP earned toward the next level, and the amount needed. */
   public long[] levelProgress(Team team) {
      long xp = team.xp();
      int level = 1;
      int max = this.config().getInt("teams.levels.max-level", 50);
      while (level < max && xp >= this.xpForLevel(level)) {
         xp -= this.xpForLevel(level);
         level++;
      }
      return new long[]{xp, level >= max ? 0L : this.xpForLevel(level)};
   }

   public int maxMembers(Team team) {
      return this.config().getInt("teams.max-members", 8) + team.upgrade(TeamUpgrade.MEMBERS) * TeamUpgrade.MEMBERS.perLevel(this.config());
   }

   public int chestRows(Team team) {
      return Math.max(1, Math.min(6, this.config().getInt("teams.chest-rows", 2) + team.upgrade(TeamUpgrade.CHEST) * TeamUpgrade.CHEST.perLevel(this.config())));
   }

   /** Adds XP (boosted by the XP upgrade) and tells the team about level-ups. */
   public void addXp(Team team, long amount) {
      if (amount <= 0L) {
         return;
      }
      int before = this.level(team);
      long boosted = Math.round(amount * (1.0 + team.upgrade(TeamUpgrade.XP_BOOST) * TeamUpgrade.XP_BOOST.perLevel(this.config()) / 100.0));
      team.xp(team.xp() + boosted);
      int after = this.level(team);
      if (after > before) {
         this.broadcast(team, "teams.level-up", "level", String.valueOf(after));
         this.save();
      } else {
         this.markDirty();
      }
   }

   void recordKill(Team killer, Team victim) {
      if (killer != null) {
         killer.kills(killer.kills() + 1);
      }
      if (victim != null) {
         victim.deaths(victim.deaths() + 1);
      }
      this.markDirty();
   }

   // ---------------------------------------------------------------- messaging

   public void broadcast(Team team, String key, String... placeholders) {
      for (Player player : this.onlineMembers(team)) {
         Messages.send(player, key, placeholders);
      }
   }

   public ChatMode chatMode(UUID player) {
      return this.chatModes.getOrDefault(player, ChatMode.PUBLIC);
   }

   public void setChatMode(Player player, ChatMode mode) {
      if (mode != ChatMode.PUBLIC && this.teamOf(player.getUniqueId()) == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      if (mode == ChatMode.PUBLIC) {
         this.chatModes.remove(player.getUniqueId());
      } else {
         this.chatModes.put(player.getUniqueId(), mode);
      }
      Messages.send(player, "teams.chat-mode", "mode", Messages.raw("teams.chat-modes." + mode.name().toLowerCase(Locale.ROOT)));
   }

   /** Sends {@code message} to the sender's team (and allies, if {@code ally}). Main thread. */
   public void chat(Player sender, String message, boolean ally) {
      Team team = this.teamOf(sender.getUniqueId());
      if (team == null) {
         Messages.send(sender, "teams.not-in-team");
         return;
      }

      String format = Messages.raw(ally ? "teams.ally-chat-format" : "teams.chat-format");
      Component line = Text.parse(format, "!tag", this.tagMini(team), "team", team.name(), "player", sender.getName(),
         "!role", Messages.raw("teams.roles." + team.role(sender.getUniqueId()).key()), "message", message);

      List<Team> audience = new ArrayList<>();
      audience.add(team);
      if (ally) {
         for (UUID allyId : team.allies()) {
            Team other = this.teams.get(allyId);
            if (other != null) {
               audience.add(other);
            }
         }
      }
      for (Team target : audience) {
         for (Player player : this.onlineMembers(target)) {
            player.sendMessage(line);
         }
      }
      Bukkit.getConsoleSender().sendMessage(line);
      for (Player spy : Bukkit.getOnlinePlayers()) {
         if (spy.hasPermission("adminpanel.teams.spy") && audience.stream().noneMatch(t -> t.members().containsKey(spy.getUniqueId()))) {
            spy.sendMessage(Messages.get("teams.spy-prefix").append(line));
         }
      }
   }

   // ---------------------------------------------------------------- create / disband / membership

   private String validateName(String name) {
      int min = this.config().getInt("teams.name.min-length", 3);
      int max = this.config().getInt("teams.name.max-length", 16);
      if (name == null || name.length() < min || name.length() > max || !name.matches("[A-Za-z0-9_]+")) {
         return "teams.invalid-name";
      }
      for (String blocked : this.config().getStringList("teams.name.blocked")) {
         if (name.toLowerCase(Locale.ROOT).contains(blocked.toLowerCase(Locale.ROOT))) {
            return "teams.name-blocked";
         }
      }
      return this.byName(name) != null ? "teams.name-taken" : null;
   }

   private String validateTag(String tag) {
      int max = this.config().getInt("teams.tag.max-length", 5);
      if (tag == null || tag.isEmpty() || tag.length() > max || !tag.matches("[A-Za-z0-9]+")) {
         return "teams.invalid-tag";
      }
      for (Team team : this.teams.values()) {
         if (team.tag().equalsIgnoreCase(tag)) {
            return "teams.tag-taken";
         }
      }
      return null;
   }

   public void create(Player player, String name, String tag) {
      if (!player.hasPermission("adminpanel.teams.create")) {
         Messages.send(player, "no-permission");
         return;
      }
      if (this.teamOf(player.getUniqueId()) != null) {
         Messages.send(player, "teams.already-in-team");
         return;
      }
      String nameError = this.validateName(name);
      if (nameError != null) {
         Messages.send(player, nameError, "name", name == null ? "" : name,
            "min", String.valueOf(this.config().getInt("teams.name.min-length", 3)), "max", String.valueOf(this.config().getInt("teams.name.max-length", 16)));
         return;
      }
      String finalTag = tag == null || tag.isEmpty() ? name.substring(0, Math.min(name.length(), this.config().getInt("teams.tag.max-length", 5))).toUpperCase(Locale.ROOT) : tag;
      String tagError = this.validateTag(finalTag);
      if (tagError != null) {
         Messages.send(player, tagError, "tag", finalTag, "max", String.valueOf(this.config().getInt("teams.tag.max-length", 5)));
         return;
      }

      double cost = this.config().getDouble("teams.create-cost", 0.0);
      if (cost > 0.0 && !player.hasPermission("adminpanel.teams.free")) {
         if (!VaultHook.available()) {
            Messages.send(player, "teams.no-economy");
            return;
         }
         if (!VaultHook.withdraw(player, cost)) {
            Messages.send(player, "teams.cannot-afford", "cost", VaultHook.format(cost));
            return;
         }
      }

      Team team = new Team(UUID.randomUUID(), name, finalTag, System.currentTimeMillis());
      team.color(this.config().getString("teams.default-color", "gray"));
      team.membersMutable().put(player.getUniqueId(), TeamRole.OWNER);
      team.chest = this.newChest(team, new ItemStack[0]);
      this.teams.put(team.id(), team);
      this.teamByPlayer.put(player.getUniqueId(), team.id());
      this.invites.remove(player.getUniqueId());
      this.save();
      Messages.send(player, "teams.created", "team", name, "tag", finalTag);
      if (this.config().getBoolean("teams.announce-create", true)) {
         for (Player online : Bukkit.getOnlinePlayers()) {
            if (online != player) {
               Messages.send(online, "teams.created-broadcast", "team", name, "player", player.getName());
            }
         }
      }
   }

   public void disband(Player player) {
      Team team = this.teamOf(player.getUniqueId());
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      if (team.role(player.getUniqueId()) != TeamRole.OWNER) {
         Messages.send(player, "teams.owner-only");
         return;
      }
      this.broadcast(team, "teams.disbanded", "team", team.name());
      this.remove(team, player);
   }

   /** Admin: removes a team. */
   public boolean adminDisband(CommandSender sender, String name) {
      Team team = this.byName(name);
      if (team == null) {
         Messages.send(sender, "teams.team-not-found", "team", name);
         return false;
      }
      this.broadcast(team, "teams.disbanded-by-admin", "team", team.name());
      Player owner = team.owner() == null ? null : Bukkit.getPlayer(team.owner());
      this.remove(team, owner != null ? owner : sender instanceof Player admin ? admin : null);
      Messages.send(sender, "teams.admin-disbanded", "team", team.name());
      return true;
   }

   /** Deletes a team. Chest items go to {@code recipient}, or to a recovery file if nobody can take them. */
   private void remove(Team team, Player recipient) {
      if (team.chest != null) {
         for (HumanEntity viewer : new ArrayList<>(team.chest.getViewers())) {
            viewer.closeInventory();
         }
         List<ItemStack> items = new ArrayList<>();
         for (ItemStack item : team.chest.getContents()) {
            if (item != null && !item.getType().isAir()) {
               items.add(item);
            }
         }
         if (!items.isEmpty()) {
            if (recipient != null) {
               for (ItemStack item : items) {
                  recipient.getInventory().addItem(item).values().forEach(left -> recipient.getWorld().dropItemNaturally(recipient.getLocation(), left));
               }
               Messages.send(recipient, "teams.chest-returned", "team", team.name());
            } else {
               this.saveRecovery(team, items);
            }
         }
      }
      if (team.bank() > 0.0 && team.owner() != null && VaultHook.available()) {
         VaultHook.deposit(Bukkit.getOfflinePlayer(team.owner()), team.bank());
      }
      for (UUID member : team.members().keySet()) {
         this.teamByPlayer.remove(member);
         this.chatModes.remove(member);
      }
      for (Team other : this.teams.values()) {
         other.alliesMutable().remove(team.id());
         other.enemiesMutable().remove(team.id());
      }
      this.allyRequests.remove(team.id());
      this.allyRequests.values().forEach(map -> map.remove(team.id()));
      this.invites.values().forEach(map -> map.remove(team.id()));
      this.teams.remove(team.id());
      this.save();
   }

   private void saveRecovery(Team team, List<ItemStack> items) {
      java.io.File file = new java.io.File(this.plugin.getDataFolder(), "teams-recovered/" + team.name() + "-" + System.currentTimeMillis() + ".yml");
      org.bukkit.configuration.file.YamlConfiguration yaml = new org.bukkit.configuration.file.YamlConfiguration();
      yaml.set("team", team.name());
      yaml.set("owner", team.owner() == null ? null : team.owner().toString());
      yaml.set("items", items);
      admingui.panel.extras.AsyncYamlSaver.save(this.plugin, file, yaml::saveToString);
      this.plugin.getLogger().info("Team " + team.name() + " was disbanded with items in its chest and nobody online to take them. Saved to " + file.getPath());
   }

   public void invite(Player player, Player target) {
      Team team = this.teamOf(player.getUniqueId());
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      if (!team.can(player.getUniqueId(), TeamPermission.INVITE)) {
         Messages.send(player, "teams.no-team-permission");
         return;
      }
      if (target == null) {
         Messages.send(player, "player-offline");
         return;
      }
      if (this.teamOf(target.getUniqueId()) != null) {
         Messages.send(player, "teams.target-in-team", "player", target.getName());
         return;
      }
      if (team.members().size() >= this.maxMembers(team)) {
         Messages.send(player, "teams.team-full", "max", String.valueOf(this.maxMembers(team)));
         return;
      }
      long expiry = System.currentTimeMillis() + this.config().getLong("teams.invite-expire-seconds", 300L) * 1000L;
      this.invites.computeIfAbsent(target.getUniqueId(), id -> new LinkedHashMap<>()).put(team.id(), expiry);
      this.broadcast(team, "teams.invited", "player", target.getName(), "inviter", player.getName());
      Messages.send(target, "teams.invite-received", "team", team.name(), "inviter", player.getName());
   }

   /** Teams that have a valid invite out to {@code player}. */
   public List<Team> invitesFor(UUID player) {
      Map<UUID, Long> pending = this.invites.get(player);
      List<Team> out = new ArrayList<>();
      if (pending != null) {
         long now = System.currentTimeMillis();
         pending.entrySet().removeIf(entry -> entry.getValue() < now || !this.teams.containsKey(entry.getKey()));
         for (UUID id : pending.keySet()) {
            out.add(this.teams.get(id));
         }
      }
      return out;
   }

   public void accept(Player player, String teamName) {
      if (this.teamOf(player.getUniqueId()) != null) {
         Messages.send(player, "teams.already-in-team");
         return;
      }
      List<Team> pending = this.invitesFor(player.getUniqueId());
      Team team = teamName == null ? (pending.size() == 1 ? pending.get(0) : null) : this.byName(teamName);
      if (team == null && teamName == null && pending.size() > 1) {
         Messages.send(player, "teams.which-invite");
         return;
      }
      if (team == null || !pending.contains(team)) {
         Messages.send(player, "teams.no-invite");
         return;
      }
      this.join(player, team);
   }

   public void deny(Player player, String teamName) {
      Team team = this.byName(teamName);
      Map<UUID, Long> pending = this.invites.get(player.getUniqueId());
      if (team == null || pending == null || pending.remove(team.id()) == null) {
         Messages.send(player, "teams.no-invite");
         return;
      }
      Messages.send(player, "teams.invite-denied", "team", team.name());
      this.broadcast(team, "teams.invite-denied-team", "player", player.getName());
   }

   /** Joins an open team (or one that invited the player). */
   public void joinOpen(Player player, String teamName) {
      Team team = this.byName(teamName);
      if (team == null) {
         Messages.send(player, "teams.team-not-found", "team", teamName);
         return;
      }
      if (!team.open() && !this.invitesFor(player.getUniqueId()).contains(team)) {
         Messages.send(player, "teams.team-closed", "team", team.name());
         return;
      }
      if (this.teamOf(player.getUniqueId()) != null) {
         Messages.send(player, "teams.already-in-team");
         return;
      }
      this.join(player, team);
   }

   private void join(Player player, Team team) {
      if (team.members().size() >= this.maxMembers(team)) {
         Messages.send(player, "teams.team-full", "max", String.valueOf(this.maxMembers(team)));
         return;
      }
      team.membersMutable().put(player.getUniqueId(), TeamRole.RECRUIT);
      this.teamByPlayer.put(player.getUniqueId(), team.id());
      this.invites.remove(player.getUniqueId());
      this.save();
      this.broadcast(team, "teams.joined", "player", player.getName(), "team", team.name());
   }

   public void leave(Player player) {
      Team team = this.teamOf(player.getUniqueId());
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      if (team.role(player.getUniqueId()) == TeamRole.OWNER) {
         Messages.send(player, team.members().size() > 1 ? "teams.owner-cannot-leave" : "teams.owner-disband-instead");
         return;
      }
      this.removeMember(team, player.getUniqueId());
      Messages.send(player, "teams.left", "team", team.name());
      this.broadcast(team, "teams.member-left", "player", player.getName());
   }

   private void removeMember(Team team, UUID member) {
      team.membersMutable().remove(member);
      this.teamByPlayer.remove(member);
      this.chatModes.remove(member);
      Player online = Bukkit.getPlayer(member);
      if (online != null && team.chest != null && team.chest.getViewers().contains(online)) {
         online.closeInventory();
      }
      this.save();
   }

   /** Whether {@code actor} may act on {@code target} with {@code permission}: needs the permission and a higher role. */
   private boolean canManage(Team team, UUID actor, UUID target, TeamPermission permission) {
      TeamRole actorRole = team.role(actor);
      TeamRole targetRole = team.role(target);
      return actorRole != null && targetRole != null && team.can(actor, permission) && actorRole.above(targetRole);
   }

   public void kick(Player player, String targetName) {
      Team team = this.teamOf(player.getUniqueId());
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      UUID target = this.memberByName(team, targetName);
      if (target == null) {
         Messages.send(player, "teams.not-a-member", "player", targetName);
         return;
      }
      if (!this.canManage(team, player.getUniqueId(), target, TeamPermission.KICK)) {
         Messages.send(player, "teams.cannot-manage", "player", nameOf(target));
         return;
      }
      this.removeMember(team, target);
      this.broadcast(team, "teams.kicked", "player", nameOf(target), "kicker", player.getName());
      Player kicked = Bukkit.getPlayer(target);
      if (kicked != null) {
         Messages.send(kicked, "teams.you-were-kicked", "team", team.name());
      }
   }

   public void promote(Player player, String targetName, boolean up) {
      Team team = this.teamOf(player.getUniqueId());
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      UUID target = this.memberByName(team, targetName);
      if (target == null) {
         Messages.send(player, "teams.not-a-member", "player", targetName);
         return;
      }
      if (!this.canManage(team, player.getUniqueId(), target, TeamPermission.PROMOTE)) {
         Messages.send(player, "teams.cannot-manage", "player", nameOf(target));
         return;
      }
      TeamRole current = team.role(target);
      TeamRole next = up ? current.promoted() : current.demoted();
      // Nobody can promote someone to their own role or above (only the owner can make admins).
      if (next == current || !team.role(player.getUniqueId()).above(next)) {
         Messages.send(player, up ? "teams.cannot-promote" : "teams.cannot-demote", "player", nameOf(target));
         return;
      }
      team.membersMutable().put(target, next);
      this.save();
      this.broadcast(team, up ? "teams.promoted" : "teams.demoted", "player", nameOf(target), "role", Messages.raw("teams.roles." + next.key()));
   }

   public void transfer(Player player, String targetName) {
      Team team = this.teamOf(player.getUniqueId());
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      if (team.role(player.getUniqueId()) != TeamRole.OWNER) {
         Messages.send(player, "teams.owner-only");
         return;
      }
      UUID target = this.memberByName(team, targetName);
      if (target == null || target.equals(player.getUniqueId())) {
         Messages.send(player, "teams.not-a-member", "player", targetName);
         return;
      }
      team.membersMutable().put(player.getUniqueId(), TeamRole.ADMIN);
      team.membersMutable().put(target, TeamRole.OWNER);
      this.save();
      this.broadcast(team, "teams.transferred", "player", nameOf(target));
   }

   // ---------------------------------------------------------------- settings

   private boolean requireSettings(Player player, Team team) {
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return false;
      }
      if (!team.can(player.getUniqueId(), TeamPermission.SETTINGS)) {
         Messages.send(player, "teams.no-team-permission");
         return false;
      }
      return true;
   }

   public void rename(Player player, String name) {
      Team team = this.teamOf(player.getUniqueId());
      if (!this.requireSettings(player, team)) {
         return;
      }
      String error = name != null && name.equalsIgnoreCase(team.name()) && !name.equals(team.name()) ? null : this.validateName(name);
      if (error != null) {
         Messages.send(player, error, "name", name == null ? "" : name,
            "min", String.valueOf(this.config().getInt("teams.name.min-length", 3)), "max", String.valueOf(this.config().getInt("teams.name.max-length", 16)));
         return;
      }
      team.name(name);
      this.save();
      this.broadcast(team, "teams.renamed", "team", name);
   }

   public void setTag(Player player, String tag) {
      Team team = this.teamOf(player.getUniqueId());
      if (!this.requireSettings(player, team)) {
         return;
      }
      String error = tag != null && tag.equalsIgnoreCase(team.tag()) ? null : this.validateTag(tag);
      if (error != null) {
         Messages.send(player, error, "tag", tag == null ? "" : tag, "max", String.valueOf(this.config().getInt("teams.tag.max-length", 5)));
         return;
      }
      team.tag(tag);
      this.save();
      this.broadcast(team, "teams.tag-changed", "!tag", this.tagMini(team));
   }

   public static boolean validColor(String color) {
      return color != null && (HEX.matcher(color).matches() || NamedTextColor.NAMES.value(color.toLowerCase(Locale.ROOT)) != null);
   }

   public void setColor(Player player, String color) {
      Team team = this.teamOf(player.getUniqueId());
      if (!this.requireSettings(player, team)) {
         return;
      }
      if (!validColor(color)) {
         Messages.send(player, "teams.invalid-color");
         return;
      }
      if (HEX.matcher(color).matches() && !player.hasPermission("adminpanel.teams.hexcolor")) {
         Messages.send(player, "teams.hex-color-locked");
         return;
      }
      team.color(color.toLowerCase(Locale.ROOT));
      this.save();
      this.broadcast(team, "teams.color-changed", "!tag", this.tagMini(team));
   }

   public void setDescription(Player player, String description) {
      Team team = this.teamOf(player.getUniqueId());
      if (!this.requireSettings(player, team)) {
         return;
      }
      int max = this.config().getInt("teams.description-max-length", 64);
      String clean = description == null ? "" : description.replaceAll("[<>&§]", "");
      if (clean.length() > max) {
         Messages.send(player, "teams.description-too-long", "max", String.valueOf(max));
         return;
      }
      team.description(clean);
      this.save();
      Messages.send(player, "teams.description-set");
   }

   public void toggleFriendlyFire(Player player) {
      Team team = this.teamOf(player.getUniqueId());
      if (!this.requireSettings(player, team)) {
         return;
      }
      team.friendlyFire(!team.friendlyFire());
      this.save();
      this.broadcast(team, team.friendlyFire() ? "teams.friendly-fire-on" : "teams.friendly-fire-off");
   }

   public void toggleOpen(Player player) {
      Team team = this.teamOf(player.getUniqueId());
      if (!this.requireSettings(player, team)) {
         return;
      }
      team.open(!team.open());
      this.save();
      this.broadcast(team, team.open() ? "teams.now-open" : "teams.now-closed");
   }

   /** Owner (or SETTINGS holders, for roles below theirs) toggles one permission for one role. */
   public void togglePermission(Player player, TeamRole role, TeamPermission permission) {
      Team team = this.teamOf(player.getUniqueId());
      if (!this.requireSettings(player, team)) {
         return;
      }
      TeamRole actor = team.role(player.getUniqueId());
      if (role == TeamRole.OWNER || !actor.above(role)) {
         Messages.send(player, "teams.cannot-edit-role");
         return;
      }
      // Can't hand out a permission you don't have yourself.
      if (!team.can(player.getUniqueId(), permission)) {
         Messages.send(player, "teams.no-team-permission");
         return;
      }
      if (!team.permissionsMutable(role).remove(permission)) {
         team.permissionsMutable(role).add(permission);
      }
      this.save();
   }

   // ---------------------------------------------------------------- home

   public void setHome(Player player) {
      Team team = this.teamOf(player.getUniqueId());
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      if (!team.can(player.getUniqueId(), TeamPermission.SET_HOME)) {
         Messages.send(player, "teams.no-team-permission");
         return;
      }
      if (this.config().getStringList("teams.home-disabled-worlds").contains(player.getWorld().getName())) {
         Messages.send(player, "teams.home-world-disabled");
         return;
      }
      team.home(player.getLocation());
      this.save();
      this.broadcast(team, "teams.home-set", "player", player.getName());
   }

   public void home(Player player) {
      Team team = this.teamOf(player.getUniqueId());
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      if (!team.can(player.getUniqueId(), TeamPermission.USE_HOME)) {
         Messages.send(player, "teams.no-team-permission");
         return;
      }
      Location home = team.home();
      if (home == null || home.getWorld() == null) {
         Messages.send(player, "teams.no-home");
         return;
      }
      if (FeatureManager.inCombat(player)) {
         Messages.send(player, "teams.home-in-combat", "time", String.valueOf(FeatureManager.combatSecondsLeft(player)));
         return;
      }

      this.cancelWarmup(player.getUniqueId(), null);
      int seconds = player.hasPermission("adminpanel.teams.home.instant") ? 0 : this.config().getInt("teams.home-warmup-seconds", 3);
      if (seconds <= 0) {
         this.teleportHome(player, home);
         return;
      }
      Messages.send(player, "teams.home-warmup", "time", String.valueOf(seconds));
      BukkitTask task = Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
         this.warmups.remove(player.getUniqueId());
         if (player.isOnline()) {
            Team current = this.teamOf(player.getUniqueId());
            Location currentHome = current == null ? null : current.home();
            if (currentHome != null) {
               this.teleportHome(player, currentHome);
            }
         }
      }, seconds * 20L);
      this.warmups.put(player.getUniqueId(), new Warmup(task, player.getLocation()));
   }

   private void teleportHome(Player player, Location home) {
      admingui.panel.extras.Teleports.async(player, home).thenAccept(ok -> {
         if (ok) {
            Messages.send(player, "teams.home-teleported");
         }
      });
   }

   Warmup warmup(UUID player) {
      return this.warmups.get(player);
   }

   /** Cancels a pending home teleport, telling the player why if {@code reasonKey} is set. */
   void cancelWarmup(UUID player, String reasonKey) {
      Warmup warmup = this.warmups.remove(player);
      if (warmup != null) {
         warmup.task().cancel();
         if (reasonKey != null) {
            Messages.send(Bukkit.getPlayer(player), reasonKey);
         }
      }
   }

   // ---------------------------------------------------------------- relations

   public void ally(Player player, String otherName) {
      Team team = this.teamOf(player.getUniqueId());
      Team other = this.byName(otherName);
      if (!this.checkRelation(player, team, other, otherName)) {
         return;
      }
      if (team.allies().contains(other.id())) {
         Messages.send(player, "teams.already-allied", "team", other.name());
         return;
      }
      int maxAllies = this.config().getInt("teams.max-allies", 3);
      if (team.allies().size() >= maxAllies || other.allies().size() >= maxAllies) {
         Messages.send(player, "teams.too-many-allies", "max", String.valueOf(maxAllies));
         return;
      }

      Map<UUID, Long> theirRequests = this.allyRequests.get(team.id());
      Long requested = theirRequests == null ? null : theirRequests.remove(other.id());
      if (requested != null && requested > System.currentTimeMillis()) {
         // they asked us first: accepting makes it official
         team.alliesMutable().add(other.id());
         other.alliesMutable().add(team.id());
         team.enemiesMutable().remove(other.id());
         other.enemiesMutable().remove(team.id());
         this.save();
         this.broadcast(team, "teams.now-allied", "team", other.name());
         this.broadcast(other, "teams.now-allied", "team", team.name());
      } else {
         long expiry = System.currentTimeMillis() + this.config().getLong("teams.invite-expire-seconds", 300L) * 1000L;
         this.allyRequests.computeIfAbsent(other.id(), id -> new HashMap<>()).put(team.id(), expiry);
         this.broadcast(team, "teams.ally-requested", "team", other.name());
         this.broadcast(other, "teams.ally-request-received", "team", team.name());
      }
   }

   public List<Team> allyRequestsFor(Team team) {
      Map<UUID, Long> requests = this.allyRequests.get(team.id());
      List<Team> out = new ArrayList<>();
      if (requests != null) {
         long now = System.currentTimeMillis();
         requests.entrySet().removeIf(entry -> entry.getValue() < now || !this.teams.containsKey(entry.getKey()));
         requests.keySet().forEach(id -> out.add(this.teams.get(id)));
      }
      return out;
   }

   public void neutral(Player player, String otherName) {
      Team team = this.teamOf(player.getUniqueId());
      Team other = this.byName(otherName);
      if (!this.checkRelation(player, team, other, otherName)) {
         return;
      }
      boolean wasAlly = team.alliesMutable().remove(other.id());
      other.alliesMutable().remove(team.id());
      boolean wasEnemy = team.enemiesMutable().remove(other.id());
      this.save();
      if (wasAlly) {
         this.broadcast(team, "teams.ally-ended", "team", other.name());
         this.broadcast(other, "teams.ally-ended", "team", team.name());
      } else if (wasEnemy) {
         this.broadcast(team, "teams.now-neutral", "team", other.name());
      } else {
         Messages.send(player, "teams.already-neutral", "team", other.name());
      }
   }

   public void enemy(Player player, String otherName) {
      Team team = this.teamOf(player.getUniqueId());
      Team other = this.byName(otherName);
      if (!this.checkRelation(player, team, other, otherName)) {
         return;
      }
      if (team.enemies().contains(other.id())) {
         Messages.send(player, "teams.already-enemies", "team", other.name());
         return;
      }
      team.alliesMutable().remove(other.id());
      other.alliesMutable().remove(team.id());
      team.enemiesMutable().add(other.id());
      this.save();
      this.broadcast(team, "teams.now-enemies", "team", other.name());
      this.broadcast(other, "teams.declared-enemy", "team", team.name());
   }

   private boolean checkRelation(Player player, Team team, Team other, String otherName) {
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return false;
      }
      if (!team.can(player.getUniqueId(), TeamPermission.RELATIONS)) {
         Messages.send(player, "teams.no-team-permission");
         return false;
      }
      if (other == null) {
         Messages.send(player, "teams.team-not-found", "team", otherName);
         return false;
      }
      if (other == team) {
         Messages.send(player, "teams.not-yourself");
         return false;
      }
      return true;
   }

   // ---------------------------------------------------------------- bank and upgrades

   public void deposit(Player player, double amount) {
      Team team = this.teamOf(player.getUniqueId());
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      if (!team.can(player.getUniqueId(), TeamPermission.DEPOSIT)) {
         Messages.send(player, "teams.no-team-permission");
         return;
      }
      if (!VaultHook.available()) {
         Messages.send(player, "teams.no-economy");
         return;
      }
      if (!(amount > 0.0) || Double.isInfinite(amount)) {
         Messages.send(player, "teams.invalid-amount");
         return;
      }
      if (!VaultHook.withdraw(player, amount)) {
         Messages.send(player, "teams.cannot-afford", "cost", VaultHook.format(amount));
         return;
      }
      team.bank(team.bank() + amount);
      this.save();
      this.broadcast(team, "teams.deposited", "player", player.getName(), "amount", VaultHook.format(amount), "balance", VaultHook.format(team.bank()));
   }

   public void withdraw(Player player, double amount) {
      Team team = this.teamOf(player.getUniqueId());
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      if (!team.can(player.getUniqueId(), TeamPermission.WITHDRAW)) {
         Messages.send(player, "teams.no-team-permission");
         return;
      }
      if (!VaultHook.available()) {
         Messages.send(player, "teams.no-economy");
         return;
      }
      if (!(amount > 0.0) || Double.isInfinite(amount)) {
         Messages.send(player, "teams.invalid-amount");
         return;
      }
      if (amount > team.bank()) {
         Messages.send(player, "teams.bank-too-low", "balance", VaultHook.format(team.bank()));
         return;
      }
      // Take it out of the bank first so a failed or slow deposit can never pay out twice.
      team.bank(team.bank() - amount);
      if (!VaultHook.deposit(player, amount)) {
         team.bank(team.bank() + amount);
         Messages.send(player, "teams.payment-failed");
         return;
      }
      this.save();
      this.broadcast(team, "teams.withdrew", "player", player.getName(), "amount", VaultHook.format(amount), "balance", VaultHook.format(team.bank()));
   }

   public void buyUpgrade(Player player, TeamUpgrade upgrade) {
      Team team = this.teamOf(player.getUniqueId());
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      if (!team.can(player.getUniqueId(), TeamPermission.UPGRADE)) {
         Messages.send(player, "teams.no-team-permission");
         return;
      }
      int next = team.upgrade(upgrade) + 1;
      double cost = upgrade.cost(this.config(), next);
      if (cost < 0.0) {
         Messages.send(player, "teams.upgrade-maxed");
         return;
      }
      int needLevel = upgrade.requiredTeamLevel(this.config(), next);
      if (this.level(team) < needLevel) {
         Messages.send(player, "teams.upgrade-needs-level", "level", String.valueOf(needLevel));
         return;
      }
      if (team.bank() < cost) {
         Messages.send(player, "teams.bank-too-low", "balance", VaultHook.format(team.bank()));
         return;
      }
      team.bank(team.bank() - cost);
      team.upgrade(upgrade, next);
      if (upgrade == TeamUpgrade.CHEST) {
         this.resizeChest(team);
      }
      this.save();
      this.broadcast(team, "teams.upgrade-bought", "player", player.getName(),
         "upgrade", Messages.raw("teams.upgrades." + upgrade.key() + ".name"), "level", String.valueOf(next));
   }

   // ---------------------------------------------------------------- chest

   private Inventory newChest(Team team, ItemStack[] contents) {
      int size = this.chestRows(team) * 9;
      Inventory inventory = Bukkit.createInventory(new ChestHolder(team.id()), size, Messages.get("teams.chest-title", "team", team.name()));
      for (int i = 0; i < Math.min(size, contents.length); i++) {
         inventory.setItem(i, contents[i]);
      }
      // Items past the new size (config lowered) are kept by adding them into free space.
      for (int i = size; i < contents.length; i++) {
         if (contents[i] != null) {
            inventory.addItem(contents[i]);
         }
      }
      return inventory;
   }

   private void resizeChest(Team team) {
      ItemStack[] contents = team.chest == null ? new ItemStack[0] : team.chest.getContents();
      if (team.chest != null) {
         for (HumanEntity viewer : new ArrayList<>(team.chest.getViewers())) {
            viewer.closeInventory();
         }
      }
      team.chest = this.newChest(team, contents);
   }

   public void openChest(Player player) {
      Team team = this.teamOf(player.getUniqueId());
      if (team == null) {
         Messages.send(player, "teams.not-in-team");
         return;
      }
      if (!team.can(player.getUniqueId(), TeamPermission.CHEST)) {
         Messages.send(player, "teams.no-team-permission");
         return;
      }
      if (team.chest == null) {
         team.chest = this.newChest(team, new ItemStack[0]);
      }
      player.openInventory(team.chest);
   }

   // ---------------------------------------------------------------- leaderboards

   public enum Ranking {
      LEVEL,
      KILLS,
      BANK,
      MEMBERS
   }

   public List<Team> top(Ranking ranking) {
      Comparator<Team> order = switch (ranking) {
         case LEVEL -> Comparator.comparingLong(Team::xp);
         case KILLS -> Comparator.comparingInt(Team::kills);
         case BANK -> Comparator.comparingDouble(Team::bank);
         case MEMBERS -> Comparator.comparingInt(team -> team.members().size());
      };
      List<Team> sorted = new ArrayList<>(this.teams.values());
      sorted.sort(order.reversed().thenComparing(Team::name, String.CASE_INSENSITIVE_ORDER));
      return sorted;
   }
}
