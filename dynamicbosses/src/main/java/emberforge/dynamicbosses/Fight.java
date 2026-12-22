package emberforge.dynamicbosses;

import org.bukkit.entity.Entity;
import org.bukkit.event.entity.EntityDamageEvent;

import java.util.List;

/** The numbers and rules of one boss's fight. Immutable: everything that changes lives in {@link Boss}. */
abstract class Fight {

    /** Basic attacks. */
    List<Attack> attacks = List.of();
    /** Used whenever it is ready and makes sense. Null when turned off. */
    Attack special;

    static Fight read(BossDef.Type type, Section s) {
        return switch (type) {
            case GOLEM -> new GolemFight(s);
            case MINOTAUR -> new MinotaurFight(s);
            case YETI -> new YetiFight(s);
        };
    }

    static List<Attack> on(Attack... all) {
        return java.util.Arrays.stream(all).filter(a -> a.enabled).toList();
    }

    static Attack onOrNull(Attack special) {
        return special.enabled ? special : null;
    }

    /** Multiplier for damage the boss takes. {@code direct} is what touched it: a player, a pet, an arrow. */
    abstract double damageTaken(Boss boss, EntityDamageEvent event, Entity direct);

    /** Movement and attack speed multiplier. */
    double tempo(Boss boss) {
        return 1;
    }

    boolean ignoresCold() {
        return false;
    }

    void everySecond(Boss boss) {
    }

    void attackEnded(Boss boss, Attack attack) {
    }
}
