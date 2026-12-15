package admingui.panel.rtp;

import admingui.panel.extras.AsyncYamlSaver;
import admingui.panel.extras.FeatureManager;
import admingui.panel.extras.Teleports;
import admingui.panel.hooks.VaultHook;
import admingui.panel.teams.Team;
import admingui.panel.teams.TeamManager;
import admingui.panel.text.Messages;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Random teleport. Chunks are always loaded in the background (Paper's async chunk loading) and blocks are only
 * read on the main thread, so a search never freezes the server.
 */
public final class RtpService {
   private static RtpService instance;

   private final JavaPlugin plugin;
   private final File dataFile;
   private RtpSettings settings;
   private ClaimCheck claims;
   private final Map<UUID, Long> cooldownUntil = new HashMap<>();
   private final Map<UUID, Long> invulnerableUntil = new HashMap<>();
   private final Map<UUID, Countdown> countdowns = new HashMap<>();
   private final Set<UUID> busy = new HashSet<>();
   private final Map<String, Deque<Location>> cache = new HashMap<>();
   private boolean cacheSearchRunning;
   /** destination -> time its background search may run again (after a failed search) */
   private final Map<String, Long> cacheBackoff = new HashMap<>();
   private BukkitTask cacheTask;

   /** A pending teleport: who's going (leader first), where they stood, and the ticking task. */
   static final class Countdown {
      final Player leader;
      final RtpDestination destination;
      final Map<UUID, Location> group = new HashMap<>();
      BukkitTask task;
      int secondsLeft;

      Countdown(Player leader, RtpDestination destination) {
         this.leader = leader;
         this.destination = destination;
      }
   }

   public RtpService(JavaPlugin plugin) {
      this.plugin = plugin;
      this.dataFile = new File(plugin.getDataFolder(), "rtp-data.yml");
      instance = this;
   }

   public static RtpService get() {
      return instance;
   }

   public void start() {
      this.reload();
      this.loadCooldowns();
      this.cacheTask = Bukkit.getScheduler().runTaskTimer(this.plugin, this::fillCache, 100L, 40L);
   }

   public void reload() {
      this.settings = RtpSettings.load(this.plugin);
      this.claims = new ClaimCheck(this.settings, this.plugin.getLogger());
      this.cache.clear();
      this.cacheBackoff.clear();
   }

   public void shutdown() {
      if (this.cacheTask != null) {
         this.cacheTask.cancel();
      }
      for (Countdown countdown : new ArrayList<>(this.countdowns.values())) {
         countdown.task.cancel();
      }
      this.countdowns.clear();
      this.saveCooldowns();
      if (instance == this) {
         instance = null;
      }
   }

   public RtpSettings settings() {
      return this.settings;
   }

   JavaPlugin plugin() {
      return this.plugin;
   }

   // ---------------------------------------------------------------- cooldowns

   /** Seconds left on {@code player}'s cooldown, or 0. */
   public long cooldownLeft(Player player) {
      if (player.hasPermission("adminpanel.rtp.bypass.cooldown")) {
         return 0L;
      }
      Long until = this.cooldownUntil.get(player.getUniqueId());
      return until == null ? 0L : Math.max(0L, (until - System.currentTimeMillis() + 999L) / 1000L);
   }

   long cooldownFor(Player player, RtpDestination destination) {
      return destination.cooldown() >= 0L ? destination.cooldown() : this.settings.cooldownFor(player);
   }

   double costFor(Player player, RtpDestination destination) {
      if (player.hasPermission("adminpanel.rtp.bypass.cost") || !VaultHook.available()) {
         return 0.0;
      }
      return destination.cost() >= 0.0 ? destination.cost() : this.settings.costFor(player);
   }

   private void loadCooldowns() {
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(this.dataFile);
      ConfigurationSection section = yaml.getConfigurationSection("cooldowns");
      long now = System.currentTimeMillis();
      if (section != null) {
         for (String key : section.getKeys(false)) {
            try {
               long until = section.getLong(key);
               if (until > now) {
                  this.cooldownUntil.put(UUID.fromString(key), until);
               }
            } catch (IllegalArgumentException ignored) {
            }
         }
      }
   }

   private void saveCooldowns() {
      long now = System.currentTimeMillis();
      this.cooldownUntil.values().removeIf(until -> until <= now);
      Map<UUID, Long> snapshot = new HashMap<>(this.cooldownUntil);
      AsyncYamlSaver.save(this.plugin, this.dataFile, () -> {
         YamlConfiguration yaml = new YamlConfiguration();
         snapshot.forEach((id, until) -> yaml.set("cooldowns." + id, until));
         return yaml.saveToString();
      });
   }

   // ---------------------------------------------------------------- invulnerability and countdowns (used by the listener)

   boolean invulnerable(UUID player) {
      Long until = this.invulnerableUntil.get(player);
      if (until == null) {
         return false;
      }
      if (until < System.currentTimeMillis()) {
         this.invulnerableUntil.remove(player);
         return false;
      }
      return true;
   }

   Countdown countdownOf(UUID player) {
      for (Countdown countdown : this.countdowns.values()) {
         if (countdown.group.containsKey(player)) {
            return countdown;
         }
      }
      return null;
   }

   /** Stops a player's pending teleport. If they were leading a group, the whole group is cancelled. */
   void cancel(UUID player, String reasonKey) {
      Countdown countdown = this.countdownOf(player);
      if (countdown == null) {
         return;
      }
      if (countdown.leader.getUniqueId().equals(player)) {
         countdown.task.cancel();
         this.countdowns.remove(player);
         for (UUID member : countdown.group.keySet()) {
            this.busy.remove(member);
            if (reasonKey != null) {
               Messages.send(Bukkit.getPlayer(member), reasonKey);
            }
         }
      } else {
         countdown.group.remove(player);
         this.busy.remove(player);
         if (reasonKey != null) {
            Messages.send(Bukkit.getPlayer(player), reasonKey);
         }
         Messages.send(countdown.leader, "rtp.team-member-dropped", "player", Bukkit.getOfflinePlayer(player).getName());
      }
   }

   void forget(UUID player) {
      this.cancel(player, null);
      this.invulnerableUntil.remove(player);
   }

   // ---------------------------------------------------------------- starting a teleport

   public RtpDestination destination(String id) {
      return id == null ? null : this.settings.destinations.get(id.toLowerCase());
   }

   public boolean canUse(Player player, RtpDestination destination) {
      return destination.permission().isEmpty() || player.hasPermission(destination.permission());
   }

   /** The player (and, with {@code withTeam}, nearby team members) random-teleport to {@code destinationId}. */
   public void start(Player player, String destinationId, boolean withTeam) {
      RtpDestination destination = this.destination(destinationId);
      if (destination == null) {
         Messages.send(player, "rtp.unknown-destination", "destination", destinationId == null ? "" : destinationId);
         return;
      }
      if (!player.hasPermission("adminpanel.rtp.use") || !this.canUse(player, destination)) {
         Messages.send(player, "rtp.locked");
         return;
      }
      if (destination.bukkitWorld() == null) {
         Messages.send(player, "rtp.world-missing");
         return;
      }
      if (this.busy.contains(player.getUniqueId())) {
         Messages.send(player, "rtp.already-searching");
         return;
      }
      if (FeatureManager.inCombat(player)) {
         Messages.send(player, "rtp.in-combat", "time", String.valueOf(FeatureManager.combatSecondsLeft(player)));
         return;
      }
      long cooldown = this.cooldownLeft(player);
      if (cooldown > 0L) {
         Messages.send(player, "rtp.cooldown", "time", String.valueOf(cooldown));
         return;
      }

      Countdown countdown = new Countdown(player, destination);
      countdown.group.put(player.getUniqueId(), player.getLocation());
      if (withTeam && !this.addTeam(player, countdown)) {
         return;
      }

      double cost = this.costFor(player, destination) * countdown.group.size();
      if (cost > 0.0 && VaultHook.balance(player) < cost) {
         Messages.send(player, "rtp.cannot-afford", "cost", VaultHook.format(cost));
         return;
      }

      this.busy.addAll(countdown.group.keySet());
      int seconds = player.hasPermission("adminpanel.rtp.bypass.countdown") ? 0 : this.settings.countdownSeconds;
      if (seconds <= 0) {
         this.go(countdown);
         return;
      }
      countdown.secondsLeft = seconds;
      this.countdowns.put(player.getUniqueId(), countdown);
      countdown.task = Bukkit.getScheduler().runTaskTimer(this.plugin, () -> this.tick(countdown), 0L, 20L);
   }

   /** Adds online team members near {@code leader} to the group. False (with a message) if a team RTP isn't allowed. */
   private boolean addTeam(Player leader, Countdown countdown) {
      TeamManager teams = TeamManager.get();
      Team team = teams == null ? null : teams.teamOf(leader.getUniqueId());
      if (!this.settings.teamEnabled || team == null) {
         Messages.send(leader, team == null ? "teams.not-in-team" : "rtp.team-disabled");
         return false;
      }
      if (!this.settings.teamRoles.contains(team.role(leader.getUniqueId()).key())) {
         Messages.send(leader, "rtp.team-role");
         return false;
      }
      double radiusSquared = (double)this.settings.teamRadius * this.settings.teamRadius;
      for (Player member : teams.onlineMembers(team)) {
         if (member != leader && member.getWorld() == leader.getWorld() && member.getLocation().distanceSquared(leader.getLocation()) <= radiusSquared
            && !this.busy.contains(member.getUniqueId()) && !FeatureManager.inCombat(member)
            && admingui.panel.settings.PlayerSettings.joinsTeamRtp(member.getUniqueId())) {
            countdown.group.put(member.getUniqueId(), member.getLocation());
            Messages.send(member, "rtp.team-joined", "player", leader.getName());
         }
      }
      if (countdown.group.size() == 1) {
         Messages.send(leader, "rtp.team-nobody-near", "radius", String.valueOf(this.settings.teamRadius));
         return false;
      }
      return true;
   }

   private void tick(Countdown countdown) {
      if (!countdown.leader.isOnline()) {
         this.cancel(countdown.leader.getUniqueId(), null);
         return;
      }
      if (countdown.secondsLeft <= 0) {
         countdown.task.cancel();
         this.countdowns.remove(countdown.leader.getUniqueId());
         this.go(countdown);
         return;
      }
      for (UUID id : countdown.group.keySet()) {
         Player member = Bukkit.getPlayer(id);
         if (member != null) {
            member.sendActionBar(Messages.get(member, "rtp.countdown", "time", String.valueOf(countdown.secondsLeft)));
            member.playSound(member.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.7F, 1.6F);
         }
      }
      countdown.secondsLeft--;
   }

   /** Countdown finished: get a spot (from the cache if possible) and teleport the group. */
   private void go(Countdown countdown) {
      RtpDestination destination = countdown.destination;
      World world = destination.bukkitWorld();
      if (world == null) {
         this.finish(countdown, null);
         return;
      }
      Location cached = this.pollCache(destination.id());
      if (cached != null) {
         this.revalidate(cached, destination, countdown.leader.getUniqueId(), spot -> {
            if (spot != null) {
               this.finish(countdown, spot);
            } else {
               this.go(countdown);
            }
         });
         return;
      }
      for (UUID id : countdown.group.keySet()) {
         Messages.send(Bukkit.getPlayer(id), "rtp.searching");
      }
      this.search(destination, countdown.leader.getUniqueId(), this.settings.maxAttempts, spot -> this.finish(countdown, spot));
   }

   private void finish(Countdown countdown, Location spot) {
      Player leader = countdown.leader;
      List<UUID> group = new ArrayList<>(countdown.group.keySet());
      if (spot == null) {
         group.forEach(this.busy::remove);
         for (UUID id : group) {
            Messages.send(Bukkit.getPlayer(id), "rtp.no-safe-spot");
         }
         return;
      }

      // only charge for people still online; anyone whose teleport then fails gets their share back
      group.removeIf(id -> {
         if (Bukkit.getPlayer(id) == null) {
            this.busy.remove(id);
            return true;
         }
         return false;
      });
      if (group.isEmpty()) {
         return;
      }
      double each = this.costFor(leader, countdown.destination);
      double cost = each * group.size();
      if (cost > 0.0 && !VaultHook.withdraw(leader, cost)) {
         group.forEach(this.busy::remove);
         Messages.send(leader, "rtp.cannot-afford", "cost", VaultHook.format(cost));
         return;
      }

      for (UUID id : group) {
         Player member = Bukkit.getPlayer(id);
         if (member == null) {
            this.busy.remove(id);
            continue;
         }
         Teleports.async(member, spot).whenComplete((ok, error) -> Bukkit.getScheduler().runTask(this.plugin, () -> {
            this.busy.remove(id);
            if (error != null || !Boolean.TRUE.equals(ok)) {
               Messages.send(member, "rtp.teleport-failed");
               if (each > 0.0) {
                  VaultHook.deposit(leader, each);
               }
               return;
            }
            long cooldown = this.cooldownFor(member, countdown.destination);
            if (cooldown > 0L && !member.hasPermission("adminpanel.rtp.bypass.cooldown")) {
               this.cooldownUntil.put(id, System.currentTimeMillis() + cooldown * 1000L);
            }
            if (this.settings.invulnerableSeconds > 0) {
               this.invulnerableUntil.put(id, System.currentTimeMillis() + this.settings.invulnerableSeconds * 1000L);
            }
            member.setFallDistance(0.0F);
            member.playSound(member.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0F, 1.0F);
            Messages.send(member, "rtp.success", "world", spot.getWorld().getName(),
               "x", String.valueOf(spot.getBlockX()), "y", String.valueOf(spot.getBlockY()), "z", String.valueOf(spot.getBlockZ()));
            this.saveCooldowns();
         }));
      }
      if (cost > 0.0) {
         Messages.send(leader, "rtp.charged", "cost", VaultHook.format(cost));
      }
   }

   /** Staff/console: send {@code target} now, skipping cooldown, cost and countdown. */
   public void sendOther(CommandSender sender, Player target, String destinationId) {
      RtpDestination destination = this.destination(destinationId);
      if (destination == null || destination.bukkitWorld() == null) {
         Messages.send(sender, destination == null ? "rtp.unknown-destination" : "rtp.world-missing", "destination", destinationId);
         return;
      }
      if (this.busy.contains(target.getUniqueId())) {
         Messages.send(sender, "rtp.already-searching");
         return;
      }
      Countdown countdown = new Countdown(target, destination);
      countdown.group.put(target.getUniqueId(), target.getLocation());
      this.busy.add(target.getUniqueId());
      Messages.send(sender, "rtp.sent-other", "player", target.getName(), "destination", destination.id());
      this.go(countdown);
   }

   // ---------------------------------------------------------------- searching

   /**
    * Tries random columns until one is safe. Each try loads one chunk in the background, then checks it on the
    * main thread. {@code done} gets the spot, or null after {@code attempts} failures.
    */
   void search(RtpDestination destination, UUID mover, int attempts, Consumer<Location> done) {
      World world = destination.bukkitWorld();
      if (world == null || attempts <= 0 || !this.plugin.isEnabled()) {
         done.accept(null);
         return;
      }
      int[] column = this.randomColumn(world, destination);
      if (column == null) {
         done.accept(null);
         return;
      }
      world.getChunkAtAsync(column[0] >> 4, column[1] >> 4, true).whenComplete((chunk, error) -> Bukkit.getScheduler().runTask(this.plugin, () -> {
         Location spot = null;
         if (error == null && chunk != null) {
            try {
               spot = SafeSpots.find(world, column[0], column[1], destination, this.settings.blockedBiomes);
               if (spot != null && this.claims.claimed(spot, mover)) {
                  spot = null;
               }
            } catch (RuntimeException e) {
               this.plugin.getLogger().warning("RTP check failed at " + column[0] + ", " + column[1] + ": " + e);
            }
         }
         if (spot != null) {
            done.accept(spot);
         } else {
            this.search(destination, mover, attempts - 1, done);
         }
      }));
   }

   /**
    * The destination's min/max distance, fitted inside the world border and max-distance-from-spawn. If the
    * destinations of a world reach past those limits, distances beyond half the allowed reach are squeezed so the
    * furthest one ends at the limit. The destinations keep their order (Nearby stays nearer than Far lands).
    */
   public int[] ring(World world, RtpDestination destination) {
      double[] center = destination.centerOf(world);
      org.bukkit.WorldBorder border = world.getWorldBorder();
      double reach = border.getSize() / 2.0 - 16.0
         - Math.max(Math.abs(center[0] - border.getCenter().getX()), Math.abs(center[1] - border.getCenter().getZ()));
      if (this.settings.maxFromSpawn > 0) {
         // a ring around a center that isn't spawn must stay within the limit on its far side too
         Location spawn = world.getSpawnLocation();
         reach = Math.min(reach, this.settings.maxFromSpawn - Math.hypot(center[0] - spawn.getX(), center[1] - spawn.getZ()));
      }
      double furthest = 0.0;
      for (RtpDestination other : this.settings.destinations.values()) {
         if (other.world().equals(destination.world())) {
            furthest = Math.max(furthest, other.maxRadius());
         }
      }
      if (reach <= 32.0 || furthest <= reach) {
         return new int[]{destination.minRadius(), destination.maxRadius()};
      }
      double knee = reach / 2.0;
      double scale = (reach - knee) / (furthest - knee);
      int min = (int)fit(destination.minRadius(), knee, scale);
      int max = (int)fit(destination.maxRadius(), knee, scale);
      return new int[]{Math.min(min, max - 16), max};
   }

   private static double fit(double distance, double knee, double scale) {
      return distance <= knee ? distance : knee + (distance - knee) * scale;
   }

   private boolean withinSpawnLimit(World world, double x, double z) {
      if (this.settings.maxFromSpawn <= 0) {
         return true;
      }
      Location spawn = world.getSpawnLocation();
      return Math.hypot(x - spawn.getX(), z - spawn.getZ()) <= this.settings.maxFromSpawn;
   }

   /** A random x/z between min and max radius from the center, inside the world border and the spawn limit. */
   int[] randomColumn(World world, RtpDestination destination) {
      double[] center = destination.centerOf(world);
      int[] ring = this.ring(world, destination);
      ThreadLocalRandom random = ThreadLocalRandom.current();
      for (int i = 0; i < 20; i++) {
         // uniform over the ring's area, not bunched near the center
         double angle = random.nextDouble(Math.PI * 2.0);
         double min = Math.max(0, ring[0]);
         double max = ring[1];
         double distance = Math.sqrt(random.nextDouble(min * min, max * max));
         double x = center[0] + Math.cos(angle) * distance;
         double z = center[1] + Math.sin(angle) * distance;
         if (SafeSpots.insideBorder(world, x, z, 16.0) && this.withinSpawnLimit(world, x, z)) {
            return new int[]{(int)Math.floor(x), (int)Math.floor(z)};
         }
      }
      return null;
   }

   /** Re-checks a cached spot (it may have been built on or claimed since). */
   private void revalidate(Location spot, RtpDestination destination, UUID mover, Consumer<Location> done) {
      World world = spot.getWorld();
      world.getChunkAtAsync(spot.getBlockX() >> 4, spot.getBlockZ() >> 4, true).whenComplete((chunk, error) -> Bukkit.getScheduler().runTask(this.plugin, () -> {
         Location fresh = error != null || chunk == null ? null : SafeSpots.find(world, spot.getBlockX(), spot.getBlockZ(), destination, this.settings.blockedBiomes);
         done.accept(fresh != null && !this.claims.claimed(fresh, mover) ? fresh : null);
      }));
   }

   // ---------------------------------------------------------------- spot cache

   private Location pollCache(String destination) {
      Deque<Location> spots = this.cache.get(destination);
      return spots == null ? null : spots.pollFirst();
   }

   public int cached(String destination) {
      Deque<Location> spots = this.cache.get(destination);
      return spots == null ? 0 : spots.size();
   }

   /** Finds one spot for the emptiest destination's cache. Only one background search runs at a time. */
   private void fillCache() {
      if (this.cacheSearchRunning || this.settings.cacheSize <= 0 || Bukkit.getOnlinePlayers().isEmpty()) {
         return;
      }
      RtpDestination neediest = null;
      int fewest = Integer.MAX_VALUE;
      for (RtpDestination destination : this.settings.destinations.values()) {
         int have = this.cached(destination.id());
         boolean waiting = this.cacheBackoff.getOrDefault(destination.id(), 0L) > System.currentTimeMillis();
         if (have < this.settings.cacheSize && have < fewest && destination.bukkitWorld() != null && !waiting) {
            neediest = destination;
            fewest = have;
         }
      }
      if (neediest == null) {
         return;
      }
      RtpDestination target = neediest;
      this.cacheSearchRunning = true;
      this.search(target, null, this.settings.maxAttempts, spot -> {
         this.cacheSearchRunning = false;
         if (spot == null) {
            // Rare destinations (one biome, mostly ocean...) shouldn't keep generating chunks nonstop.
            this.cacheBackoff.put(target.id(), System.currentTimeMillis() + 60_000L);
         } else if (this.settings.destinations.get(target.id()) != null) {
            this.cache.computeIfAbsent(target.id(), id -> new ArrayDeque<>()).addLast(spot);
         }
      });
   }
}
