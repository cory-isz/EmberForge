package emberforge.dynamicbosses;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Slow and heavy. Shrugs off arrows, hates pickaxes, and is worn out after its special. */
final class GolemFight extends Fight {

    private final double arrows, pickaxes, exposed;
    private final int exposedTicks;

    GolemFight(Section s) {
        arrows = s.num("arrow-damage-multiplier", 0, 100);
        pickaxes = s.num("pickaxe-damage-multiplier", 0, 100);
        exposed = s.num("exposed-damage-multiplier", 0, 100);
        exposedTicks = s.integer("exposed-ticks", 0, 12_000);
        Section a = s.sub("attacks");
        double knockUp = a.sub("slam").num("knock-up", 0, 4);
        double knockback = a.sub("backhand").num("knockback", 0, 4);
        attacks = List.of(
            new Strike("slam", "attack_1", a.sub("slam"), 360, false, "entity.iron_golem.attack",
                (b, p, blocking) -> Effects.push(p, b.mob().getLocation(), 0.2, knockUp)),
            new Strike("backhand", "attack_2", a.sub("backhand"), a.sub("backhand").num("arc", 10, 360), false, "entity.iron_golem.attack",
                (b, p, blocking) -> Effects.push(p, b.mob().getLocation(), knockback, 0.35)));
        special = new Rings(a.sub("rings"));
    }

    @Override
    double damageTaken(Boss boss, EntityDamageEvent event, Entity direct) {
        double m = 1;
        if (direct instanceof AbstractArrow && !(direct instanceof Trident)) m *= arrows;
        if (direct instanceof Player p && event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
            && Tag.ITEMS_PICKAXES.isTagged(p.getInventory().getItemInMainHand().getType())) m *= pickaxes;
        if (boss.exposed()) m *= exposed;
        return m;
    }

    @Override
    void attackEnded(Boss boss, Attack attack) {
        if (attack == special) {
            boss.expose(exposedTicks);
            Keys.sound(boss.mob().getLocation(), 1.5f, 0.6f, "entity.iron_golem.damage");
        }
    }

    /** Rings that run outwards over the ground. Being in the air when one passes avoids it. */
    private static final class Rings extends Attack {

        private static final double THICKNESS = 0.5;

        private final double damage, radius, speed;
        private final List<Integer> ringTicks;

        Rings(Section s) {
            super("rings", "special", s);
            damage = s.num("damage", 0, 10_000);
            radius = s.num("radius", 1, 64);
            speed = s.num("speed", 0.05, 5);
            ringTicks = s.ticks("ring-ticks");
        }

        @Override
        boolean wants(Boss boss, Player target) {
            return boss.flatDistance(target) <= radius * 0.7;
        }

        @Override
        Run start(Boss boss, Player target) {
            return new Run(boss) {
                private final List<Ring> rings = new ArrayList<>();

                @Override
                void tick(int t) {
                    Location at = boss.mob().getLocation();
                    if (t == 1) Keys.sound(at, 2, 0.5f, "block.beacon.activate");
                    if (t < ringTicks.getFirst() && t % 3 == 0) Keys.particle(at.clone().add(0, 3, 0), 12, 0.8, 0.5, "enchant");
                    if (ringTicks.contains(t)) {
                        rings.add(new Ring(at, t, new HashSet<>()));
                        Keys.sound(at, 2, 0.8f, "entity.warden.sonic_boom", "entity.generic.explode");
                    }
                    rings.removeIf(r -> (t - r.born()) * speed > radius);
                    for (Ring r : rings) spread(boss, r, Math.max(0.5, (t - r.born()) * speed), t % 2 == 0);
                }

                @Override
                boolean finished(int t) {
                    return t >= length && t >= ringTicks.getLast() && rings.isEmpty();
                }
            };
        }

        private void spread(Boss boss, Ring ring, double r, boolean draw) {
            Location c = ring.center();
            if (draw) Effects.outline(c, r, 360, new Vector(), Color.fromRGB(190, 240, 90));
            for (Player p : c.getNearbyPlayers(r + 2)) {
                Location l = p.getLocation();
                double d = Math.hypot(l.getX() - c.getX(), l.getZ() - c.getZ());
                if (Math.abs(d - r) > THICKNESS || Math.abs(l.getY() - c.getY()) > 4 || ring.hit().contains(p.getUniqueId()) || inAir(p)) continue;
                if (boss.hit(p, damage)) ring.hit().add(p.getUniqueId());
            }
        }

        private record Ring(Location center, int born, Set<UUID> hit) {
        }
    }

    /** Checked against the world, because clients can lie about standing on the ground. */
    static boolean inAir(Player p) {
        BoundingBox feet = p.getBoundingBox().clone();
        feet.resize(feet.getMinX(), feet.getMinY() - 0.2, feet.getMinZ(), feet.getMaxX(), feet.getMinY() + 0.1, feet.getMaxZ());
        return !p.getWorld().hasCollisionsIn(feet);
    }
}
