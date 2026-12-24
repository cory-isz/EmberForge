package emberforge.ingamepanel.test;

import emberforge.ingamepanel.client.PanelNet;
import emberforge.ingamepanel.client.PanelScreen;
import emberforge.ingamepanel.client.Proto;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/** Opens the panel with made-up server data, goes through every tab and takes a screenshot of each. */
public class PanelScreenshots implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        context.runOnClient(client -> {
            PanelNet.offline = true;
            client.setScreen(new PanelScreen());
            feed();
        });
        context.waitTicks(5);
        context.takeScreenshot("panel-console");

        for (String tab : new String[]{"FILES", "PLUGINS", "PLAYERS", "SERVER"}) {
            context.runOnClient(client -> ((PanelScreen) client.currentScreen).showTab(tab));
            context.waitTicks(3);
            context.takeScreenshot("panel-" + tab.toLowerCase());
        }

        context.runOnClient(client -> {
            PanelScreen screen = (PanelScreen) client.currentScreen;
            screen.showTab("FILES");
            screen.openPrompt("server.properties", "server.properties");
        });
        context.waitTicks(3);
        context.takeScreenshot("panel-rename");

        context.runOnClient(client -> {
            ((PanelScreen) client.currentScreen).showTab("FILES");
            PanelNet.receive(new Proto.Out(Proto.FILE).s("plugins/DiscordSRV/config.yml").z(true)
                    .s("# DiscordSRV\nBotToken: \"***HIDDEN***\"\nChannels: {\"global\": \"123\"}\nDiscordChatChannelMinecraftToDiscord: true\n").build());
        });
        context.waitTicks(3);
        context.takeScreenshot("panel-editor");

        context.runOnClient(client -> client.setScreen(null));
        context.waitTicks(2);

        // CI starts a Paper server with the plugin and sets this, so the mod is tested against the real plugin.
        if (System.getenv("PANEL_E2E") != null) PanelLiveTest.run(context);
    }

    /** Server messages built the same way the plugin builds them, so decoding is tested too. */
    private static void feed() {
        PanelNet.receive(new Proto.Out(Proto.AUTH).z(true).s("Paper 1.21.11").i(255).build());
        Proto.Out con = new Proto.Out(Proto.CONSOLE).z(true).i(6);
        con.s("[02:10:01 INFO]: Starting minecraft server version 1.21.11");
        con.s("[02:10:04 INFO]: [LuckPerms] Enabling LuckPerms v5.5.17");
        con.s("[02:10:05 WARN]: [AltarLegendaryWH] Copper helmet ability threw an error");
        con.s("[02:10:06 INFO]: Done (8.214s)! For help, type \"help\"");
        con.s("[02:11:30 INFO]: Itz_Cory joined the game");
        con.s("[02:11:42 ERROR]: Could not pass event PlayerInteractEvent to ExamplePlugin");
        PanelNet.receive(con.build());
        PanelNet.receive(new Proto.Out(Proto.DIR).s("").i(5)
                .s("plugins").z(true).l(0).l(0)
                .s("world").z(true).l(0).l(0)
                .s("logs").z(true).l(0).l(0)
                .s("server.properties").z(false).l(1532).l(0)
                .s("whitelist.json").z(false).l(212).l(0).build());
        PanelNet.receive(new Proto.Out(Proto.PLUGIN_LIST).i(4)
                .s("LuckPerms-Bukkit-5.5.17.jar").l(2_100_000).s("running").s("LuckPerms").s("5.5.17")
                .s("WorldGuard-7.0.15.jar").l(1_800_000).s("running").s("WorldGuard").s("7.0.15")
                .s("Broken.jar").l(40_000).s("failed").s("Broken").s("1.0")
                .s("OldThing.jar.disabled").l(90_000).s("off").s("").s("").build());
        Proto.Out pl = new Proto.Out(Proto.PLAYER_LIST).z(true).i(2)
                .s("Itz_Cory").z(true).s("survival").i(38).s("world")
                .s("noihroyt").z(true).s("creative").i(72).s("world");
        pl.i(3).s("Itz_Cory").s("noihroyt").s("fn_zen");
        pl.i(2).s("Itz_Cory").s("noihroyt");
        pl.i(1).s("griefer123");
        PanelNet.receive(pl.build());
        PanelNet.receive(new Proto.Out(Proto.INFO).i(5)
                .s("Version").s("Paper 1.21.11")
                .s("Players").s("2 / 20")
                .s("TPS").s("20.0")
                .s("Memory").s("2310 MB / 6144 MB")
                .s("Whitelist").s("on").z(true).build());
        PanelNet.receive(new Proto.Out(Proto.RESULT).z(true).s("Connected to the test server.").build());
    }
}
