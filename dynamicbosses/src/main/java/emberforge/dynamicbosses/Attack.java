package emberforge.dynamicbosses;

import org.bukkit.entity.Player;

/** One attack. Ticks are animation ticks: they run faster when the boss is enraged, like the animation does. */
abstract class Attack {

    final String id;
    final String animation;
    final int cooldown;
    final int length;

    Attack(String id, String animation, Section s) {
        this.id = id;
        this.animation = animation;
        this.cooldown = s.integer("cooldown", 0, 72_000);
        this.length = s.integer("length", 1, 1200);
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
