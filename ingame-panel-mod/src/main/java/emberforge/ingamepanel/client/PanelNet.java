package emberforge.ingamepanel.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Sends requests to the server plugin and files its answers into PanelState. */
public final class PanelNet {
    private PanelNet() {}

    /** Only for the screenshot test: pretend the plugin is there and send nothing. */
    public static boolean offline;

    public static boolean canTalk() {
        if (offline) return true;
        return MinecraftClient.getInstance().getNetworkHandler() != null && ClientPlayNetworking.canSend(PanelPayload.ID);
    }

    public static void send(Proto.Out out) {
        if (offline || !canTalk()) return;
        ClientPlayNetworking.send(new PanelPayload(out.build()));
    }

    public static void hello() { send(new Proto.Out(Proto.HELLO).i(Proto.VERSION)); }
    public static void close() { send(new Proto.Out(Proto.CLOSE)); }
    public static void command(String cmd) { send(new Proto.Out(Proto.CMD).s(cmd)); }
    public static void listDir(String path) { send(new Proto.Out(Proto.LIST_DIR).s(path)); }
    public static void readFile(String path) { send(new Proto.Out(Proto.READ_FILE).s(path)); }
    public static void delete(String path) { send(new Proto.Out(Proto.DELETE).s(path)); }
    public static void rename(String path, String name) { send(new Proto.Out(Proto.RENAME).s(path).s(name)); }
    public static void makeFolder(String parent, String name) { send(new Proto.Out(Proto.MKDIR).s(parent).s(name)); }
    public static void plugins() { send(new Proto.Out(Proto.PLUGINS)); }
    public static void pluginToggle(String file) { send(new Proto.Out(Proto.PLUGIN_TOGGLE).s(file)); }
    public static void pluginDelete(String file) { send(new Proto.Out(Proto.PLUGIN_DELETE).s(file)); }
    public static void pluginAdd(String url) { send(new Proto.Out(Proto.PLUGIN_ADD_URL).s(url)); }
    public static void players() { send(new Proto.Out(Proto.PLAYERS)); }
    public static void playerAction(String action, String name, String reason) {
        send(new Proto.Out(Proto.PLAYER_ACTION).s(action).s(name).s(reason));
    }
    public static void info() { send(new Proto.Out(Proto.SERVER_INFO)); }
    public static void serverAction(String action) { send(new Proto.Out(Proto.SERVER_ACTION).s(action)); }

    /** Client to server packets are small, so a file goes over in pieces. */
    public static void save(String path, String content) {
        byte[] data = content.getBytes(StandardCharsets.UTF_8);
        send(new Proto.Out(Proto.SAVE_BEGIN).s(path).i(data.length));
        for (int at = 0; at < data.length; at += Proto.CHUNK) {
            send(new Proto.Out(Proto.SAVE_CHUNK).bytes(Arrays.copyOfRange(data, at, Math.min(data.length, at + Proto.CHUNK))));
        }
        send(new Proto.Out(Proto.SAVE_END));
    }

    public static void receive(byte[] data) {
        try {
            Proto.In in = new Proto.In(data);
            int op = in.op();
            switch (op) {
                case Proto.AUTH -> {
                    PanelState.authed = in.z();
                    PanelState.authMessage = in.s();
                    PanelState.perms = in.i();
                    if (PanelState.authed) PanelState.serverName = PanelState.authMessage;
                }
                case Proto.CONSOLE -> {
                    boolean reset = in.z();
                    int n = in.i();
                    if (reset) PanelState.console.clear();
                    for (int k = 0; k < n; k++) PanelState.console.add(in.s());
                    int over = PanelState.console.size() - PanelState.MAX_CONSOLE;
                    if (over > 0) PanelState.console.subList(0, over).clear();
                    PanelState.consoleVersion++;
                }
                case Proto.DIR -> {
                    PanelState.dirPath = in.s();
                    int n = in.i();
                    PanelState.dir.clear();
                    for (int k = 0; k < n; k++) PanelState.dir.add(new PanelState.Entry(in.s(), in.z(), in.l(), in.l()));
                    PanelState.dirLoaded = true;
                    PanelState.filePath = null;
                }
                case Proto.FILE -> {
                    PanelState.filePath = in.s();
                    PanelState.fileEditable = in.z();
                    PanelState.fileContent = in.s();
                }
                case Proto.RESULT -> {
                    boolean ok = in.z();
                    PanelState.status(ok, in.s());
                }
                case Proto.UPLOAD -> {
                    String folder = Uploader.onServer(in.i(), in.i(), in.i(), in.s());
                    // Show the new file, but never pull someone out of a file they have open.
                    if (folder != null && PanelState.filePath == null && folder.equals(PanelState.dirPath)) listDir(folder);
                }
                case Proto.PLUGIN_LIST -> {
                    int n = in.i();
                    PanelState.plugins.clear();
                    for (int k = 0; k < n; k++)
                        PanelState.plugins.add(new PanelState.PluginJar(in.s(), in.l(), in.s(), in.s(), in.s()));
                    PanelState.pluginsLoaded = true;
                }
                case Proto.PLAYER_LIST -> {
                    PanelState.whitelistOn = in.z();
                    int n = in.i();
                    PanelState.online.clear();
                    for (int k = 0; k < n; k++)
                        PanelState.online.add(new PanelState.OnlinePlayer(in.s(), in.z(), in.s(), in.i(), in.s()));
                    readNames(in, PanelState.whitelist);
                    readNames(in, PanelState.ops);
                    readNames(in, PanelState.bans);
                    PanelState.playersLoaded = true;
                }
                case Proto.INFO -> {
                    int n = in.i();
                    PanelState.info.clear();
                    for (int k = 0; k < n; k++) PanelState.info.add(new String[]{in.s(), in.s()});
                    PanelState.whitelistOn = in.z();
                    PanelState.infoLoaded = true;
                }
                default -> { return; }
            }
            if (MinecraftClient.getInstance().currentScreen instanceof PanelScreen screen) screen.onData(op);
        } catch (IOException e) {
            PanelState.status(false, "Got a message the mod couldn't read. Are the mod and plugin the same version?");
        }
    }

    private static void readNames(Proto.In in, java.util.List<String> into) throws IOException {
        int n = in.i();
        into.clear();
        for (int k = 0; k < n; k++) into.add(in.s());
    }
}
