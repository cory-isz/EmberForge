package emberforge.dynamicbosses;

import org.bukkit.Color;
import org.bukkit.entity.Player;

/** One attack. Ticks are animation ticks: they run faster when the boss is enraged, like the animation does. */
abstract class Attack {

    final String id;
    final String animation;
    final int cooldown;
    final int length;
    final boolean enabled;
    final Color color;
    /** Sound keys, or "none". */
    final String startSound, hitSound;

    Attack(String id, String animation, Section s) {
        this.id = id;
        this.animation = animation;
        this.cooldown = s.integer("cooldown", 0, 72_000);
        this.length = s.integer("length", 1, 1200);
        this.enabled = s.bool("enabled");
        this.color = s.color("color");
        this.startSound = s.sound("start-sound");
        this.hitSound = s.sound("hit-sound");
    }

    /** The animation's hit frame. It has to be inside the attack, or it would never hit. */
    final int hitTick(Section s) {
        int hit = s.integer("hit-tick", 1, 1200);
        if (hit <= length) return hit;
        s.bad("hit-tick", hit, "must not be larger than length");
        return Math.max(1, length / 2);
    }

    abstract boolean wants(Boss boss, Player target);

    abstract Run start(Boss boss, Player target);

    /** One use of an attack. */
    abstract class Run {

        final Boss boss;

        Run(Boss boss) {
            this.boss = boss;
        }

        Attack attack() {
            return Attack.this;
        }

        /** @param t animation tick, starting at 1 and never skipping one */
        abstract void tick(int t);

        boolean finished(int t) {
            return t >= length;
        }
    }
}
