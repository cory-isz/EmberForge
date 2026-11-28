package emberforge.lungetweaks;

import io.papermc.paper.ServerBuildInfo;
import io.papermc.paper.datapack.DatapackRegistrar;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.net.URI;
import java.util.Objects;

/** Adds the built-in no-hunger Lunge data pack, on Minecraft 1.21.11 and newer (the versions with spears). */
public final class LungeTweaksBootstrap implements PluginBootstrap {
    @Override
    public void bootstrap(BootstrapContext context) {
        String version = ServerBuildInfo.buildInfo().minecraftVersionId();
        if (!hasSpears(version)) {
            context.getLogger().warn("Minecraft " + version + " has no spears or Lunge yet (added in 1.21.11), so the no-hunger Lunge data pack is skipped.");
            return;
        }
        context.getLifecycleManager().registerEventHandler(LifecycleEvents.DATAPACK_DISCOVERY.newHandler(event -> {
            try {
                URI pack = Objects.requireNonNull(this.getClass().getResource("/lungepack"), "lungepack missing").toURI();
                ((DatapackRegistrar) event.registrar()).discoverPack(pack, "lungepack");
                context.getLogger().info("Registered no-hunger Lunge data pack");
            } catch (Exception e) {
                context.getLogger().error("Could not register the no-hunger Lunge data pack", e);
            }
        }));
    }

    /** 1.21.11 and every 26.x+ version. */
    static boolean hasSpears(String version) {
        try {
            String[] p = version.split("[.\\-]");
            int major = Integer.parseInt(p[0]);
            int minor = p.length > 1 ? Integer.parseInt(p[1]) : 0;
            int patch = p.length > 2 && p[2].matches("\\d+") ? Integer.parseInt(p[2]) : 0;
            if (major != 1) {
                return major > 1;
            }
            return minor > 21 || (minor == 21 && patch >= 11);
        } catch (RuntimeException e) {
            return true; // unknown format: assume a new version
        }
    }
}
