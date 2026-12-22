package emberforge.dynamicbosses;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import org.bukkit.Bukkit;
import org.bukkit.Location;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Optional WorldGuard and GriefPrevention lookups. */
final class Protection {

    private record Hook(String plugin, Predicate<Location> check) {
    }

    private final Logger log;
    private final List<Hook> hooks = new ArrayList<>();

    Protection(Logger log, Settings settings) {
        this.log = log;
        // The nested classes keep these plugins' classes from loading when they aren't installed.
        if (settings.worldGuard() && Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) hooks.add(new Hook("WorldGuard", l -> InWorldGuard.protects(l)));
        if (settings.griefPrevention() && Bukkit.getPluginManager().isPluginEnabled("GriefPrevention")) hooks.add(new Hook("GriefPrevention", l -> InGriefPrevention.protects(l)));
    }

    String describe() {
        return hooks.isEmpty() ? "none" : String.join(", ", hooks.stream().map(Hook::plugin).toList());
    }

    boolean isProtected(Location at) {
        for (Hook h : List.copyOf(hooks)) {
            try {
                if (h.check().test(at)) return true;
            } catch (LinkageError | RuntimeException e) {
                hooks.remove(h);
                log.log(Level.WARNING, h.plugin() + " could not be checked, its regions are ignored from now on. Is it up to date?", e);
            }
        }
        return false;
    }

    /** For spawning: also keeps some distance from the border. */
    boolean isNearProtected(Location at) {
        for (int x = -8; x <= 8; x += 8) {
            for (int z = -8; z <= 8; z += 8) {
                if (isProtected(at.clone().add(x, 0, z))) return true;
            }
        }
        return false;
    }

    private static final class InWorldGuard {
        static boolean protects(Location at) {
            // size() counts real regions only, not __global__
            return WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery()
                .getApplicableRegions(BukkitAdapter.adapt(at)).size() > 0;
        }
    }

    private static final class InGriefPrevention {
        static boolean protects(Location at) {
            GriefPrevention gp = GriefPrevention.instance;
            return gp != null && gp.dataStore != null && gp.dataStore.getClaimAt(at, true, null) != null;
        }
    }
}
