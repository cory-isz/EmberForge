package emberforge.dynamicbosses;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Heals on snow and ice. Fire hurts it more and stops the healing. */
final class YetiFight extends Fight {

    private static final Set<Material> COLD = EnumSet.of(Material.SNOW, Material.SNOW_BLOCK, Material.POWDER_SNOW,
        Material.ICE, Material.PACKED_ICE, Material.BLUE_ICE, Material.FROSTED_ICE);

    private final double heal, fire;
    private final int noHealTicks;

    YetiFight(Section s) {
        heal = s.num("heal-per-second", 0, 10_000);
        fire = s.num("fire-damage-multiplier", 0, 100);
        noHealTicks = s.integer("fire-stops-healing-ticks", 0, 72_000);
        Section a = s.sub("attacks");
        int slowTicks = a.sub("pound").integer("slowness-ticks", 0, 12_000);
        int slowLevel = a.sub("pound").integer("slowness-level", 1, 10);
        int freezeTicks = a.sub("swipe").integer("freeze-ticks", 0, 12_000);
        attacks = List.of(
            new Strike("pound", "attack_1", a.sub("pound"), 360, false, "entity.polar_bear.warning", (b, p, blocking) -> {
                if (slowTicks > 0) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slowTicks, slowLevel - 1));
            }),
            new Strike("swipe", "attack_2", a.sub("swipe"), a.sub("swipe").num("arc", 10, 360), false, "entity.polar_bear.warning",
                (b, p, blocking) -> p.setFreezeTicks(Math.min(p.getMaxFreezeTicks() + 100, p.getFreezeTicks() + freezeTicks))));
        special = new Spikes(a.sub("spikes"));
    }

    @Override
    boolean ignoresCold() {
        return true;
    }

    @Override
    double damageTaken(Boss boss, EntityDamageEvent event, Entity direct) {
        if (!burns(event, direct)) return 1;
        boss.blockHealing(noHealTicks);
        return fire;
    }

    /** Burning, a flaming arrow, or a Fire Aspect weapon. */
    private static boolean burns(EntityDamageEvent event, Entity direct) {
        if (BossListener.isFire(event)) return true;
        if (direct instanceof Projectile) return direct.getFireTicks() > 0;
        return direct instanceof Player p && event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
            && p.getInventory().getItemInMainHand().containsEnchantment(Enchantment.FIRE_ASPECT);
    }

    @Override
    void everySecond(Boss boss) {
        if (heal <= 0 || boss.healingBlocked() || boss.health() >= boss.maxHealth()) return;
        Block feet = boss.mob().getLocation().add(0, 0.05, 0).getBlock();
        if (!COLD.contains(feet.getType()) && !COLD.contains(feet.getRelative(0, -1, 0).getType())) return;
        boss.heal(heal);
        Keys.particle(boss.mob().getLocation().add(0, 1.5, 0), 10, 0.8, 0.02, "snowflake");
    }

    /** Marks the ground under several players, then ice shoots up there. */
    private static final class Spikes extends Attack {

        private final double damage, radius, range;
        private final int maxTargets, warnTick, hitTick;

        Spikes(Section s) {
            super("spikes", "special", s);
            damage = s.num("damage", 0, 10_000);
            radius = s.num("radius", 0.5, 16);
            range = s.num("range", 2, 64);
            maxTargets = s.integer("max-targets", 1, 100);
            hitTick = hitTick(s);
            warnTick = Math.max(1, hitTick - s.integer("warning-ticks", 1, 1200));
        }

        @Override
        boolean wants(Boss boss, Player target) {
            return boss.flatDistance(target) <= range;
        }

        @Override
        Run start(Boss boss, Player target) {
            return new Run(boss) {
                private final List<Location> spots = new ArrayList<>();

                @Override
                void tick(int t) {
                    if (t == 1) Keys.sound(boss.mob().getLocation(), 2, 0.5f, "entity.polar_bear.warning");
                    if (t < warnTick && boss.canHurt(target)) boss.face(target.getLocation());
                    if (t == warnTick) {
                        boss.targets(range).stream().limit(maxTargets).forEach(p -> spots.add(groundBelow(p.getLocation())));
                        spots.forEach(s -> Keys.sound(s, 1.5f, 0.6f, "block.glass.break"));
                    }
                    if (t >= warnTick && t < hitTick && (t - warnTick) % 3 == 0) {
                        for (Location s : spots) {
                            Effects.outline(s, radius, 360, null, Color.fromRGB(120, 200, 255));
                            Keys.particle(s, 8, radius / 2, 0.02, "snowflake");
                        }
                    }
                    if (t == hitTick) erupt();
                }

                private void erupt() {
                    Set<UUID> hit = new HashSet<>(); // overlapping spikes hurt once
                    for (Location s : spots) {
                        Keys.sound(s, 1.5f, 0.8f, "block.glass.break");
                        Keys.blockBurst(s, Material.PACKED_ICE.createBlockData(), 40, radius / 2);
                        for (int i = 0; i < 3; i++) spike(boss, s, i);
                        for (Player p : s.getNearbyPlayers(radius + 1, 4)) {
                            Location l = p.getLocation();
                            double dy = l.getY() - s.getY();
                            if (Math.hypot(l.getX() - s.getX(), l.getZ() - s.getZ()) > radius || dy < -1 || dy > 2.5) continue;
                            if (hit.add(p.getUniqueId()) && boss.hit(p, damage) && !p.isDead()) p.setVelocity(p.getVelocity().setY(0.5));
                        }
                    }
                }
            };
        }

        private static Location groundBelow(Location at) {
            Location l = at.clone();
            for (int i = 0; i < 6; i++) {
                Block below = l.clone().subtract(0, 0.1, 0).getBlock();
                if (!below.isPassable()) return l;
                l.setY(below.getY());
            }
            return at;
        }

        private static void spike(Boss boss, Location at, int i) {
            double angle = Math.PI * 2 / 3 * i;
            float height = 2.6f - 0.6f * i, width = 0.5f;
            Location l = at.clone().add(Math.cos(angle) * 0.6, 0, Math.sin(angle) * 0.6);
            l.setYaw(0);
            l.setPitch(0);
            BlockDisplay display = at.getWorld().spawn(l, BlockDisplay.class, d -> {
                d.setPersistent(false);
                d.setBlock(Material.PACKED_ICE.createBlockData());
                d.setTransformation(new Transformation(new Vector3f(-width / 2, 0, -width / 2), new Quaternionf(), new Vector3f(width, height, width), new Quaternionf()));
            });
            boss.addProp(display, 16);
        }
    }
}
