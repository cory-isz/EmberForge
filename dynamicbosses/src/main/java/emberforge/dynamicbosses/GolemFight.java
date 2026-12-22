package emberforge.dynamicbosses;

import org.bukkit.entity.Entity;
import org.bukkit.event.entity.EntityDamageEvent;

final class GolemFight extends Fight {

    GolemFight(Section s) {
    }

    @Override
    double damageTaken(Boss boss, EntityDamageEvent event, Entity direct) {
        return 1;
    }
}
