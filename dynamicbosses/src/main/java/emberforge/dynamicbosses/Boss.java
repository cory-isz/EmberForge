package emberforge.dynamicbosses;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The one living boss. This object is the truth; the mob in the world is only its body.
 * The body is never saved to disk, so a crash or chunk unload can't leave a copy behind:
 * it is simply made again from here while its chunk is loaded.
 */
final class Boss {

    private final DynamicBosses plugin;
    final UUID uuid;
    private BossDef def;

    // Saved
    private final String world;
    private final double homeX, homeY, homeZ;
    private double x, y, z;
    private double health, maxHealth;
    private int players = 1;
    private int idleTicks;
    private final Map<UUID, Double> damage = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();

    // Body
    private Mob mob;
    private int failedSpawns;
    private double bodyScale = 1; // body health per boss health; below 1 when the server caps max health
    private boolean returning;
    private final Map<Entity, Integer> props = new LinkedHashMap<>();

    // Fight
    private int tick;
    private UUID target;
    private Attack.Run attack;
    private double attackClock;
    private int attackTick;
    private int gapUntil, stunnedUntil, exposedUntil, noHealUntil;
    private final Map<String, Integer> readyAt = new HashMap<>();
    private Player lastIgniter;
    private boolean enraged;
    private Location stuckCheck;

    // Set while the boss is dealing damage, read by the listener
    private double pendingDamage = -1;
    private boolean landed;

    private final BossBar bar;
    private final Set<UUID> barViewers = new HashSet<>();

    Boss(DynamicBosses plugin, BossDef def, Location at) {
        this.plugin = plugin;
        this.def = def;
        this.uuid = UUID.randomUUID();
        this.world = at.getWorld().getName();
        this.homeX = this.x = at.getX();
        this.homeY = this.y = at.getY();
        this.homeZ = this.z = at.getZ();
        this.health = this.maxHealth = def.health();
        this.bar = newBar();
    }

    /** Restores a saved boss. */
    Boss(DynamicBosses plugin, BossDef def, ConfigurationSection s) {
        this.plugin = plugin;
        this.def = def;
        this.uuid = UUID.fromString(s.getString("uuid", ""));
        this.world = s.getString("world", "world");
        this.homeX = s.getDouble("home.x");
        this.homeY = s.getDouble("home.y");
        this.homeZ = s.getDouble("home.z");
        this.x = s.getDouble("at.x");
        this.y = s.getDouble("at.y");
        this.z = s.getDouble("at.z");
        this.players = Math.max(1, s.getInt("players", 1));
        this.maxHealth = maxHealthFor(players);
        this.health = Math.max(0.01, Math.min(1, s.getDouble("health", 1))) * maxHealth;
        this.idleTicks = s.getInt("idle-ticks");
        ConfigurationSection d = s.getConfigurationSection("damage");
        if (d != null) {
            for (String k : d.getKeys(false)) {
                try {
                    UUID id = UUID.fromString(k);
                    damage.put(id, d.getDouble(k + ".dealt"));
                    names.put(id, d.getString(k + ".name", "?"));
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().warning("Ignoring a damaged entry in data.yml: " + k);
                }
            }
        }
        this.bar = newBar();
    }

    void save(ConfigurationSection s) {
        s.set("id", def.id());
        s.set("uuid", uuid.toString());
        s.set("world", world);
        s.set("home.x", homeX);
        s.set("home.y", homeY);
        s.set("home.z", homeZ);
        s.set("at.x", x);
        s.set("at.y", y);
        s.set("at.z", z);
        s.set("players", players);
        s.set("health", health / maxHealth);
        s.set("idle-ticks", idleTicks);
        damage.forEach((id, dealt) -> {
            s.set("damage." + id + ".dealt", dealt);
            s.set("damage." + id + ".name", names.getOrDefault(id, "?"));
        });
    }

    // ------------------------------------------------------------------ state

    BossDef def() {
        return def;
    }

    Mob mob() {
        return mob;
    }

    double health() {
        return health;
    }

    double maxHealth() {
        return maxHealth;
    }

    Map<UUID, Double> damage() {
        return Map.copyOf(damage);
    }

    String nameOf(UUID player) {
        return names.getOrDefault(player, "?");
    }

    boolean isBody(Entity e) {
        return mob != null && mob.equals(e);
    }

    boolean hasBody() {
        return mob != null && mob.isValid();
    }

    /** Null while its world isn't loaded. */
    Location location() {
        World w = Bukkit.getWorld(world);
        return w == null ? null : new Location(w, x, y, z);
    }

    private Location home() {
        World w = Bukkit.getWorld(world);
        return w == null ? null : new Location(w, homeX, homeY, homeZ);
    }

    String worldName() {
        return world;
    }

    int now() {
        return tick;
    }

    boolean exposed() {
        return tick < exposedUntil;
    }

    boolean stunned() {
        return tick < stunnedUntil;
    }

    boolean healingBlocked() {
        return tick < noHealUntil;
    }

    boolean attacking() {
        return attack != null;
    }

    void expose(int ticks) {
        exposedUntil = tick + ticks;
    }

    void blockHealing(int ticks) {
        noHealUntil = tick + ticks;
    }

    void stun(int ticks) {
        endAttack(true);
        stunnedUntil = tick + ticks;
    }

    // ------------------------------------------------------------------ body

    /** Makes the body if its chunk is loaded. @return false if something stopped the mob from spawning */
    boolean embody() {
        World w = Bukkit.getWorld(world);
        if (w == null || w.getDifficulty() == Difficulty.PEACEFUL) return true; // waits
        if (!w.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) return true; // waits
        Mob m = spawn(w, def.type().mob);
        if (!m.isValid()) return false;
        mob = m;
        failedSpawns = 0;
        returning = false;
        applyMaxHealth();
        applySpeed();
        plugin.view().attach(mob, def);
        return true;
    }

    @SuppressWarnings("deprecation") // setRemoveWhenFarAway: its replacement only exists from 26.3
    private <T extends Mob> T spawn(World w, Class<T> type) {
        // false: no random armour, babies or chicken jockeys
        return w.spawn(new Location(w, x, y, z), type, false, m -> {
            m.setPersistent(false);
            m.setRemoveWhenFarAway(false);
            m.getPersistentDataContainer().set(plugin.bossKey(), PersistentDataType.STRING, uuid.toString());
            m.customName(def.name());
            m.setCanPickupItems(false);
            if (m instanceof Ageable a) a.setAdult();
            EntityEquipment gear = m.getEquipment();
            gear.clear();
            if (def.type() == BossDef.Type.MINOTAUR) {
                ItemStack axe = new ItemStack(Material.GOLDEN_AXE);
                axe.unsetData(DataComponentTypes.WEAPON); // or every hit would disable shields, not just the chop
                gear.setItemInMainHand(axe);
                gear.setItemInMainHandDropChance(0);
            }
            Bukkit.getMobGoals().removeAllGoals(m); // we do all the thinking
            Keys.setAttribute(m, "armor", 0); // zombies have some, which would make health worth more than configured
            Keys.setAttribute(m, "scale", def.mobScale());
            Keys.setAttribute(m, "movement_speed", def.speed());
            Keys.setAttribute(m, "knockback_resistance", 1);
            Keys.setAttribute(m, "step_height", 1.25);
            Keys.setAttribute(m, "follow_range", 64);
        });
    }

    private double maxHealthFor(int players) {
        return def.health() * (1 + plugin.settings().extraPlayerHealth() * (players - 1));
    }

    private void applyMaxHealth() {
        if (!hasBody()) return;
        Keys.setAttribute(mob, "max_health", maxHealth);
        AttributeInstance a = Keys.attribute(mob, "max_health");
        double allowed = a == null ? mob.getHealth() : a.getValue(); // already cut to the server's limit
        bodyScale = allowed < maxHealth ? allowed / maxHealth : 1;
        showHealth(0);
    }

    /** Copies our health to the body, plus damage the server is about to subtract. */
    private void showHealth(double aboutToLose) {
        double limit = maxHealth * bodyScale;
        mob.setHealth(Math.max(0.01, Math.min(limit, health * bodyScale + aboutToLose)));
    }

    boolean healthIsCapped() {
        return bodyScale < 1;
    }

    /** Keeps the fight going with new numbers after /bosses reload. */
    void redefine(BossDef fresh) {
        endAttack(true);
        double share = health / maxHealth;
        def = fresh;
        bar.color(def.barColor()).overlay(def.barStyle());
        maxHealth = maxHealthFor(players);
        health = share * maxHealth;
        readyAt.clear();
        if (hasBody()) {
            mob.customName(def.name());
            Keys.setAttribute(mob, "scale", def.mobScale());
            plugin.view().detach(mob);
            plugin.view().attach(mob, def);
            applyMaxHealth();
            applySpeed();
        }
    }

    /** Removes everything this boss has in the world. */
    void cleanup(boolean removeBody) {
        endAttack(false);
        props.keySet().forEach(Entity::remove);
        props.clear();
        for (UUID id : barViewers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.hideBossBar(bar);
        }
        barViewers.clear();
        if (mob != null && removeBody) {
            plugin.view().detach(mob);
            mob.remove();
        }
        mob = null;
    }

    /** A short-lived decoration, removed by itself. */
    void addProp(Entity e, int ticks) {
        if (mob == null) { // died a moment ago, nobody would clean it up
            e.remove();
            return;
        }
        props.put(e, tick + ticks);
    }

    // ------------------------------------------------------------------ ticking

    /** @return false once it has been left alone for too long */
    boolean tick() {
        tick++;
        if (++idleTicks > plugin.settings().despawnTicks()) return false;
        if (!props.isEmpty()) {
            props.entrySet().removeIf(e -> {
                if (tick < e.getValue()) return false;
                e.getKey().remove();
                return true;
            });
        }
        if (tick % 10 == 0) updateBar();

        if (!hasBody()) {
            if (mob != null) { // its chunk unloaded, or something removed it
                endAttack(false);
                mob = null;
                target = null;
            }
            if (tick % (failedSpawns < 3 ? 20 : 600) == 0 && !embody() && ++failedSpawns == 3) {
                plugin.getLogger().warning("Another plugin or a world rule keeps the boss from spawning at " + where() + ". Still trying.");
            }
            return true;
        }

        Location at = mob.getLocation();
        if (!returning) {
            x = at.getX();
            y = at.getY();
            z = at.getZ();
        }
        if (tick % 10 == 0) {
            plugin.view().refresh(mob, def);
            double leash = plugin.settings().leash();
            Location home = home();
            if (!at.getWorld().equals(home.getWorld()) || at.distanceSquared(home) > leash * leash || y < at.getWorld().getMinHeight()) returnHome();
        }
        if (returning) return true;
        if (tick % 20 == 0) {
            scaleToPlayers();
            def.fight().everySecond(this);
            updateTempo();
        }
        if (stunned()) {
            standStill();
            if (tick % 5 == 0) Keys.particle(at.clone().add(0, mob.getHeight() + 0.3, 0), 4, 0.5, 0.02, "crit");
            return true;
        }
        if (attack != null) {
            standStill();
            attackClock += tempo();
            while (attack != null && attackTick < (int) attackClock) {
                Attack.Run run = attack;
                run.tick(++attackTick);
                if (attack == run && run.finished(attackTick)) endAttack(false);
            }
            return true;
        }
        think(at);
        return true;
    }

    private double tempo() {
        return def.fight().tempo(this);
    }

    private void applySpeed() {
        Keys.setAttribute(mob, "movement_speed", def.speed() * tempo());
    }

    private void updateTempo() {
        boolean fast = tempo() > 1;
        if (fast == enraged) return;
        enraged = fast;
        applySpeed();
        if (fast) {
            Keys.sound(mob.getLocation(), 2, 0.6f, "entity.ravager.roar");
            Keys.particle(mob.getLocation().add(0, 2, 0), 20, 1, 0, "angry_villager");
        }
    }

    private void scaleToPlayers() {
        int count = (int) within(plugin.settings().extraPlayerRange()).stream().filter(Boss::fights).count();
        if (count <= players) return; // never down
        players = count;
        double share = health / maxHealth;
        maxHealth = maxHealthFor(players);
        health = share * maxHealth;
        applyMaxHealth();
    }

    private List<Player> within(double range) {
        Location at = mob.getLocation();
        return at.getNearbyPlayers(range).stream().filter(p -> p.getLocation().distanceSquared(at) <= range * range).toList();
    }

    private void returnHome() {
        if (returning) return;
        returning = true;
        endAttack(true);
        target = null;
        x = homeX;
        y = homeY;
        z = homeZ;
        Location home = home();
        Mob body = mob;
        body.setFallDistance(0);
        body.teleportAsync(home).whenComplete((ok, error) -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                returning = false;
                if (mob == body && body.isValid()) {
                    body.setVelocity(new Vector());
                    Keys.sound(home, 1, 0.7f, "entity.enderman.teleport");
                }
            });
        });
    }

    // ------------------------------------------------------------------ AI

    /** Alive, in survival or adventure. */
    static boolean fights(Player p) {
        return p.isOnline() && !p.isDead() && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE);
    }

    /** Someone the boss may target and hurt. */
    boolean canHurt(Player p) {
        return mob != null && fights(p) && p.getWorld().equals(mob.getWorld())
            && !(plugin.settings().safeInside() && plugin.protection().isProtected(p.getLocation()));
    }

    private boolean canChase(Player p, double range) {
        double leash = plugin.settings().leash();
        return p != null && canHurt(p) && p.getLocation().distanceSquared(mob.getLocation()) <= range * range
            && p.getLocation().distanceSquared(home()) <= leash * leash;
    }

    /** Everyone the boss may hurt within this range, nearest first. */
    List<Player> targets(double range) {
        Location at = mob.getLocation();
        List<Player> out = new ArrayList<>();
        for (Player p : at.getNearbyPlayers(range + 1)) {
            if (flatDistance(p) <= range && canHurt(p)) out.add(p);
        }
        out.sort(Comparator.comparingDouble(this::flatDistance));
        return out;
    }

    double flatDistance(Player p) {
        Location a = mob.getLocation(), b = p.getLocation();
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    private void think(Location at) {
        double aggro = plugin.settings().aggroRange();
        Player t = target == null ? null : Bukkit.getPlayer(target);
        if (tick % 10 == 0) {
            if (t != null && !canChase(t, aggro * 1.5)) t = null;
            if (t == null) {
                for (Player p : at.getNearbyPlayers(aggro)) {
                    if (canChase(p, aggro) && (t == null || flatDistance(p) < flatDistance(t))) t = p;
                }
            }
            target = t == null ? null : t.getUniqueId();
        }
        if (t == null || !fights(t) || !t.getWorld().equals(at.getWorld())) {
            if (tick % 20 == 0) {
                Location home = home();
                if (at.distanceSquared(home) > 16) mob.getPathfinder().moveTo(home, 1);
            }
            return;
        }
        if (tick >= gapUntil && tick % 2 == 0) {
            Attack next = choose(t);
            if (next != null) {
                begin(next, t);
                return;
            }
        }
        double reach = 1.5 + mob.getWidth() / 2;
        if (flatDistance(t) > reach || Math.abs(t.getY() - at.getY()) > 3) {
            if (tick % 10 == 0) {
                mob.getPathfinder().moveTo(t, 1);
                unstick(at, t);
            }
        } else {
            mob.getPathfinder().stopPathfinding();
            face(t.getLocation());
            stuckCheck = null;
        }
    }

    /** Big mobs get caught on trees. After two seconds without progress, hop towards the target. */
    private void unstick(Location at, Player t) {
        if (tick % 40 != 0) return;
        if (stuckCheck != null && stuckCheck.getWorld().equals(at.getWorld()) && stuckCheck.distanceSquared(at) < 1) {
            Vector v = t.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (v.lengthSquared() > 0.01) mob.setVelocity(v.normalize().multiply(0.6).setY(0.6));
        }
        stuckCheck = at;
    }

    private boolean ready(Attack a) {
        return tick >= readyAt.getOrDefault(a.id, 0);
    }

    private Attack choose(Player t) {
        Fight f = def.fight();
        if (f.special != null && ready(f.special) && f.special.wants(this, t)) return f.special;
        List<Attack> options = f.attacks.stream().filter(a -> ready(a) && a.wants(this, t)).toList();
        return options.isEmpty() ? null : options.get(ThreadLocalRandom.current().nextInt(options.size()));
    }

    private void begin(Attack a, Player t) {
        readyAt.put(a.id, tick + a.cooldown);
        attackClock = 0;
        attackTick = 0;
        stuckCheck = null;
        mob.getPathfinder().stopPathfinding();
        face(t.getLocation());
        attack = a.start(this, t);
        plugin.view().play(mob, def, a.animation, tempo());
    }

    private void endAttack(boolean cutShort) {
        if (attack == null) return;
        Attack done = attack.attack();
        attack = null;
        gapUntil = tick + plugin.settings().attackGap();
        if (cutShort) {
            if (hasBody()) plugin.view().stop(mob, def, done.animation);
        } else if (hasBody()) def.fight().attackEnded(this, done);
    }

    private void standStill() {
        mob.getPathfinder().stopPathfinding();
        Vector v = mob.getVelocity();
        mob.setVelocity(new Vector(0, Math.min(v.getY(), 0), 0));
    }

    void face(Location at) {
        Location me = mob.getLocation();
        double dx = at.getX() - me.getX(), dz = at.getZ() - me.getZ();
        if (dx * dx + dz * dz < 0.01) return;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        mob.setRotation(yaw, 0);
        mob.setBodyYaw(yaw);
    }

    Vector facing() {
        double yaw = Math.toRadians(mob.getLocation().getYaw());
        return new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    /** Is this player within an arc in front of the boss? Anyone touching it always is. */
    boolean inArc(Player p, double degrees) {
        if (flatDistance(p) < 1.2) return true;
        Vector to = p.getLocation().toVector().subtract(mob.getLocation().toVector()).setY(0).normalize();
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, to.dot(facing()))))) <= degrees / 2;
    }

    // ------------------------------------------------------------------ damage

    /**
     * Hurts a player. A plugin that reflects damage can kill the boss in here, and then {@link #mob()} is null.
     * @return whether it landed (no other plugin stopped it) and the boss is still alive
     */
    boolean hit(Player p, double amount) {
        if (!canHurt(p)) return false;
        landed = false;
        pendingDamage = amount;
        try {
            p.setNoDamageTicks(0); // a slap from a zombie must not swallow the boss's hit
            p.damage(amount, mob);
        } finally {
            pendingDamage = -1;
        }
        if (landed) idleTicks = 0;
        return landed && mob != null;
    }

    double pendingDamage() {
        return pendingDamage;
    }

    void hitLanded() {
        landed = true;
    }

    void ignitedBy(Player p) {
        lastIgniter = p;
    }

    Player lastIgniter() {
        return lastIgniter;
    }

    /** Called with the final damage just before the server applies it to the body. */
    void hurt(UUID by, String name, double amount) {
        double real = Math.min(amount, health);
        health -= real;
        if (health < 0.001) health = 0;
        if (by != null) {
            idleTicks = 0;
            damage.merge(by, real, Double::sum);
            names.put(by, name);
        }
        if (health > 0) showHealth(amount);
        else mob.setHealth(Math.min(mob.getHealth(), Math.max(0.01, amount * 0.99))); // this hit kills the body
    }

    /** Puts the body back after a hit that was bigger than its capped health. */
    double bodyHealth() {
        return Math.max(1, health * bodyScale);
    }

    void heal(double amount) {
        if (health >= maxHealth || health <= 0) return;
        health = Math.min(maxHealth, health + amount);
        showHealth(0);
    }

    // ------------------------------------------------------------------ boss bar

    private BossBar newBar() {
        return BossBar.bossBar(def.name(), 1, def.barColor(), def.barStyle());
    }

    private void updateBar() {
        Component title = def.name();
        if (stunned()) title = title.append(plugin.messages().get("bar.stunned"));
        else if (exposed()) title = title.append(plugin.messages().get("bar.weakened"));
        else if (enraged) title = title.append(plugin.messages().get("bar.enraged"));
        bar.name(title);
        bar.progress((float) Math.max(0, Math.min(1, health / maxHealth)));

        Set<UUID> near = new HashSet<>();
        if (hasBody()) within(plugin.settings().bossbarRange()).forEach(p -> near.add(p.getUniqueId()));
        barViewers.removeIf(id -> {
            if (near.contains(id)) return false;
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.hideBossBar(bar);
            return true;
        });
        for (UUID id : near) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && barViewers.add(id)) p.showBossBar(bar);
        }
    }

    void forgetViewer(Player p) {
        barViewers.remove(p.getUniqueId());
        if (p.equals(lastIgniter)) lastIgniter = null;
    }

    /** x, y, z and world for the messages. */
    TagResolver place() {
        return TagResolver.resolver(Messages.with("x", (long) Math.floor(x)), Messages.with("y", (long) Math.floor(y)),
            Messages.with("z", (long) Math.floor(z)), Messages.with("world", world));
    }

    String where() {
        return world + " " + Math.round(x) + " " + Math.round(y) + " " + Math.round(z);
    }
}
