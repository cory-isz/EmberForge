package emberforge.ingamepanel.client;

import java.util.ArrayList;
import java.util.List;

/** Everything the server has sent us; the screen just draws this. */
public final class PanelState {
    private PanelState() {}

    public static final int MAX_CONSOLE = 1500;

    public static boolean authed;
    public static String authMessage = "Connecting to the server plugin...";
    public static String serverName = "";
    public static int perms;

    public static final List<String> console = new ArrayList<>();
    public static int consoleVersion; // bumps on every change so the screen knows to re-wrap

    public record Entry(String name, boolean dir, long size, long modified) {}
    public static String dirPath = "";
    public static final List<Entry> dir = new ArrayList<>();
    public static boolean dirLoaded;

    public static String filePath;      // null = no file open
    public static String fileContent = "";
    public static boolean fileEditable;

    public record PluginJar(String file, long size, String state, String name, String version) {}
    public static final List<PluginJar> plugins = new ArrayList<>();
    public static boolean pluginsLoaded;

    public record OnlinePlayer(String name, boolean op, String mode, int ping, String world) {}
    public static boolean whitelistOn;
    public static final List<OnlinePlayer> online = new ArrayList<>();
    public static final List<String> whitelist = new ArrayList<>();
    public static final List<String> ops = new ArrayList<>();
    public static final List<String> bans = new ArrayList<>();
    public static boolean playersLoaded;

    public static final List<String[]> info = new ArrayList<>();
    public static boolean infoLoaded;

    public static String status = "";
    public static boolean statusOk = true;
    public static long statusAt;

    public static boolean has(int bit) { return (perms & bit) != 0; }

    public static void reset() {
        authed = false;
        authMessage = "Connecting to the server plugin...";
        serverName = "";
        perms = 0;
        console.clear();
        consoleVersion++;
        dirPath = "";
        dir.clear();
        dirLoaded = false;
        filePath = null;
        fileContent = "";
        plugins.clear();
        pluginsLoaded = false;
        online.clear();
        whitelist.clear();
        ops.clear();
        bans.clear();
        playersLoaded = false;
        info.clear();
        infoLoaded = false;
        status = "";
        Uploader.reset();
    }

    public static void status(boolean ok, String msg) {
        statusOk = ok;
        status = msg;
        statusAt = System.currentTimeMillis();
    }
}
