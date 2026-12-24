package emberforge.minimapblock.test;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.Text;

/** Joins a real Paper server with the real Xaero mods and writes down what happens to the minimap and the map. */
public class XaeroTest implements FabricClientGameTest {
    private static final Path SERVER = Path.of("/tmp/paper");
    private static final Path OUT = Path.of(System.getenv().getOrDefault("RESULTS", "/tmp/results.txt"));
    private static final String OFF = "§n§o§m§i§n§i§m§a§p".replace("§", "\\u00a7");
    private static final String RESET = "§r§e§s§e§t§x§a§e§r§o".replace("§", "\\u00a7");
    private boolean minimap;
    private boolean worldMap;
    private int failed;

    @Override
    public void runTest(ClientGameTestContext context) {
        minimap = FabricLoader.getInstance().isModLoaded("xaerominimap") || FabricLoader.getInstance().isModLoaded("xaerominimapfair");
        worldMap = FabricLoader.getInstance().isModLoaded("xaeroworldmap");
        FabricLoader.getInstance().getAllMods().stream().map(m -> m.getMetadata())
                .filter(m -> m.getId().contains("xaero")).forEach(m -> note("mod " + m.getId() + " " + m.getVersion()));

        if ("authme".equals(System.getenv("CASE"))) { con("authme register XTest pass12345"); context.waitTicks(60); }
        note("== Plugin off: how the mods behave by themselves");
        config("hide-minimap: true", "hide-minimap: false");
        join(context, true);
        if (minimap) check(!off(context), "minimap works before anything is sent");
        shot(context, "1-plugin-off");
        if (minimap) {
            con("title XTest actionbar {\"text\":\"" + OFF + "\"}"); context.waitTicks(20);
            note("code in the action bar turns the minimap off: " + off(context));
            con("tellraw XTest {\"text\":\"" + RESET + "\"}"); context.waitTicks(20);
            check(!off(context), "the reset code brings it back");
            con("tellraw XTest {\"text\":\"" + OFF + "\"}"); context.waitTicks(20);
            check(off(context), "code as a chat message turns the minimap off");
            shot(context, "2-code-by-chat");
            travel(context, "with one code only");
        }
        openMap(context, "3-map-plugin-off");
        leave(context);

        note("== Plugin on (default config)");
        config("hide-minimap: false", "hide-minimap: true");
        join(context, true);
        if (minimap) check(off(context), "minimap is off after joining");
        shot(context, "4-plugin-on");
        openMap(context, "5-map-plugin-on");
        if (minimap) travel(context, "with the plugin");
        shot(context, "6-after-travel");
        openMap(context, "7-map-after-travel");
        con("minimapblock status"); context.waitTicks(10);
        String status = tail(4);
        note(status);
        check(status.contains(minimap ? worldMap ? "XTest: Minimap and World Map" : "XTest: Minimap" : "XTest: World Map"), "/minimapblock status names the right mods");
        if (minimap) {
            config("hide-minimap: true", "hide-minimap: false"); context.waitTicks(20);
            check(!off(context), "hide-minimap: false and a reload brings the minimap back at once");
            config("hide-minimap: false", "hide-minimap: true"); context.waitTicks(20);
            check(off(context), "and hide-minimap: true turns it off again");
        }
        leave(context);

        note("== Kick mode");
        config("when-detected: log", "when-detected: kick");
        boolean stayed = join(context, false);
        check(stayed != minimap, minimap ? "a minimap player is kicked" : "a World Map only player is not kicked");
        shot(context, "8-kick-mode");
        leave(context);
        config("when-detected: kick", "when-detected: log");

        note(failed == 0 ? "ALL CHECKS PASSED" : failed + " CHECKS FAILED");
        if (failed > 0) throw new AssertionError(failed + " checks failed, see results");
    }

    private void travel(ClientGameTestContext context, String how) {
        con("execute in minecraft:the_nether run tp XTest 0 80 0"); context.waitTicks(100);
        check(off(context), "still off in the Nether " + how);
        con("execute in minecraft:overworld run tp XTest 0 -60 0"); context.waitTicks(100);
        check(off(context), "still off back in the Overworld " + how);
        con("kill XTest"); context.waitTicks(20);
        context.runOnClient(client -> { if (client.player != null) client.player.requestRespawn(); });
        context.waitTicks(60);
        context.runOnClient(client -> client.setScreen(null));
        check(off(context), "still off after dying and respawning " + how);
    }

    private void openMap(ClientGameTestContext context, String name) {
        if (!worldMap) return;
        context.runOnClient(client -> client.setScreen(null));
        context.waitTicks(20);
        context.getInput().pressKey(77); // M
        context.waitTicks(60);
        String screen = context.computeOnClient(client -> String.valueOf(client.currentScreen == null ? null : client.currentScreen.getClass().getName()));
        check(screen.startsWith("xaero.map.gui.GuiMap"), "World Map opens (" + name + "): " + screen);
        context.takeScreenshot(name);
        context.runOnClient(client -> client.setScreen(null));
        context.waitTicks(10);
    }

    /** True when the minimap itself says a server turned it off. */
    private boolean off(ClientGameTestContext context) {
        return context.computeOnClient(client -> {
            try {
                Object session = Class.forName("xaero.common.XaeroMinimapSession").getMethod("getCurrentSession").invoke(null);
                Object processor = session.getClass().getMethod("getMinimapProcessor").invoke(session);
                return (Boolean) processor.getClass().getMethod("getNoMinimapMessageReceived").invoke(processor);
            } catch (InvocationTargetException e) {
                throw new AssertionError(e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
    }

    private boolean join(ClientGameTestContext context, boolean mustStay) {
        context.runOnClient(client -> {
            client.setScreen(new TitleScreen());
            ConnectScreen.connect(new TitleScreen(), client, ServerAddress.parse("127.0.0.1:25565"),
                    new ServerInfo("Paper test", "127.0.0.1:25565", ServerInfo.ServerType.OTHER), false, null);
        });
        if (mustStay) context.waitFor(client -> client.world != null && client.player != null, 1200);
        context.waitTicks(120);
        boolean in = context.computeOnClient(client -> client.world != null);
        if (mustStay) check(in, "joined");
        if (in && "authme".equals(System.getenv("CASE"))) {
            note("before the AuthMe login, minimap off: " + (minimap && off(context)));
            con("authme forcelogin XTest"); context.waitTicks(40);
            check(tail(12).contains("[AuthMe] XTest logged in"), "AuthMe login works");
        }
        return in;
    }

    private void leave(ClientGameTestContext context) {
        context.runOnClient(client -> {
            if (client.getNetworkHandler() != null) client.getNetworkHandler().getConnection().disconnect(Text.literal("done"));
        });
        context.waitFor(client -> client.world == null, 400);
        context.runOnClient(client -> client.setScreen(new TitleScreen()));
        context.waitTicks(20);
    }

    private static void shot(ClientGameTestContext context, String name) {
        context.takeScreenshot(name);
    }

    private static void config(String from, String to) {
        try {
            Path file = SERVER.resolve("plugins/MinimapBlock/config.yml");
            String text = Files.readString(file);
            if (!text.contains(from)) throw new AssertionError("config has no " + from);
            Files.writeString(file, text.replace(from, to));
            con("minimapblock reload");
            Thread.sleep(1000);
        } catch (IOException | InterruptedException e) {
            throw new AssertionError(e);
        }
    }

    private static void con(String command) {
        try {
            Files.write(SERVER.resolve("in"), (command + "\n").getBytes(StandardCharsets.UTF_8), StandardOpenOption.WRITE);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static String tail(int lines) {
        try {
            String[] all = Files.readString(SERVER.resolve("paper.log")).split("\n");
            return String.join("\n", Arrays.copyOfRange(all, Math.max(0, all.length - lines), all.length));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private void check(boolean ok, String what) {
        if (!ok) failed++;
        note((ok ? "ok: " : "FAILED: ") + what);
    }

    private static void note(String line) {
        System.out.println("[XaeroTest] " + line);
        try {
            Files.writeString(OUT, line + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
