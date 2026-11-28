package admingui.panel.teams;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.inventory.Inventory;

/** One team's data. Change it only through {@link TeamManager}, which validates and saves. */
public final class Team {
   private final UUID id;
   private String name;
   private String tag;
   private String color = "gray";
   private String description = "";
   private final long createdAt;
   private final Map<UUID, TeamRole> members = new LinkedHashMap<>();
   private final Map<TeamRole, Set<TeamPermission>> permissions = new EnumMap<>(TeamRole.class);
   private final Set<UUID> allies = new LinkedHashSet<>();
   private final Set<UUID> enemies = new LinkedHashSet<>();
   private Location home;
   private boolean friendlyFire;
   private boolean open;
   private double bank;
   private long xp;
   private int kills;
   private int deaths;
   private final Map<TeamUpgrade, Integer> upgrades = new EnumMap<>(TeamUpgrade.class);
   /** The live chest inventory, shared by everyone viewing it so items can't be duplicated. */
   Inventory chest;

   Team(UUID id, String name, String tag, long createdAt) {
      this.id = id;
      this.name = name;
      this.tag = tag;
      this.createdAt = createdAt;
      for (TeamRole role : TeamRole.values()) {
         this.permissions.put(role, TeamPermission.defaultsFor(role));
      }
   }

   public UUID id() {
      return this.id;
   }

   public String name() {
      return this.name;
   }

   void name(String name) {
      this.name = name;
   }

   public String tag() {
      return this.tag;
   }

   void tag(String tag) {
      this.tag = tag;
   }

   /** A MiniMessage color: a name like {@code gold} or a hex code like {@code #ff8800}. */
   public String color() {
      return this.color;
   }

   void color(String color) {
      this.color = color;
   }

   public String description() {
      return this.description;
   }

   void description(String description) {
      this.description = description;
   }

   public long createdAt() {
      return this.createdAt;
   }

   public Map<UUID, TeamRole> members() {
      return Collections.unmodifiableMap(this.members);
   }

   Map<UUID, TeamRole> membersMutable() {
      return this.members;
   }

   public TeamRole role(UUID player) {
      return this.members.get(player);
   }

   public UUID owner() {
      for (Map.Entry<UUID, TeamRole> entry : this.members.entrySet()) {
         if (entry.getValue() == TeamRole.OWNER) {
            return entry.getKey();
         }
      }
      return null;
   }

   /** True if {@code player} is in the team and their role has {@code permission}. Owners can do anything. */
   public boolean can(UUID player, TeamPermission permission) {
      TeamRole role = this.members.get(player);
      return role != null && (role == TeamRole.OWNER || this.permissions.get(role).contains(permission));
   }

   public Set<TeamPermission> permissions(TeamRole role) {
      return Collections.unmodifiableSet(this.permissions.get(role));
   }

   Set<TeamPermission> permissionsMutable(TeamRole role) {
      return this.permissions.get(role);
   }

   public Set<UUID> allies() {
      return Collections.unmodifiableSet(this.allies);
   }

   Set<UUID> alliesMutable() {
      return this.allies;
   }

   public Set<UUID> enemies() {
      return Collections.unmodifiableSet(this.enemies);
   }

   Set<UUID> enemiesMutable() {
      return this.enemies;
   }

   public Location home() {
      return this.home == null ? null : this.home.clone();
   }

   void home(Location home) {
      this.home = home == null ? null : home.clone();
   }

   public boolean friendlyFire() {
      return this.friendlyFire;
   }

   void friendlyFire(boolean friendlyFire) {
      this.friendlyFire = friendlyFire;
   }

   /** Open teams can be joined by anyone without an invite. */
   public boolean open() {
      return this.open;
   }

   void open(boolean open) {
      this.open = open;
   }

   public double bank() {
      return this.bank;
   }

   void bank(double bank) {
      this.bank = bank;
   }

   public long xp() {
      return this.xp;
   }

   void xp(long xp) {
      this.xp = Math.max(0L, xp);
   }

   public int kills() {
      return this.kills;
   }

   void kills(int kills) {
      this.kills = kills;
   }

   public int deaths() {
      return this.deaths;
   }

   void deaths(int deaths) {
      this.deaths = deaths;
   }

   public int upgrade(TeamUpgrade upgrade) {
      return this.upgrades.getOrDefault(upgrade, 0);
   }

   void upgrade(TeamUpgrade upgrade, int level) {
      this.upgrades.put(upgrade, level);
   }
}
