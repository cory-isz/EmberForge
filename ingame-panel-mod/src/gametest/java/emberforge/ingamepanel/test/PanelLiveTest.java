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

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("Live test failed: " + what);
    }

    /** waitFor, but a timeout says which step and what the panel had at that point. */
    static void await(ClientGameTestContext context, java.util.function.Predicate<net.minecraft.client.MinecraftClient> ok, String step) {
        try {
            context.waitFor(ok, 300);
        } catch (AssertionError e) {
            String state = context.computeOnClient(client -> "authed=" + PanelState.authed + " status='" + PanelState.status
                    + "' plugins=" + PanelState.plugins + " online=" + PanelState.online + " whitelist=" + PanelState.whitelist
                    + " dir=" + PanelState.dir.size() + " file=" + PanelState.filePath + " info=" + PanelState.info.size());
            throw new AssertionError("Live test failed at: " + step + " | " + state, e);
        }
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
        await(context, client -> PanelState.authed, "step 1");
        await(context, client -> PanelState.console.size() > 3, "step 2");

        // Console: run a command as console and see it come back in the log.
        context.runOnClient(client -> PanelNet.command("say hello from the panel"));
        await(context, client -> PanelState.console.stream().anyMatch(l -> l.contains("hello from the panel")), "step 3");
        context.takeScreenshot("live-console");

        // Files: list the root, open server.properties.
        context.runOnClient(client -> ((PanelScreen) client.currentScreen).showTab("FILES"));
        await(context, client -> PanelState.dirLoaded && PanelState.dir.stream().anyMatch(e -> e.name().equals("server.properties")), "step 4");
        context.takeScreenshot("live-files");

        // Secrets stay hidden, and saving keeps the real value.
        context.runOnClient(client -> PanelNet.readFile("plugins/Test/config.yml"));
        await(context, client -> "plugins/Test/config.yml".equals(PanelState.filePath), "step 5");
        context.runOnClient(client -> {
            check(!PanelState.fileContent.contains("secret123"), "the token reached the client");
            check(PanelState.fileContent.contains("***HIDDEN***"), "the token wasn't masked");
        });
        context.takeScreenshot("live-editor");
        context.runOnClient(client -> {
            PanelState.status = "";
            PanelNet.save("plugins/Test/config.yml", PanelState.fileContent + "added: yes\n");
        });
        await(context, client -> PanelState.status.startsWith("Saved"), "step 6");
        context.runOnClient(client -> { PanelState.filePath = null; PanelNet.readFile("plugins/Test/config.yml"); });
        await(context, client -> PanelState.filePath != null && PanelState.fileContent.contains("added: yes"), "step 7");

        // A path outside the server folder is refused.
        context.runOnClient(client -> { PanelState.status = ""; PanelNet.readFile("../../etc/passwd"); });
        await(context, client -> !PanelState.status.isEmpty(), "step 8");
        context.runOnClient(client -> check(!PanelState.statusOk, "reading outside the server folder wasn't refused"));

        // A big save goes over in several pieces.
        StringBuilder big = new StringBuilder();
        for (int k = 0; k < 6000; k++) big.append("line ").append(k).append(" of a big file for the chunked save test\n");
        String bigText = big.toString();
        context.runOnClient(client -> { PanelState.status = ""; PanelNet.save("plugins/Test/big.txt", bigText); });
        await(context, client -> !PanelState.status.isEmpty(), "step 9");
        context.runOnClient(client -> check(PanelState.statusOk, "big save failed: " + PanelState.status));

        boolean oldPlugin = "1".equals(System.getenv("PANEL_OLD_PLUGIN"));
        context.runOnClient(client -> check(PanelState.has(emberforge.ingamepanel.client.Proto.P_FILE_TOOLS) != oldPlugin, "wrong file tools flag"));
        if (oldPlugin) FileToolsTest.oldPlugin(context);
        else FileToolsTest.run(context);

        // Plugins
        context.runOnClient(client -> ((PanelScreen) client.currentScreen).showTab("PLUGINS"));
        await(context, client -> PanelState.pluginsLoaded && PanelState.plugins.stream()
                .anyMatch(p -> p.name().equals("IngamePanel") && p.state().equals("running")), "step 10");
        context.takeScreenshot("live-plugins");

        // Players: whitelist someone and see the list update.
        context.runOnClient(client -> ((PanelScreen) client.currentScreen).showTab("PLAYERS"));
        await(context, client -> PanelState.playersLoaded && PanelState.online.stream().anyMatch(p -> p.name().equals("PanelTest")), "step 11");
        context.runOnClient(client -> PanelNet.playerAction("wl_add", "Steve", ""));
        await(context, client -> PanelState.whitelist.contains("Steve"), "step 12");
        context.runOnClient(client -> PanelNet.playerAction("wl_add", "bad name;op", ""));
        context.takeScreenshot("live-players");

        // Server info
        context.runOnClient(client -> ((PanelScreen) client.currentScreen).showTab("SERVER"));
        await(context, client -> PanelState.infoLoaded, "step 13");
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
