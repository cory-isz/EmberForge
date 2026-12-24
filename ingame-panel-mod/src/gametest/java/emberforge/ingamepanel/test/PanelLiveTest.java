package emberforge.ingamepanel.test;

import emberforge.ingamepanel.client.PanelNet;
import emberforge.ingamepanel.client.PanelScreen;
import emberforge.ingamepanel.client.PanelState;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.Text;

/** Joins a real Paper server running the IngamePanel plugin and uses every part of the panel. */
final class PanelLiveTest {
    private PanelLiveTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("Live test failed: " + what);
    }

    static void run(ClientGameTestContext context) {
        context.runOnClient(client -> {
            PanelNet.offline = false;
            PanelState.reset();
            client.setScreen(new TitleScreen());
            ConnectScreen.connect(new TitleScreen(), client, ServerAddress.parse("127.0.0.1:25565"),
                    new ServerInfo("Paper test", "127.0.0.1:25565", ServerInfo.ServerType.OTHER), false, null);
        });
        context.waitFor(client -> client.world != null && client.player != null, 1200);
        context.waitTicks(40);

        context.runOnClient(client -> {
            check(PanelNet.canTalk(), "the client can't send on the panel channel (plugin channel not registered)");
            client.setScreen(new PanelScreen());
        });
        context.waitFor(client -> PanelState.authed, 200);
        context.waitFor(client -> PanelState.console.size() > 3, 200);

        // Console: run a command as console and see it come back in the log.
        context.runOnClient(client -> PanelNet.command("say hello from the panel"));
        context.waitFor(client -> PanelState.console.stream().anyMatch(l -> l.contains("hello from the panel")), 200);
        context.takeScreenshot("live-console");

        // Files: list the root, open server.properties.
        context.runOnClient(client -> ((PanelScreen) client.currentScreen).showTab("FILES"));
        context.waitFor(client -> PanelState.dirLoaded && PanelState.dir.stream().anyMatch(e -> e.name().equals("server.properties")), 200);
        context.takeScreenshot("live-files");

        // Secrets stay hidden, and saving keeps the real value.
        context.runOnClient(client -> PanelNet.readFile("plugins/Test/config.yml"));
        context.waitFor(client -> "plugins/Test/config.yml".equals(PanelState.filePath), 200);
        context.runOnClient(client -> {
            check(!PanelState.fileContent.contains("secret123"), "the token reached the client");
            check(PanelState.fileContent.contains("***HIDDEN***"), "the token wasn't masked");
        });
        context.takeScreenshot("live-editor");
        context.runOnClient(client -> {
            PanelState.status = "";
            PanelNet.save("plugins/Test/config.yml", PanelState.fileContent + "added: yes\n");
        });
        context.waitFor(client -> PanelState.status.startsWith("Saved"), 200);
        context.runOnClient(client -> { PanelState.filePath = null; PanelNet.readFile("plugins/Test/config.yml"); });
        context.waitFor(client -> PanelState.filePath != null && PanelState.fileContent.contains("added: yes"), 200);

        // A path outside the server folder is refused.
        context.runOnClient(client -> { PanelState.status = ""; PanelNet.readFile("../../etc/passwd"); });
        context.waitFor(client -> !PanelState.status.isEmpty(), 200);
        context.runOnClient(client -> check(!PanelState.statusOk, "reading outside the server folder wasn't refused"));

        // A big save goes over in several pieces.
        StringBuilder big = new StringBuilder();
        for (int k = 0; k < 6000; k++) big.append("line ").append(k).append(" of a big file for the chunked save test\n");
        String bigText = big.toString();
        context.runOnClient(client -> { PanelState.status = ""; PanelNet.save("plugins/Test/big.txt", bigText); });
        context.waitFor(client -> !PanelState.status.isEmpty(), 200);
        context.runOnClient(client -> check(PanelState.statusOk, "big save failed: " + PanelState.status));

        // Plugins
        context.runOnClient(client -> ((PanelScreen) client.currentScreen).showTab("PLUGINS"));
        context.waitFor(client -> PanelState.pluginsLoaded && PanelState.plugins.stream()
                .anyMatch(p -> p.name().equals("IngamePanel") && p.state().equals("running")), 200);
        context.takeScreenshot("live-plugins");

        // Players: whitelist someone and see the list update.
        context.runOnClient(client -> ((PanelScreen) client.currentScreen).showTab("PLAYERS"));
        context.waitFor(client -> PanelState.playersLoaded && PanelState.online.stream().anyMatch(p -> p.name().equals("PanelTest")), 200);
        context.runOnClient(client -> PanelNet.playerAction("wl_add", "Steve", ""));
        context.waitFor(client -> PanelState.whitelist.contains("Steve"), 200);
        context.runOnClient(client -> PanelNet.playerAction("wl_add", "bad name;op", ""));
        context.takeScreenshot("live-players");

        // Server info
        context.runOnClient(client -> ((PanelScreen) client.currentScreen).showTab("SERVER"));
        context.waitFor(client -> PanelState.infoLoaded, 200);
        context.takeScreenshot("live-server");

        context.runOnClient(client -> {
            client.setScreen(null);
            if (client.getNetworkHandler() != null) client.getNetworkHandler().getConnection().disconnect(Text.literal("Test done"));
        });
        context.waitFor(client -> client.world == null, 400);
        context.runOnClient(client -> client.setScreen(new TitleScreen()));
        context.waitTicks(5);
    }
}
