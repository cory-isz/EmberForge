package emberforge.dynamicbosses;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.List;

/** An attack that lands in one moment: a circle around the boss, an arc in front of it, or one player. */
class Strike extends Attack {

    /** What happens to a player who was hit, besides the damage. */
    interface OnHit {
        void apply(Boss boss, Player player, boolean wasBlocking);
    }

    private static final int AIM_LOCK = 6; // stops turning this many ticks before the hit, so it can be sidestepped

    private final double damage;
    private final double radius;
    private final double arc;
    private final boolean single;
    private final int hitTick;
    private final String windupSound;
    private final OnHit onHit;

    Strike(String id, String animation, Section s, double arc, boolean single, String windupSound, OnHit onHit) {
        super(id, animation, s);
        this.damage = s.num("damage", 0, 10_000);
        this.radius = s.num("radius", 0.5, 64);
        this.arc = arc;
        this.single = single;
        this.hitTick = hitTick(s);
        this.windupSound = windupSound;
        this.onHit = onHit;
    }

    @Override
    boolean wants(Boss boss, Player target) {
        return boss.flatDistance(target) <= radius * 0.9 && Math.abs(target.getY() - boss.mob().getY()) < 4;
    }

    @Override
    Run start(Boss boss, Player target) {
        return new Run(boss) {
            @Override
            void tick(int t) {
                Location at = boss.mob().getLocation();
                if (t == 1) Keys.sound(at, 1.5f, 0.7f, windupSound);
                if (t < hitTick) {
                    if (t < hitTick - AIM_LOCK && boss.canHurt(target)) boss.face(target.getLocation());
                    if (t % 4 == 1) Effects.outline(at, radius, arc, boss.facing(), Color.fromRGB(230, 60, 40));
                } else if (t == hitTick) land(boss, at);
            }
        };
    }

    private void land(Boss boss, Location at) {
        boss.mob().swingMainHand();
        Effects.impact(at.clone().add(boss.facing().multiply(arc < 360 ? 2 : 0)), arc < 360 ? 1 : radius / 2);
        Keys.sound(at, 1.5f, 0.6f, "entity.generic.explode");
        List<Player> hit = boss.targets(radius);
        for (Player p : hit) {
            if (boss.mob() == null) return; // killed by reflected damage
            if (Math.abs(p.getY() - at.getY()) > 4) continue;
            if (arc < 360 && (!boss.inArc(p, arc) || !boss.mob().hasLineOfSight(p))) continue;
            boolean blocking = p.isBlocking();
            if (boss.hit(p, damage) && !p.isDead()) onHit.apply(boss, p, blocking);
            if (single) return;
        }
    }
}
