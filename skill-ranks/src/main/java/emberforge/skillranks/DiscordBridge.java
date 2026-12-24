package emberforge.skillranks;

import java.util.UUID;

/** The Discord side, kept behind this interface so the plugin also runs without DiscordSRV. */
interface DiscordBridge {
    /** This player's tier may have changed. */
    void changed(UUID player);

    void close();
}
