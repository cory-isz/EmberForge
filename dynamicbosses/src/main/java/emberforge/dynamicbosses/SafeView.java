package emberforge.dynamicbosses;

import org.bukkit.entity.Mob;

import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** If BetterModel ever fails, the fight goes on with the vanilla mob. */
final class SafeView implements ModelView {

    private final ModelView view;
    private final Logger log;
    private boolean broken;

    SafeView(ModelView view, Logger log) {
        this.view = view;
        this.log = log;
    }

    private <T> T guard(T fallback, Supplier<T> action) {
        if (broken) return fallback;
        try {
            return action.get();
        } catch (LinkageError | RuntimeException e) {
            broken = true;
            log.log(Level.WARNING, "BetterModel failed, so bosses use vanilla mobs until the next restart.", e);
            return fallback;
        }
    }

    private void guard(Runnable action) {
        guard(null, () -> {
            action.run();
            return null;
        });
    }

    @Override
    public boolean attach(Mob mob, BossDef def) {
        return guard(false, () -> view.attach(mob, def));
    }

    @Override
    public void play(Mob mob, BossDef def, String animation, double speed) {
        guard(() -> view.play(mob, def, animation, speed));
    }

    @Override
    public void stop(Mob mob, BossDef def, String animation) {
        guard(() -> view.stop(mob, def, animation));
    }

    @Override
    public void refresh(Mob mob, BossDef def) {
        guard(() -> view.refresh(mob, def));
    }

    @Override
    public boolean death(Mob mob, BossDef def) {
        return guard(false, () -> view.death(mob, def));
    }

    @Override
    public void detach(Mob mob) {
        guard(() -> view.detach(mob));
    }

    @Override
    public void shutdown() {
        guard(view::shutdown);
    }
}
