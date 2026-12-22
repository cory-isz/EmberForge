package emberforge.dynamicbosses;

import org.bukkit.entity.Mob;

/** How the boss looks. The default shows the plain vanilla mob. */
interface ModelView {

    ModelView VANILLA = new ModelView() {
    };

    /** @return whether a model is now shown on this mob */
    default boolean attach(Mob mob, BossDef def) {
        return false;
    }

    default void play(Mob mob, BossDef def, String animation, double speed) {
    }

    default void stop(Mob mob, BossDef def, String animation) {
    }

    /** Called a few times per second: keeps the vanilla mob visible for players without the pack. */
    default void refresh(Mob mob, BossDef def) {
    }

    /** Plays the death animation where the boss died. @return whether the mob should vanish at once */
    default boolean death(Mob mob, BossDef def) {
        return false;
    }

    default void detach(Mob mob) {
    }

    default void shutdown() {
    }

}
