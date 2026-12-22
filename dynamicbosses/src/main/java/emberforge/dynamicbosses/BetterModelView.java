package emberforge.dynamicbosses;

import kr.toxicity.model.api.BetterModel;
import kr.toxicity.model.api.animation.AnimationIterator;
import kr.toxicity.model.api.animation.AnimationModifier;
import kr.toxicity.model.api.bukkit.platform.BukkitAdapter;
import kr.toxicity.model.api.data.renderer.ModelRenderer;
import kr.toxicity.model.api.tracker.DummyTracker;
import kr.toxicity.model.api.tracker.EntityTracker;
import kr.toxicity.model.api.tracker.EntityTrackerRegistry;
import kr.toxicity.model.api.tracker.ModelScaler;
import kr.toxicity.model.api.tracker.TrackerModifier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Shows the BetterModel model. This class is only loaded when BetterModel is enabled. */
final class BetterModelView implements ModelView {

    private static final TrackerModifier MODIFIER = TrackerModifier.builder().sightTrace(false).damageAnimation(false).build();

    private final DynamicBosses plugin;
    private final Map<String, Integer> missing = new HashMap<>();
    private final Set<DummyTracker> dying = new HashSet<>();

    BetterModelView(DynamicBosses plugin) {
        this.plugin = plugin;
    }

    private ModelRenderer renderer(BossDef def) {
        ModelRenderer r = BetterModel.modelOrNull(def.model());
        if (r == null) {
            // Models also go missing for a moment while BetterModel starts or reloads
            if (missing.merge(def.model(), 1, Integer::sum) == 20) plugin.getLogger().warning("BetterModel has no model named '" + def.model() + "'. Using the vanilla mob.");
        } else missing.remove(def.model());
        return r;
    }

    /** The live tracker, made again if BetterModel was reloaded. */
    private EntityTracker tracker(Mob mob, BossDef def) {
        ModelRenderer r = renderer(def);
        if (r == null) return null;
        return r.getOrCreate(BukkitAdapter.adapt((org.bukkit.entity.Entity) mob), MODIFIER, t -> t.scaler(ModelScaler.value(def.modelScale())));
    }

    @Override
    public boolean attach(Mob mob, BossDef def) {
        return tracker(mob, def) != null;
    }

    @Override
    public void play(Mob mob, BossDef def, String animation, double speed) {
        EntityTracker t = tracker(mob, def);
        if (t != null) t.animate(animation, once(speed));
    }

    private static AnimationModifier once(double speed) {
        return AnimationModifier.builder().type(AnimationIterator.Type.PLAY_ONCE).priority(10).speed((float) speed).build();
    }

    @Override
    public void stop(Mob mob, BossDef def, String animation) {
        EntityTracker t = tracker(mob, def);
        if (t != null) t.stopAnimation(animation);
    }

    @Override
    public void refresh(Mob mob, BossDef def) {
        if (tracker(mob, def) == null) return;
        EntityTrackerRegistry registry = BetterModel.registryOrNull(mob.getUniqueId());
        if (registry == null) return;
        for (var viewer : List.copyOf(registry.viewedPlayer().toList())) {
            // Removing a viewer sends them the real mob again.
            if (plugin.packs().declined(viewer.uuid())) registry.remove(viewer.player());
        }
    }

    @Override
    public boolean death(Mob mob, BossDef def) {
        ModelRenderer r = renderer(def);
        if (r == null) return false;
        Location at = mob.getLocation();
        at.setYaw(mob.getBodyYaw());
        at.setPitch(0);
        DummyTracker dummy = r.create(BukkitAdapter.adapt(at), MODIFIER, t -> t.scaler(ModelScaler.value(def.modelScale())));
        dying.add(dummy);
        for (Player p : at.getNearbyPlayers(80)) {
            if (!plugin.packs().declined(p.getUniqueId())) dummy.spawn(BukkitAdapter.adapt(p));
        }
        dummy.animate("death", once(1));
        long ticks = r.animation("death").map(a -> Math.round(a.length() * 20.0)).orElse(1L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            dying.remove(dummy);
            dummy.close();
        }, Math.max(1, ticks));
        return true;
    }

    @Override
    public void detach(Mob mob) {
        EntityTrackerRegistry registry = BetterModel.registryOrNull(mob.getUniqueId());
        if (registry != null) registry.close();
    }

    @Override
    public void shutdown() {
        dying.forEach(DummyTracker::close);
        dying.clear();
    }
}
