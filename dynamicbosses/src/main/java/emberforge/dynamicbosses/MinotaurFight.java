package emberforge.dynamicbosses;

import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Fast. Gets faster when nearly dead, and knocks itself out when its charge meets a wall. */
final class MinotaurFight extends Fight {

    private final double enrageBelow, enrageSpeed, stunMultiplier;

    MinotaurFight(Section s) {
        enrageBelow = s.num("enrage-below", 0, 1);
        enrageSpeed = s.num("enrage-speed", 1, 4);
        stunMultiplier = s.num("stun-damage-multiplier", 0, 100);
        int stunTicks = s.integer("stun-ticks", 0, 12_000);
        Section a = s.sub("attacks");
        int shieldTicks = a.sub("chop").integer("shield-disable-ticks", 0, 12_000);
        double knockback = a.sub("sweep").num("knockback", 0, 4);
        attacks = List.of(
            new Strike("chop", "attack_1", a.sub("chop"), 100, true, "entity.ravager.attack", (b, p, blocking) -> {
                if (!blocking) return;
                p.clearActiveItem();
                p.setCooldown(Material.SHIELD, shieldTicks);
                Keys.sound(p.getLocation(), 1, 0.8f, "item.shield.break");
            }),
            new Strike("sweep", "attack_2", a.sub("sweep"), a.sub("sweep").num("arc", 10, 360), false, "entity.player.attack.sweep",
                (b, p, blocking) -> Effects.push(p, b.mob().getLocation(), knockback, 0.3)));
        special = new Charge(a.sub("charge"), stunTicks);
    }

    @Override
    double damageTaken(Boss boss, EntityDamageEvent event, Entity direct) {
        return boss.stunned() ? stunMultiplier : 1;
    }

    @Override
    double tempo(Boss boss) {
        return boss.health() < boss.maxHealth() * enrageBelow ? enrageSpeed : 1;
    }

    private static final class Charge extends Attack {

        private final double damage, distance, speed, width, knockback;
        private final int hitTick, lockTick, stunTicks;

        Charge(Section s, int stunTicks) {
            super("charge", "special", s);
            this.stunTicks = stunTicks;
            damage = s.num("damage", 0, 10_000);
            distance = s.num("distance", 1, 64);
            speed = s.num("speed", 0.1, 3);
            width = s.num("width", 0.5, 10);
            knockback = s.num("knockback", 0, 4);
            hitTick = hitTick(s);
            lockTick = Math.max(1, hitTick * 7 / 10);
        }

        @Override
        boolean wants(Boss boss, Player target) {
            double d = boss.flatDistance(target);
            return d >= 5 && d <= distance && Math.abs(target.getY() - boss.mob().getY()) < 3 && boss.mob().hasLineOfSight(target);
        }

        @Override
        Run start(Boss boss, Player target) {
            return new Run(boss) {
                private final Set<UUID> hit = new HashSet<>();
                private Vector direction;
                private Location from, last;
                private int lastMove, blocked;
                private boolean over;

                @Override
                void tick(int t) {
                    Location at = boss.mob().getLocation();
                    if (t < lockTick) {
                        if (boss.canHurt(target)) boss.face(target.getLocation());
                        if (t % 8 == 4) { // two stomps in the animation, then the head goes down
                            Keys.sound(at, 2, 0.6f, "entity.ravager.step");
                            Effects.impact(at, 0.6);
                        }
                        return;
                    }
                    if (direction == null) {
                        direction = boss.facing();
                        from = at;
                        Keys.sound(at, 2, 0.8f, "entity.ravager.roar");
                    }
                    if (t < hitTick) {
                        if (t % 3 == 0) Effects.line(at, direction, distance, Color.fromRGB(230, 60, 40));
                        return;
                    }
                    if (!over) run(at, t);
                }

                private void run(Location at, int t) {
                    if (boss.now() == lastMove) return; // enraged: two animation ticks in one server tick
                    lastMove = boss.now();
                    double step = speed * tempo(boss);
                    if (from.distanceSquared(at) >= distance * distance || t > hitTick + distance / speed + 10) {
                        over = true;
                        return;
                    }
                    // Barely moved since the last tick although we are pushing: something is in the way
                    // (never moving at all is lag, not a wall; a wall right in front is seen below)
                    boolean stuck = last != null && from.distanceSquared(at) > 0.25 && last.distanceSquared(at) < step * step * 0.04;
                    blocked = stuck ? blocked + 1 : 0;
                    last = at;
                    if (blocked >= 3 || wallAhead(at, step)) {
                        over = true;
                        Effects.impact(at.clone().add(0, 1, 0), 1);
                        Keys.sound(at, 2, 0.7f, "entity.ravager.stunned");
                        boss.stun(stunTicks);
                        return;
                    }
                    for (Player p : boss.targets(width)) {
                        if (Math.abs(p.getY() - at.getY()) > 3 || !hit.add(p.getUniqueId())) continue;
                        if (boss.hit(p, damage) && !p.isDead()) p.setVelocity(direction.clone().multiply(knockback).setY(0.45));
                    }
                    if (boss.mob() == null) return; // killed by reflected damage
                    Keys.particle(at, 6, 0.5, 0.02, "campfire_cosy_smoke");
                    boss.mob().setVelocity(direction.clone().multiply(step).setY(boss.mob().getVelocity().getY()));
                }

                /** Looks above what the boss can step over. */
                private boolean wallAhead(Location at, double step) {
                    double reach = boss.mob().getWidth() / 2 + step + 0.1;
                    for (double up = 1.6; up <= 2.6; up += 1) {
                        if (at.getWorld().rayTraceBlocks(at.clone().add(0, up, 0), direction, reach, FluidCollisionMode.NEVER, true) != null) return true;
                    }
                    return false;
                }
            };
        }

        private static double tempo(Boss boss) {
            return boss.def().fight().tempo(boss);
        }
    }
}
