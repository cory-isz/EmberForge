package emberforge.ingamepanel;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

public final class IngamePanel extends JavaPlugin implements PluginMessageListener, Listener {
    private static final int MAX_READ = 512 * 1024;
    private static final int MAX_SAVE = 2 * 1024 * 1024;
    private static final long MAX_DOWNLOAD = 64L * 1024 * 1024;
    private static final int MAX_DIR_ENTRIES = 1000;
    private static final int LINES_PER_PACKET = 250;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.]{1,32}");
    private static final Pattern JAR_NAME = JarNames.PATTERN;

    private ConsoleCapture capture;
    private SafePaths paths;
    private final Set<UUID> watching = new HashSet<>();
    private final Map<UUID, Save> saves = new HashMap<>();
    private Uploads uploads;
    private boolean stopping;

    private static final class Save {
        final Path path;
        final int total;
        final ByteArrayOutputStream data = new ByteArrayOutputStream();
        Save(Path path, int total) { this.path = path; this.total = total; }
    }

    @Override
    public void onEnable() {
        try {
            paths = new SafePaths(Path.of(""));
        } catch (IOException e) {
            getLogger().severe("Can't read the server folder: " + e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        uploads = new Uploads(this, getDataFolder().toPath().resolve("uploads"));
        capture = new ConsoleCapture();
        try {
            capture.attach();
        } catch (Throwable t) {
            getLogger().warning("Console view is off, couldn't hook the log: " + t);
            capture = null;
        }
        getServer().getMessenger().registerOutgoingPluginChannel(this, Proto.CHANNEL);
        getServer().getMessenger().registerIncomingPluginChannel(this, Proto.CHANNEL, this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::flushConsole, 4L, 4L);
        getLogger().info("Ready. Staff with the Ingame Panel mod can open the panel in game.");
        getServer().getScheduler().runTaskLater(this, () -> {
            if (capture != null && capture.history().isEmpty())
                getLogger().warning("Console view isn't receiving log lines on this server.");
            else if (capture != null)
                getLogger().info("Console view is working.");
        }, 20L);
    }

    @Override
    public void onDisable() {
        if (capture != null) capture.detach();
        getServer().getMessenger().unregisterIncomingPluginChannel(this);
        getServer().getMessenger().unregisterOutgoingPluginChannel(this);
        watching.clear();
        saves.clear();
        if (uploads != null) uploads.shutdown();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        watching.remove(e.getPlayer().getUniqueId());
        saves.remove(e.getPlayer().getUniqueId());
        uploads.cancel(e.getPlayer().getUniqueId());
    }

    // ---------------------------------------------------------------- access

    /** AuthMe: a cracked-name player must be logged in, or anyone could join with a staff name. */
    private boolean loggedIn(Player p) {
        Plugin authme = getServer().getPluginManager().getPlugin("AuthMe");
        if (authme == null || !authme.isEnabled()) return true;
        try {
            Class<?> api = Class.forName("fr.xephi.authme.api.v3.AuthMeApi", true, authme.getClass().getClassLoader());
            Object inst = api.getMethod("getInstance").invoke(null);
            Method m = api.getMethod("isAuthenticated", Player.class);
            return Boolean.TRUE.equals(m.invoke(inst, p));
        } catch (Throwable t) {
            return false; // fail closed
        }
    }

    boolean can(Player p, String perm) {
        return p.isOnline() && p.hasPermission("ingamepanel.use") && p.hasPermission(perm) && loggedIn(p);
    }

    private int permBits(Player p) {
        int bits = Proto.P_FILE_TOOLS;
        if (p.hasPermission("ingamepanel.console")) bits |= Proto.P_CONSOLE;
        if (p.hasPermission("ingamepanel.files")) bits |= Proto.P_FILES;
        if (p.hasPermission("ingamepanel.files.edit")) bits |= Proto.P_EDIT;
        if (p.hasPermission("ingamepanel.files.delete")) bits |= Proto.P_DELETE;
        if (p.hasPermission("ingamepanel.plugins")) bits |= Proto.P_PLUGINS;
        if (p.hasPermission("ingamepanel.players")) bits |= Proto.P_PLAYERS;
        if (p.hasPermission("ingamepanel.server")) bits |= Proto.P_SERVER;
        return bits;
    }

    void send(Player p, Proto.Out out) {
        if (p.isOnline()) p.sendPluginMessage(this, Proto.CHANNEL, out.build());
    }

    private void result(Player p, boolean ok, String msg) {
        send(p, new Proto.Out(Proto.RESULT).z(ok).s(msg));
    }

    void audit(Player p, String what) {
        getLogger().info(p.getName() + " (panel): " + what);
    }

    // ---------------------------------------------------------------- incoming

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!Proto.CHANNEL.equals(channel) || message == null || message.length == 0) return;
        byte[] copy = message.clone();
        if (Bukkit.isPrimaryThread()) handle(player, copy);
        else Bukkit.getScheduler().runTask(this, () -> handle(player, copy));
    }

    private void handle(Player p, byte[] data) {
        if (!p.isOnline()) return;
        try {
            Proto.In in = new Proto.In(data);
            int op = in.op();
            if (op == Proto.HELLO) { hello(p, in.i()); return; }
            if (op == Proto.CLOSE) {
                watching.remove(p.getUniqueId());
                saves.remove(p.getUniqueId());
                uploads.cancel(p.getUniqueId());
                return;
            }
            if (!can(p, "ingamepanel.use")) { result(p, false, "You don't have access to the panel."); return; }
            switch (op) {
                case Proto.CMD -> command(p, in.s());
                case Proto.LIST_DIR -> listDir(p, in.s());
                case Proto.READ_FILE -> readFile(p, in.s());
                case Proto.SAVE_BEGIN -> saveBegin(p, in.s(), in.i());
                case Proto.SAVE_CHUNK -> saveChunk(p, in.bytes());
                case Proto.SAVE_END -> saveEnd(p);
                case Proto.DELETE -> delete(p, in.s());
                case Proto.RENAME -> rename(p, in.s(), in.s());
                case Proto.MKDIR -> makeFolder(p, in.s(), in.s());
                case Proto.UPLOAD_BEGIN -> uploadBegin(p, in.i(), in.s(), in.s(), in.i(), in.z());
                case Proto.UPLOAD_CHUNK -> uploads.chunk(p, in.i(), in.bytes());
                case Proto.UPLOAD_END -> uploadEnd(p, in.i());
                case Proto.UPLOAD_CANCEL -> uploads.cancel(p.getUniqueId(), in.i());
                case Proto.PLUGINS -> plugins(p);
                case Proto.PLUGIN_TOGGLE -> pluginToggle(p, in.s());
                case Proto.PLUGIN_DELETE -> pluginDelete(p, in.s());
                case Proto.PLUGIN_ADD_URL -> pluginAdd(p, in.s());
                case Proto.PLAYERS -> players(p);
                case Proto.PLAYER_ACTION -> playerAction(p, in.s(), in.s(), in.s());
                case Proto.SERVER_INFO -> info(p);
                case Proto.SERVER_ACTION -> serverAction(p, in.s());
                default -> { /* unknown op: ignore */ }
            }
        } catch (IOException e) {
            result(p, false, "Bad message from the mod.");
        } catch (RuntimeException e) {
            getLogger().warning("Panel action failed for " + p.getName() + ": " + e);
            result(p, false, "That didn't work: " + e.getMessage());
        }
    }

    private void hello(Player p, int version) {
        if (!can(p, "ingamepanel.use")) {
            boolean auth = loggedIn(p);
            send(p, new Proto.Out(Proto.AUTH).z(false)
                    .s(auth ? "You don't have access to the panel." : "Log in first, then open the panel.").i(0));
            return;
        }
        if (version != Proto.VERSION) {
            send(p, new Proto.Out(Proto.AUTH).z(false)
                    .s("Mod and server plugin versions don't match. Update both.").i(0));
            return;
        }
        int bits = permBits(p);
        send(p, new Proto.Out(Proto.AUTH).z(true).s(getServer().getName() + " " + getServer().getMinecraftVersion()).i(bits));
        if ((bits & Proto.P_CONSOLE) != 0 && capture != null) {
            watching.add(p.getUniqueId());
            sendLines(p, capture.history(), true);
        }
    }

    // ---------------------------------------------------------------- console

    private void flushConsole() {
        if (capture == null) return;
        List<String> lines = capture.drainPending();
        if (lines.isEmpty() || watching.isEmpty()) return;
        for (UUID id : new ArrayList<>(watching)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !can(p, "ingamepanel.console")) { watching.remove(id); continue; }
            sendLines(p, lines, false);
        }
    }

    private void sendLines(Player p, List<String> lines, boolean reset) {
        if (lines.isEmpty() && reset) {
            send(p, new Proto.Out(Proto.CONSOLE).z(true).i(0));
            return;
        }
        for (int start = 0; start < lines.size(); start += LINES_PER_PACKET) {
            List<String> part = lines.subList(start, Math.min(lines.size(), start + LINES_PER_PACKET));
            Proto.Out out = new Proto.Out(Proto.CONSOLE).z(reset && start == 0).i(part.size());
            for (String l : part) out.s(l);
            send(p, out);
        }
    }

    private void command(Player p, String cmd) {
        if (!can(p, "ingamepanel.console")) { result(p, false, "No console access."); return; }
        cmd = cmd.trim();
        while (cmd.startsWith("/")) cmd = cmd.substring(1);
        if (cmd.isEmpty() || cmd.length() > 1000 || cmd.indexOf('\n') >= 0) { result(p, false, "Enter one command."); return; }
        audit(p, "console command: " + cmd);
        boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        if (!ok) result(p, false, "Unknown command: " + cmd.split(" ")[0]);
    }

    // ---------------------------------------------------------------- files

    private void listDir(Player p, String rel) throws IOException {
        if (!can(p, "ingamepanel.files")) { result(p, false, "No file access."); return; }
        Path dir = paths.resolve(rel);
        if (dir == null || !Files.isDirectory(dir)) { result(p, false, "That folder isn't there."); return; }
        List<Path> entries = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
            for (Path e : ds) entries.add(e);
        }
        entries.sort(Comparator.comparing((Path e) -> !Files.isDirectory(e))
                .thenComparing(e -> e.getFileName().toString().toLowerCase(Locale.ROOT)));
        int n = Math.min(entries.size(), MAX_DIR_ENTRIES);
        Proto.Out out = new Proto.Out(Proto.DIR).s(paths.rel(dir)).i(n);
        for (int k = 0; k < n; k++) {
            Path e = entries.get(k);
            boolean isDir = Files.isDirectory(e);
            long size = 0, mod = 0;
            try {
                BasicFileAttributes a = Files.readAttributes(e, BasicFileAttributes.class);
                size = isDir ? 0 : a.size();
                mod = a.lastModifiedTime().toMillis();
            } catch (IOException ignored) { }
            out.s(e.getFileName().toString()).z(isDir).l(size).l(mod);
        }
        send(p, out);
    }

    static boolean looksBinary(byte[] d) {
        int n = Math.min(d.length, 8192);
        for (int k = 0; k < n; k++) if (d[k] == 0) return true;
        return false;
    }

    private static String decode(byte[] d) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(d)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private void readFile(Player p, String rel) throws IOException {
        if (!can(p, "ingamepanel.files")) { result(p, false, "No file access."); return; }
        Path f = paths.resolve(rel);
        if (f == null || !Files.isRegularFile(f)) { result(p, false, "That file isn't there."); return; }
        if (Files.size(f) > MAX_READ) { result(p, false, "That file is too big to open here (over 512 KB)."); return; }
        byte[] d = Files.readAllBytes(f);
        String text = looksBinary(d) ? null : decode(d);
        if (text == null) { result(p, false, "That isn't a text file, so it can't be opened here."); return; }
        boolean editable = can(p, "ingamepanel.files.edit");
        send(p, new Proto.Out(Proto.FILE).s(paths.rel(f)).z(editable).s(Secrets.mask(text)));
    }

    private void saveBegin(Player p, String rel, int total) {
        saves.remove(p.getUniqueId());
        if (!can(p, "ingamepanel.files.edit")) { result(p, false, "You can't edit files."); return; }
        Path f = paths.resolve(rel);
        if (f == null || !Files.isRegularFile(f)) { result(p, false, "That file isn't there anymore."); return; }
        if (total < 0 || total > MAX_SAVE) { result(p, false, "That file is too big to save here."); return; }
        saves.put(p.getUniqueId(), new Save(f, total));
    }

    private void saveChunk(Player p, byte[] chunk) {
        Save s = saves.get(p.getUniqueId());
        if (s == null) return;
        if (s.data.size() + chunk.length > s.total) {
            saves.remove(p.getUniqueId());
            result(p, false, "Save failed: the file came through the wrong size. Try again.");
            return;
        }
        s.data.write(chunk, 0, chunk.length);
    }

    private void saveEnd(Player p) throws IOException {
        Save s = saves.remove(p.getUniqueId());
        if (s == null) { result(p, false, "Save failed, try again."); return; }
        if (!can(p, "ingamepanel.files.edit")) { result(p, false, "You can't edit files."); return; }
        if (s.data.size() != s.total) { result(p, false, "Save failed: part of the file didn't arrive. Try again."); return; }
        String edited = new String(s.data.toByteArray(), StandardCharsets.UTF_8);
        if (!Files.isRegularFile(s.path)) { result(p, false, "That file isn't there anymore."); return; }
        String current = decode(Files.readAllBytes(s.path));
        String restored = Secrets.restore(edited, current == null ? "" : current);
        if (restored == null) {
            result(p, false, "Not saved: a hidden value was moved or renamed. Undo that change, or edit it in the host panel.");
            return;
        }
        Path tmp = s.path.resolveSibling(s.path.getFileName() + ".ingamepanel-tmp");
        Files.writeString(tmp, restored, StandardCharsets.UTF_8);
        try {
            replaceFile(tmp, s.path);
        } finally {
            Files.deleteIfExists(tmp);
        }
        audit(p, "saved " + paths.rel(s.path));
        result(p, true, "Saved " + s.path.getFileName() + ". Most plugins need a reload or restart to use it.");
    }

    private void delete(Player p, String rel) throws IOException {
        if (!can(p, "ingamepanel.files.delete")) { result(p, false, "You can't delete files."); return; }
        Path f = paths.resolve(rel);
        if (f == null || f.equals(paths.root()) || !Files.exists(f, LinkOption.NOFOLLOW_LINKS)) { result(p, false, "That isn't there."); return; }
        if (isOwnJar(f)) { result(p, false, "The panel can't delete itself."); return; }
        if (Files.isDirectory(f, LinkOption.NOFOLLOW_LINKS)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(f)) {
                if (ds.iterator().hasNext()) { result(p, false, "Only empty folders can be deleted here."); return; }
            }
        }
        Files.delete(f);
        audit(p, "deleted " + paths.rel(f));
        result(p, true, "Deleted " + f.getFileName() + ".");
    }

    /** Swaps a finished file in for an old one in one step, keeping its permissions (a start script stays runnable). */
    static void replaceFile(Path tmp, Path target) throws IOException {
        try {
            Files.setPosixFilePermissions(tmp, Files.getPosixFilePermissions(target));
        } catch (UnsupportedOperationException | IOException ignored) { }
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Paper may run a remapped copy of this jar from another folder, so the name in plugins/ counts too. */
    private boolean isOwnJar(Path f) {
        try {
            if (f.toRealPath().equals(getFile().toPath().toRealPath())) return true;
            return f.getFileName().toString().equalsIgnoreCase(getFile().getName())
                    && f.toRealPath().getParent().equals(pluginsDir().toRealPath());
        } catch (IOException e) {
            return false;
        }
    }

    private static String why(IOException e) {
        if (e instanceof java.nio.file.AccessDeniedException) return "the server isn't allowed to write there";
        if (e instanceof java.nio.file.FileAlreadyExistsException) return "that name is already taken";
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    /** Folders the running server needs under their current name, directly in the server folder. */
    private static final Set<String> SERVER_FOLDERS = Set.of("plugins", "config", "libraries", "versions", "logs");

    /** Why this can't be renamed or replaced while the server runs, or null if it can. */
    private String inUse(Path f) {
        if (isOwnJar(f)) return "The panel can't rename or replace itself.";
        if (paths.root().equals(f.getParent()) && SERVER_FOLDERS.contains(f.getFileName().toString().toLowerCase(Locale.ROOT)))
            return "The server is using " + f.getFileName() + ", so it has to keep its name.";
        for (World w : Bukkit.getWorlds()) {
            Path world = w.getWorldFolder().toPath().toAbsolutePath().normalize();
            if (world.startsWith(f) || (f.startsWith(world) && !f.startsWith(world.resolve("datapacks"))))
                return "The world " + w.getName() + " is loaded, so its files can't be renamed or replaced.";
        }
        return null;
    }

    /** Jars are code the server runs, so they also need the plugins permission. */
    private boolean jarAllowed(Player p, String... names) {
        for (String n : names) if (FileNames.isJar(n) && !can(p, "ingamepanel.plugins")) return false;
        return true;
    }

    private void rename(Player p, String rel, String name) {
        if (!can(p, "ingamepanel.files.edit")) { result(p, false, "You can't rename files."); return; }
        Path f = paths.resolve(rel);
        if (f == null || f.equals(paths.root()) || !Files.exists(f, LinkOption.NOFOLLOW_LINKS)) { result(p, false, "That isn't there anymore."); return; }
        String old = f.getFileName().toString();
        String bad = FileNames.problem(name);
        if (bad != null) { result(p, false, bad); return; }
        if (name.equals(old)) { result(p, false, "That's already its name."); return; }
        if (!jarAllowed(p, old, name)) { result(p, false, "You need plugin access to rename jars."); return; }
        String busy = inUse(f);
        if (busy != null) { result(p, false, busy); return; }
        Path to = f.resolveSibling(name);
        try {
            // On Windows a.txt and A.txt are the same file, so changing only the case is fine there.
            if (Files.exists(to, LinkOption.NOFOLLOW_LINKS) && !(name.equalsIgnoreCase(old) && Files.isSameFile(f, to))) {
                result(p, false, name + " already exists here.");
                return;
            }
            Files.move(f, to);
        } catch (IOException e) {
            result(p, false, "Couldn't rename " + old + ": " + why(e));
            return;
        }
        audit(p, "renamed " + paths.rel(f) + " -> " + name);
        result(p, true, "Renamed " + old + " to " + name + ".");
    }

    private void makeFolder(Player p, String parent, String name) {
        if (!can(p, "ingamepanel.files.edit")) { result(p, false, "You can't make folders."); return; }
        Path dir = paths.resolve(parent);
        if (dir == null || !Files.isDirectory(dir)) { result(p, false, "That folder isn't there anymore."); return; }
        String bad = FileNames.problem(name);
        if (bad != null) { result(p, false, bad); return; }
        Path f = dir.resolve(name);
        if (Files.exists(f, LinkOption.NOFOLLOW_LINKS)) { result(p, false, name + " already exists here."); return; }
        try {
            Files.createDirectory(f);
        } catch (IOException e) {
            result(p, false, "Couldn't make the folder: " + why(e));
            return;
        }
        audit(p, "made folder " + paths.rel(f));
        result(p, true, "Made the folder " + name + ".");
    }

    /** Where an upload may go right now, or null after telling the player why not. Checked at the start and again at the end. */
    private Path uploadTarget(Player p, int id, String folder, String name, boolean replace) {
        String no = null;
        Path dir = null;
        if (!can(p, "ingamepanel.files.edit")) no = "You can't upload files.";
        else if ((no = FileNames.problem(name)) == null) {
            dir = paths.resolve(folder);
            if (dir == null || !Files.isDirectory(dir)) no = "That folder isn't there anymore.";
            else if (!jarAllowed(p, name)) no = "You need plugin access to upload jars.";
        }
        if (no != null) { uploads.tell(p, id, Proto.UP_FAILED, 0, no); return null; }
        Path f = dir.resolve(name);
        if (Files.exists(f, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)) no = "A folder or link named " + name + " is already here.";
            else if ((no = inUse(f)) == null && !can(p, "ingamepanel.files.delete")) no = name + " already exists, and you can't replace files.";
            if (no != null) { uploads.tell(p, id, Proto.UP_FAILED, 0, no); return null; }
            if (!replace) { uploads.tell(p, id, Proto.UP_EXISTS, 0, name + " already exists here."); return null; }
        }
        return f;
    }

    private void uploadBegin(Player p, int id, String folder, String name, int total, boolean replace) {
        uploads.cancel(p.getUniqueId());
        if (total < 0 || total > Proto.MAX_UPLOAD) {
            uploads.tell(p, id, Proto.UP_FAILED, 0, "That file is over the " + Proto.MAX_UPLOAD / (1024 * 1024) + " MB limit.");
            return;
        }
        if (uploadTarget(p, id, folder, name, replace) != null) uploads.begin(p, id, folder, name, total, replace);
    }

    private void uploadEnd(Player p, int id) {
        Uploads.Job j = uploads.take(p, id);
        if (j == null) return;
        Path target = uploadTarget(p, id, j.folder, j.name, j.replace);
        if (target == null) uploads.drop(j);
        else uploads.finish(p, j, target, paths.rel(target));
    }

    // ---------------------------------------------------------------- plugins

    private Path pluginsDir() { return paths.root().resolve("plugins"); }

    private void plugins(Player p) throws IOException {
        if (!can(p, "ingamepanel.plugins")) { result(p, false, "No plugin access."); return; }
        // Paper may load a remapped copy from plugins/.paper-remapped, which keeps the jar's file name.
        Map<String, Plugin> loaded = new HashMap<>();
        for (Plugin pl : getServer().getPluginManager().getPlugins()) {
            Path jar = jarOf(pl);
            if (jar != null) loaded.putIfAbsent(jar.getFileName().toString(), pl);
        }
        List<Path> jars = new ArrayList<>();
        Path dir = pluginsDir();
        if (Files.isDirectory(dir)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
                for (Path e : ds) {
                    String n = e.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (Files.isRegularFile(e) && (n.endsWith(".jar") || n.endsWith(".jar.disabled"))) jars.add(e);
                }
            }
        }
        jars.sort(Comparator.comparing(e -> e.getFileName().toString().toLowerCase(Locale.ROOT)));
        Proto.Out out = new Proto.Out(Proto.PLUGIN_LIST).i(jars.size());
        for (Path j : jars) {
            String file = j.getFileName().toString();
            Plugin pl = loaded.get(file.endsWith(".disabled") ? file.substring(0, file.length() - ".disabled".length()) : file);
            String state;
            if (file.toLowerCase(Locale.ROOT).endsWith(".disabled")) state = pl != null ? "off after restart" : "off";
            else if (pl == null) state = "not loaded";
            else state = pl.isEnabled() ? "running" : "failed";
            out.s(file).l(Files.size(j)).s(state)
                    .s(pl == null ? "" : pl.getName())
                    .s(pl == null ? "" : pl.getPluginMeta().getVersion());
        }
        send(p, out);
    }

    /**
     * The jar a plugin was loaded from. Paper remaps plugins and loads a copy, so the class's own
     * location isn't the jar in plugins/; JavaPlugin.getFile() is.
     */
    private static Path jarOf(Plugin pl) {
        try {
            if (pl instanceof JavaPlugin) {
                Method m = JavaPlugin.class.getDeclaredMethod("getFile");
                m.setAccessible(true);
                Object f = m.invoke(pl);
                if (f instanceof java.io.File file) return file.toPath().toRealPath();
            }
        } catch (Exception ignored) { }
        try {
            var src = pl.getClass().getProtectionDomain().getCodeSource();
            if (src != null) return Path.of(src.getLocation().toURI()).toRealPath();
        } catch (Exception ignored) { }
        return null;
    }

    private Path pluginJar(Player p, String file) {
        if (file == null || !JAR_NAME.matcher(file).matches() || file.contains("..")) {
            result(p, false, "That isn't a plugin jar name.");
            return null;
        }
        Path f = pluginsDir().resolve(file).normalize();
        if (!f.getParent().equals(pluginsDir().normalize()) || !Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)) {
            result(p, false, "That jar isn't in the plugins folder.");
            return null;
        }
        if (isOwnJar(f)) { result(p, false, "The panel can't turn off or delete itself."); return null; }
        return f;
    }

    private void pluginToggle(Player p, String file) throws IOException {
        if (!can(p, "ingamepanel.plugins")) { result(p, false, "No plugin access."); return; }
        Path f = pluginJar(p, file);
        if (f == null) return;
        String target = file.endsWith(".disabled") ? file.substring(0, file.length() - ".disabled".length()) : file + ".disabled";
        Path to = f.resolveSibling(target);
        if (Files.exists(to)) { result(p, false, target + " already exists."); return; }
        Files.move(f, to);
        audit(p, "renamed plugin " + file + " -> " + target);
        result(p, true, (target.endsWith(".disabled") ? "Turned off " : "Turned on ") + target.replace(".disabled", "")
                + ". It takes effect after a restart.");
        plugins(p);
    }

    private void pluginDelete(Player p, String file) throws IOException {
        if (!can(p, "ingamepanel.plugins")) { result(p, false, "No plugin access."); return; }
        Path f = pluginJar(p, file);
        if (f == null) return;
        Files.delete(f);
        audit(p, "deleted plugin jar " + file);
        result(p, true, "Deleted " + file + ". Its config folder is kept. It stays loaded until a restart.");
        plugins(p);
    }

    private void pluginAdd(Player p, String url) {
        if (!can(p, "ingamepanel.plugins")) { result(p, false, "No plugin access."); return; }
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException e) {
            result(p, false, "That link isn't valid.");
            return;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
            result(p, false, "Use an https:// download link to a .jar.");
            return;
        }
        audit(p, "downloading plugin from " + uri);
        result(p, true, "Downloading...");
        UUID id = p.getUniqueId();
        Path dir = pluginsDir();
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            String msg;
            boolean ok = false;
            Path tmp = null;
            try {
                HttpClient client = HttpClient.newBuilder()
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .connectTimeout(Duration.ofSeconds(15)).build();
                HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(90))
                        .header("User-Agent", "IngamePanel/" + getPluginMeta().getVersion()).GET().build();
                HttpResponse<InputStream> resp = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream body = resp.body()) {
                    if (resp.statusCode() != 200) throw new IOException("the site answered " + resp.statusCode());
                    if (!"https".equalsIgnoreCase(resp.uri().getScheme())) throw new IOException("the link left https");
                    String name = fileName(resp);
                    Path target = dir.resolve(name);
                    if (Files.exists(target)) throw new IOException(name + " is already in plugins");
                    Files.createDirectories(dir);
                    tmp = Files.createTempFile(dir, ".ingamepanel-", ".part");
                    long total = 0;
                    try (OutputStream o = Files.newOutputStream(tmp)) {
                        byte[] buf = new byte[65536];
                        int r;
                        while ((r = body.read(buf)) != -1) {
                            total += r;
                            if (total > MAX_DOWNLOAD) throw new IOException("the file is over 64 MB");
                            o.write(buf, 0, r);
                        }
                    }
                    try (ZipFile zip = new ZipFile(tmp.toFile())) {
                        if (zip.getEntry("plugin.yml") == null && zip.getEntry("paper-plugin.yml") == null)
                            throw new IOException("that jar isn't a server plugin");
                    } catch (java.util.zip.ZipException e) {
                        throw new IOException("that file isn't a jar");
                    }
                    Files.move(tmp, target);
                    tmp = null;
                    ok = true;
                    msg = "Added " + name + ". Restart to load it.";
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                msg = "Download stopped.";
            } catch (Exception e) {
                msg = "Download failed: " + (e.getMessage() == null ? e.toString() : e.getMessage());
            } finally {
                if (tmp != null) try { Files.deleteIfExists(tmp); } catch (IOException ignored) { }
            }
            final boolean fOk = ok;
            final String fMsg = msg;
            Bukkit.getScheduler().runTask(this, () -> {
                getLogger().info("Panel download: " + fMsg);
                Player pl = Bukkit.getPlayer(id);
                if (pl != null) {
                    result(pl, fOk, fMsg);
                    if (fOk && can(pl, "ingamepanel.plugins")) {
                        try { plugins(pl); } catch (IOException ignored) { }
                    }
                }
            });
        });
    }

    /** Picks a safe file name from Content-Disposition or the final URL. */
    static String fileName(HttpResponse<?> resp) throws IOException {
        String name = null;
        String cd = resp.headers().firstValue("Content-Disposition").orElse("");
        int at = cd.toLowerCase(Locale.ROOT).indexOf("filename=");
        if (at >= 0) {
            name = cd.substring(at + 9).split(";")[0].trim().replace("\"", "");
        }
        if (name == null || name.isEmpty()) {
            String path = resp.uri().getPath();
            name = path == null ? "" : path.substring(path.lastIndexOf('/') + 1);
        }
        return JarNames.safe(name);
    }

    // ---------------------------------------------------------------- players

    private void players(Player p) {
        if (!can(p, "ingamepanel.players")) { result(p, false, "No player access."); return; }
        List<? extends Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        online.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        Proto.Out out = new Proto.Out(Proto.PLAYER_LIST).z(Bukkit.hasWhitelist()).i(online.size());
        for (Player o : online) {
            out.s(o.getName()).z(o.isOp()).s(o.getGameMode().name().toLowerCase(Locale.ROOT))
                    .i(o.getPing()).s(o.getWorld().getName());
        }
        writeNames(out, Bukkit.getWhitelistedPlayers());
        writeNames(out, Bukkit.getOperators());
        writeNames(out, Bukkit.getBannedPlayers());
        send(p, out);
    }

    private static void writeNames(Proto.Out out, Set<OfflinePlayer> set) {
        List<String> names = new ArrayList<>();
        for (OfflinePlayer o : set) if (o.getName() != null) names.add(o.getName());
        names.sort(String.CASE_INSENSITIVE_ORDER);
        if (names.size() > 500) names = names.subList(0, 500);
        out.i(names.size());
        for (String n : names) out.s(n);
    }

    private void playerAction(Player p, String action, String name, String reason) {
        if (!can(p, "ingamepanel.players")) { result(p, false, "No player access."); return; }
        if (!NAME.matcher(name).matches()) { result(p, false, "That isn't a valid player name."); return; }
        reason = reason.replaceAll("[\\r\\n\u00A7]", " ").trim();
        if (reason.length() > 200) reason = reason.substring(0, 200);
        String cmd = switch (action) {
            case "op" -> "minecraft:op " + name;
            case "deop" -> "minecraft:deop " + name;
            case "kick" -> "minecraft:kick " + name + (reason.isEmpty() ? "" : " " + reason);
            case "ban" -> "minecraft:ban " + name + (reason.isEmpty() ? "" : " " + reason);
            case "pardon" -> "minecraft:pardon " + name;
            case "wl_add" -> "minecraft:whitelist add " + name;
            case "wl_remove" -> "minecraft:whitelist remove " + name;
            case "gm_survival" -> "minecraft:gamemode survival " + name;
            case "gm_creative" -> "minecraft:gamemode creative " + name;
            case "gm_adventure" -> "minecraft:gamemode adventure " + name;
            case "gm_spectator" -> "minecraft:gamemode spectator " + name;
            default -> null;
        };
        if (cmd == null) { result(p, false, "Unknown action."); return; }
        audit(p, cmd);
        boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        result(p, ok, ok ? "Done: " + cmd.replace("minecraft:", "") : "That command failed.");
        players(p);
    }

    // ---------------------------------------------------------------- server

    private void info(Player p) {
        if (!can(p, "ingamepanel.server")) { result(p, false, "No server access."); return; }
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        long maxMb = rt.maxMemory() / (1024 * 1024);
        long up = ManagementFactory.getRuntimeMXBean().getUptime() / 1000;
        double tps = Math.min(20.0, Bukkit.getTPS()[0]);
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"Version", Bukkit.getName() + " " + Bukkit.getMinecraftVersion()});
        rows.add(new String[]{"Players", Bukkit.getOnlinePlayers().size() + " / " + Bukkit.getMaxPlayers()});
        rows.add(new String[]{"TPS", String.format(Locale.ROOT, "%.1f", tps)});
        rows.add(new String[]{"MSPT", String.format(Locale.ROOT, "%.1f ms", Bukkit.getAverageTickTime())});
        rows.add(new String[]{"Memory", usedMb + " MB / " + maxMb + " MB"});
        rows.add(new String[]{"Uptime", String.format(Locale.ROOT, "%dh %02dm", up / 3600, (up / 60) % 60)});
        rows.add(new String[]{"Plugins", String.valueOf(getServer().getPluginManager().getPlugins().length)});
        StringBuilder worlds = new StringBuilder();
        for (World w : Bukkit.getWorlds()) {
            if (worlds.length() > 0) worlds.append(", ");
            worlds.append(w.getName()).append(" (").append(w.getLoadedChunks().length).append(" chunks)");
        }
        rows.add(new String[]{"Worlds", worlds.toString()});
        rows.add(new String[]{"Whitelist", Bukkit.hasWhitelist() ? "on" : "off"});
        Proto.Out out = new Proto.Out(Proto.INFO).i(rows.size());
        for (String[] r : rows) out.s(r[0]).s(r[1]);
        out.z(Bukkit.hasWhitelist());
        send(p, out);
    }

    private void serverAction(Player p, String action) {
        if (!can(p, "ingamepanel.server")) { result(p, false, "No server access."); return; }
        switch (action) {
            case "whitelist_on" -> { Bukkit.setWhitelist(true); audit(p, "whitelist on"); result(p, true, "Whitelist is on."); }
            case "whitelist_off" -> { Bukkit.setWhitelist(false); audit(p, "whitelist off"); result(p, true, "Whitelist is off."); }
            case "save_all" -> {
                audit(p, "save-all");
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "minecraft:save-all");
                result(p, true, "Saving the worlds.");
            }
            case "stop" -> {
                if (stopping) { result(p, false, "The server is already stopping."); return; }
                stopping = true;
                audit(p, "stop with 10 second warning");
                Bukkit.broadcast(net.kyori.adventure.text.Component.text("Server stopping in 10 seconds.",
                        net.kyori.adventure.text.format.NamedTextColor.RED));
                result(p, true, "Stopping in 10 seconds.");
                Bukkit.getScheduler().runTaskLater(this, Bukkit::shutdown, 200L);
            }
            default -> { result(p, false, "Unknown action."); return; }
        }
        info(p);
    }
}
