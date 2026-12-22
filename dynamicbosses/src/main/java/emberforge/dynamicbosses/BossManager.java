package emberforge.dynamicbosses;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.logging.Level;

/** Owns the single boss: when it appears, how it ends, and what is saved. */
final class BossManager {

    enum SpawnResult { OK, ALREADY_ONE, NO_SPOT, BLOCKED }

    private final DynamicBosses plugin;
    private final Store store;
    private Boss boss;
    private boolean searching;
    private int tick;

    BossManager(DynamicBosses plugin, Store store) {
        this.plugin = plugin;
        this.store = store;
    }

    Boss boss() {
        return boss;
    }

    boolean searching() {
        return searching;
    }

    /** Brings back the boss from before the restart. */
    void restore() {
        ConfigurationSection saved = store.savedBoss;
        store.savedBoss = null;
        if (saved != null) {
            BossDef def = plugin.bosses().get(saved.getString("id", ""));
            if (def == null) {
                plugin.getLogger().warning("The saved boss '" + saved.getString("id") + "' is no longer in bosses.yml. It is dropped.");
                store.addLog(saved.getString("id") + " was dropped: no longer in bosses.yml");
            } else {
                try {
                    boss = new Boss(plugin, def, saved);
                    plugin.getLogger().info("Restored " + def.id() + " at " + boss.where() + ".");
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().log(Level.WARNING, "The saved boss can't be read. It is dropped.", e);
                }
            }
        }
        if (store.nextSpawn <= 0) store.nextSpawn = System.currentTimeMillis() + plugin.settings().intervalMillis();
        Bukkit.getWorlds().forEach(w -> removeStrays(w.getEntities()));
        store.save(boss, false);
    }

    /** Bodies are never saved, so this only finds something if another plugin copied or saved one. */
    void removeStrays(Iterable<? extends Entity> entities) {
        for (Entity e : entities) {
            if (e.getPersistentDataContainer().has(plugin.bossKey(), PersistentDataType.STRING) && (boss == null || !boss.isBody(e))) e.remove();
        }
    }

    void tick() {
        tick++;
        if (boss != null) {
            Boss b = boss;
            try {
                if (!b.tick()) {
                    end(b.def().id() + " left after no one fought it", true);
                    plugin.messages().broadcast(plugin.messages().key("left", b.def()), Messages.with("boss", b.def().name()), b.place());
                }
            } catch (RuntimeException e) {
                // Never let one bad tick repeat 20 times a second
                plugin.getLogger().log(Level.SEVERE, "The boss was removed because of an internal error. Please report this.", e);
                end(b.def().id() + " was removed after an error", true);
            }
            if (tick % 100 == 0 && boss != null) store.save(boss, false);
        }
        if (tick % 100 == 0) schedule();
    }

    private void schedule() {
        Settings s = plugin.settings();
        long now = System.currentTimeMillis();
        if (!s.scheduleEnabled() || boss != null || searching || now < store.nextSpawn || SpotFinder.anchors(s).isEmpty()) return;
        BossDef def = pick();
        if (def == null) return;
        spawnNaturally(def, result -> {
            if (result == SpawnResult.OK || result == SpawnResult.ALREADY_ONE) return;
            store.nextSpawn = System.currentTimeMillis() + s.retryMillis();
            store.save(boss, false);
            plugin.getLogger().info("No good spot for " + def.id() + " this time. Trying again in " + s.retryMillis() / 60_000 + " min.");
        });
    }

    private BossDef pick() {
        double total = plugin.bosses().values().stream().mapToDouble(BossDef::weight).sum();
        if (total <= 0) return null;
        double r = ThreadLocalRandom.current().nextDouble(total);
        for (BossDef d : plugin.bosses().values()) if ((r -= d.weight()) < 0) return d;
        return null;
    }

    void spawnNaturally(BossDef def, Consumer<SpawnResult> then) {
        if (boss != null || searching) {
            then.accept(SpawnResult.ALREADY_ONE);
            return;
        }
        searching = true;
        new SpotFinder(plugin, def, spot -> {
            searching = false;
            then.accept(spot == null ? SpawnResult.NO_SPOT : spawnAt(def, spot));
        }).search();
    }

    SpawnResult spawnAt(BossDef def, Location at) {
        if (boss != null || searching) return SpawnResult.ALREADY_ONE;
        Boss b = new Boss(plugin, def, at);
        boss = b; // set first, so our own listeners recognise the body
        if (!b.embody()) {
            boss = null;
            return SpawnResult.BLOCKED;
        }
        store.nextSpawn = System.currentTimeMillis() + plugin.settings().intervalMillis();
        store.addLog(def.id() + " appeared at " + b.where());
        store.save(boss, true);
        announce(b);
        return SpawnResult.OK;
    }

    private void announce(Boss b) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            plugin.messages().send(p, plugin.messages().key("spawn", b.def()), Messages.with("boss", b.def().name()), Messages.with("direction", direction(p, b)), b.place());
        }
        Bukkit.getConsoleSender().sendMessage(b.def().name().append(Component.text(" has appeared at " + b.where(), NamedTextColor.GOLD)));
    }

    /** "about 1200 blocks to the north-east". Never exact. */
    Component direction(Player p, Boss b) {
        Messages m = plugin.messages();
        Location at = b.location();
        if (at == null || !p.getWorld().equals(at.getWorld())) return m.get("direction.other-world");
        double dx = at.getX() - p.getX(), dz = at.getZ() - p.getZ();
        long distance = Math.round(Math.hypot(dx, dz) / 100) * 100;
        if (distance < 100) return m.get("direction.near");
        String[] names = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};
        int i = (int) Math.round(Math.toDegrees(Math.atan2(-dx, dz)) / 45);
        return m.get("direction.far", Messages.with("distance", distance), Messages.with("compass", m.get("compass." + names[Math.floorMod(i, 8)])));
    }

    /** The body died. */
    void died(Boss b) {
        if (b != boss) return;
        boolean vanish = plugin.view().death(b.mob(), b.def());
        Entity body = b.mob();
        boss = null;
        List<String> top = b.damage().entrySet().stream()
            .sorted(Comparator.comparingDouble(e -> -e.getValue())).limit(5)
            .map(e -> b.nameOf(e.getKey()) + " " + Math.round(e.getValue())).toList();
        store.addLog(b.def().id() + " was defeated" + (top.isEmpty() ? "" : " (" + String.join(", ", top) + ")"));
        Set<UUID> earned = plugin.loot().award(b);
        store.save(null, true); // dead and paid out in one write
        Messages m = plugin.messages();
        Component dealt = top.isEmpty() ? Component.empty() : m.get("damage", Messages.with("players", String.join(", ", top)));
        m.broadcast(m.key("defeated", b.def()), Messages.with("boss", b.def().name()), Messages.with("damage", dealt), b.place());
        if (vanish) {
            b.cleanup(false);
            plugin.view().detach(asMob(body));
            plugin.runNextTick(body::remove);
        } else b.cleanup(false); // the vanilla mob falls over by itself
        for (UUID id : earned) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) plugin.loot().deliver(p); // offline or dead: stays saved
        }
    }

    private static org.bukkit.entity.Mob asMob(Entity e) {
        return (org.bukkit.entity.Mob) e;
    }

    /** Ends the boss without loot. */
    void end(String logLine, boolean save) {
        if (boss == null) return;
        Boss b = boss;
        boss = null;
        b.cleanup(true);
        store.addLog(logLine);
        if (save) store.save(null, true);
    }

    /** After /bosses reload. */
    void redefine() {
        if (boss == null) return;
        BossDef fresh = plugin.bosses().get(boss.def().id());
        if (fresh != null) boss.redefine(fresh);
        else plugin.getLogger().info("The current boss is no longer enabled in bosses.yml. It keeps its old settings until it is gone.");
    }

    void shutdown() {
        if (store.savedBoss != null) return; // startup failed before restoring: leave data.yml alone
        store.save(boss, true);
        if (boss != null) boss.cleanup(true);
        boss = null;
    }

    void save(boolean now) {
        store.save(boss, now);
    }

    List<String> history() {
        return new ArrayList<>(store.history);
    }

    /** A shorter interval counts right away. */
    void intervalChanged() {
        store.nextSpawn = Math.min(store.nextSpawn, System.currentTimeMillis() + plugin.settings().intervalMillis());
    }

    long nextSpawn() {
        return store.nextSpawn;
    }
}
