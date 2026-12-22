package emberforge.dynamicbosses;

import org.bukkit.entity.Entity;
import org.bukkit.event.entity.EntityDamageEvent;

final class MinotaurFight extends Fight {

    MinotaurFight(Section s) {
    }

    @Override
    double damageTaken(Boss boss, EntityDamageEvent event, Entity direct) {
        return 1;
    }
}
