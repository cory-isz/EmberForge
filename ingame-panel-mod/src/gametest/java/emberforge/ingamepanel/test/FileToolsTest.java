package emberforge.ingamepanel.test;

import emberforge.ingamepanel.client.PanelNet;
import emberforge.ingamepanel.client.PanelScreen;
import emberforge.ingamepanel.client.PanelState;
import emberforge.ingamepanel.client.Proto;
import emberforge.ingamepanel.client.Uploader;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static emberforge.ingamepanel.test.PanelLiveTest.await;
import static emberforge.ingamepanel.test.PanelLiveTest.check;

/** Rename, new folder and upload against the real server, whose files are on this same machine. */
final class FileToolsTest {
    private FileToolsTest() {}

    private static final Path SERVER = Path.of("/tmp/paper");
    private static final Path T = SERVER.resolve("plugins/Test");

    private interface Io<R> { R run() throws IOException; }
    private static <R> R io(Io<R> r) {
        try { return r.run(); } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    /** Sends something and waits for the server's yes or no. */
    private static void expect(ClientGameTestContext context, boolean ok, String part, Runnable action) {
        context.runOnClient(client -> { PanelState.status = ""; action.run(); });
        await(context, client -> !PanelState.status.isEmpty() && !Uploader.busy(), part);
        context.runOnClient(client -> check(PanelState.statusOk == ok && PanelState.status.contains(part),
                "expected " + (ok ? "ok" : "refusal") + " '" + part + "', got '" + PanelState.status + "'"));
    }

    private static void open(ClientGameTestContext context, String dir) {
        context.runOnClient(client -> { PanelState.dirLoaded = false; PanelNet.listDir(dir); });
        await(context, client -> PanelState.dirLoaded && PanelState.dirPath.equals(dir), "open " + dir);
    }

    private static void drop(ClientGameTestContext context, Path... files) {
        context.runOnClient(client -> { PanelState.status = ""; ((PanelScreen) client.currentScreen).onFilesDropped(List.of(files)); });
    }

    private static void done(ClientGameTestContext context, String step) {
        await(context, client -> !Uploader.busy(), step);
    }

    private static void console(ClientGameTestContext context, String cmd) {
        context.runOnClient(client -> PanelNet.command(cmd));
        context.waitTicks(10);
    }

    static void oldPlugin(ClientGameTestContext context) {
        open(context, "plugins/Test");
        Path f = io(() -> Files.writeString(Files.createTempDirectory("up").resolve("a.txt"), "a"));
        drop(context, f);
        context.runOnClient(client -> check(PanelState.status.contains("Update IngamePanel") && !Uploader.busy(), "no update hint: " + PanelState.status));
        context.runOnClient(client -> PanelNet.makeFolder("plugins/Test", "nope"));
        context.waitTicks(20);
        check(!Files.exists(T.resolve("nope")), "old plugin made a folder?");
    }

    static void run(ClientGameTestContext context) {
        Path pc = io(() -> Files.createTempDirectory("pc"));

        // New folder, typed with the keyboard like a person would.
        open(context, "plugins/Test");
        context.runOnClient(client -> ((PanelScreen) client.currentScreen).openPrompt(null, ""));
        context.waitTicks(2);
        context.getInput().typeChars("My stuff");
        context.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
        await(context, client -> PanelState.dir.stream().anyMatch(e -> e.dir() && e.name().equals("My stuff")), "typed folder");
        check(Files.isDirectory(T.resolve("My stuff")), "folder not on disk");
        expect(context, false, "already exists", () -> PanelNet.makeFolder("plugins/Test", "My stuff"));
        expect(context, false, "can't have", () -> PanelNet.makeFolder("plugins/Test", "../../../escape"));
        expect(context, false, "can't be used", () -> PanelNet.makeFolder("plugins/Test", ".."));
        expect(context, false, "isn't there", () -> PanelNet.makeFolder("../", "escape"));

        // A symlink out of the server folder is no way out.
        io(() -> Files.createSymbolicLink(T.resolve("out"), pc));
        expect(context, false, "isn't there", () -> PanelNet.makeFolder("plugins/Test/out", "escape"));
        expect(context, false, "isn't there", () -> PanelNet.rename("plugins/Test/out", "in"));

        // Rename: hidden values stay hidden under any name.
        expect(context, true, "Renamed config.yml to plain.txt", () -> PanelNet.rename("plugins/Test/config.yml", "plain.txt"));
        context.runOnClient(client -> { PanelState.filePath = null; PanelNet.readFile("plugins/Test/plain.txt"); });
        await(context, client -> "plugins/Test/plain.txt".equals(PanelState.filePath), "read renamed");
        context.runOnClient(client -> check(!PanelState.fileContent.contains("secret123") && PanelState.fileContent.contains("***HIDDEN***"),
                "rename showed the token"));
        expect(context, false, "already exists", () -> PanelNet.rename("plugins/Test/plain.txt", "big.txt"));
        expect(context, false, "can't have", () -> PanelNet.rename("plugins/Test/plain.txt", "../plain.txt"));
        expect(context, false, "isn't there", () -> PanelNet.rename("../../etc/hostname", "x"));
        expect(context, true, "Renamed", () -> PanelNet.rename("plugins/Test/plain.txt", "config.yml"));
        expect(context, true, "Renamed", () -> PanelNet.rename("plugins/Test/My stuff", "stuff"));

        // Things the running server needs.
        String own = io(() -> { try (var s = Files.list(SERVER.resolve("plugins"))) {
            return s.map(p -> p.getFileName().toString()).filter(n -> n.startsWith("IngamePanel-")).findFirst().orElseThrow(); } });
        expect(context, false, "itself", () -> PanelNet.rename("plugins/" + own, "gone.jar"));
        expect(context, false, "itself", () -> PanelNet.delete("plugins/" + own));
        expect(context, false, "keep its name", () -> PanelNet.rename("plugins", "plugins2"));
        expect(context, false, "is loaded", () -> PanelNet.rename("world", "world2"));
        expect(context, false, "is loaded", () -> PanelNet.rename("world/session.lock", "x.lock"));

        // Upload: a big binary file arrives byte for byte.
        open(context, "plugins/Test");
        byte[] data = new byte[5_000_001];
        new Random(7).nextBytes(data);
        Path bin = io(() -> Files.write(pc.resolve("pic ture.bin"), data));
        drop(context, bin);
        await(context, client -> Uploader.percent() > 20, "upload under way");
        context.takeScreenshot("live-uploading");
        done(context, "big upload");
        check(io(() -> Arrays.equals(data, Files.readAllBytes(T.resolve("pic ture.bin")))), "upload isn't identical");
        await(context, client -> PanelState.dir.stream().anyMatch(e -> e.name().equals("pic ture.bin")), "new file in the list");
        context.waitTicks(100); // toasts gone
        context.takeScreenshot("live-files-new");

        // The biggest file allowed.
        byte[] most = new byte[Proto.MAX_UPLOAD];
        new Random(8).nextBytes(most);
        Path max = io(() -> Files.write(pc.resolve("max.bin"), most));
        drop(context, max);
        context.waitFor(client -> !Uploader.busy(), 6000);
        context.runOnClient(client -> check(PanelState.statusOk, "64 MB upload: " + PanelState.status));
        check(io(() -> Files.mismatch(max, T.resolve("max.bin"))) == -1, "64 MB upload isn't identical");

        // Same name again: asks, skip keeps the old one, replace swaps it and keeps its permissions.
        io(() -> Files.writeString(bin, "new"));
        io(() -> Files.setPosixFilePermissions(T.resolve("pic ture.bin"), java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-x---")));
        drop(context, bin);
        await(context, client -> Uploader.asking(), "asks before replacing");
        context.waitTicks(3);
        context.takeScreenshot("live-replace");
        context.runOnClient(client -> Uploader.answer(false));
        done(context, "skip");
        check(io(() -> Files.size(T.resolve("pic ture.bin"))) == data.length, "skip changed the file");
        drop(context, bin);
        await(context, client -> Uploader.asking(), "asks again");
        context.runOnClient(client -> Uploader.answer(true));
        done(context, "replace");
        check(io(() -> Files.readString(T.resolve("pic ture.bin"))).equals("new"), "replace didn't");
        check(io(() -> java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(T.resolve("pic ture.bin")))).equals("rwxr-x---"), "permissions lost");

        // Several at once, an empty file and a folder.
        Path empty = io(() -> Files.createFile(pc.resolve("empty.txt")));
        Path a = io(() -> Files.writeString(pc.resolve("a.txt"), "aaa"));
        drop(context, empty, a);
        done(context, "two files");
        check(io(() -> Files.size(T.resolve("empty.txt"))) == 0 && io(() -> Files.readString(T.resolve("a.txt"))).equals("aaa"), "two files wrong");
        expect(context, false, "Folders can't", () -> Uploader.add("plugins/Test", List.of(pc)));

        // Refusals.
        Path masked = io(() -> Files.writeString(pc.resolve("masked.yml"), "BotToken: \"***HIDDEN***\"\n"));
        expect(context, false, "Not uploaded", () -> Uploader.add("plugins/Test", List.of(masked)));
        check(!Files.exists(T.resolve("masked.yml")), "masked file landed");
        Path huge = io(() -> { Path h = pc.resolve("huge.bin"); try (var r = new java.io.RandomAccessFile(h.toFile(), "rw")) { r.setLength(Proto.MAX_UPLOAD + 1L); } return h; });
        expect(context, false, "64 MB limit", () -> Uploader.add("plugins/Test", List.of(huge)));
        expect(context, false, "isn't there", () -> Uploader.add("plugins/Test/out", List.of(a)));
        expect(context, false, "isn't there", () -> Uploader.add("../..", List.of(a)));
        Path level = io(() -> Files.writeString(pc.resolve("session.lock"), "x"));
        expect(context, false, "is loaded", () -> Uploader.add("world", List.of(level)));
        Path self = io(() -> Files.writeString(pc.resolve(own), "x"));
        expect(context, false, "itself", () -> Uploader.add("plugins", List.of(self)));

        // A mod that lies about sizes gets nothing on disk.
        context.runOnClient(client -> {
            PanelNet.send(new Proto.Out(Proto.UPLOAD_BEGIN).i(9001).s("plugins/Test").s("liar.txt").i(5).z(false));
            PanelNet.send(new Proto.Out(Proto.UPLOAD_CHUNK).i(9001).bytes(new byte[50]));
            PanelNet.send(new Proto.Out(Proto.UPLOAD_END).i(9001));
            PanelNet.send(new Proto.Out(Proto.UPLOAD_BEGIN).i(9002).s("plugins/Test").s("liar.txt").i(5).z(false));
            PanelNet.send(new Proto.Out(Proto.UPLOAD_CHUNK).i(9002).bytes(new byte[2]));
            PanelNet.send(new Proto.Out(Proto.UPLOAD_END).i(9002));
            PanelNet.send(new Proto.Out(Proto.UPLOAD_BEGIN).i(9003).s("plugins/Test").s("liar.txt").i(-5).z(false));
        });
        context.waitTicks(20);
        check(!Files.exists(T.resolve("liar.txt")), "a wrong-sized upload landed");

        // Stopping halfway, by Cancel and by closing the panel, leaves nothing behind.
        Path mid = io(() -> Files.write(pc.resolve("mid.bin"), new byte[20_000_000]));
        drop(context, mid);
        await(context, client -> Uploader.percent() > 2, "mid upload");
        context.runOnClient(client -> Uploader.cancelAll());
        drop(context, mid);
        await(context, client -> Uploader.percent() > 2, "mid upload 2");
        context.runOnClient(client -> client.currentScreen.close());
        context.runOnClient(client -> check(client.currentScreen instanceof PanelScreen, "closed without asking"));
        context.runOnClient(client -> client.currentScreen.close());
        context.runOnClient(client -> check(client.currentScreen == null && !Uploader.busy(), "second close didn't close"));
        context.waitTicks(20);
        check(!Files.exists(T.resolve("mid.bin")), "half a file landed");
        check(io(() -> { try (var s = Files.list(SERVER.resolve("plugins/IngamePanel/uploads"))) { return s.count(); } }) == 0, "temp files left");
        context.runOnClient(client -> { PanelState.authed = false; client.setScreen(new PanelScreen()); });
        await(context, client -> PanelState.authed, "open again");
        context.runOnClient(client -> ((PanelScreen) client.currentScreen).showTab("FILES"));
        open(context, "plugins/Test");

        // Permissions, one taken away at a time.
        Path jar = io(() -> Files.writeString(pc.resolve("evil.jar"), "x"));
        console(context, "paneltest PanelTest deny ingamepanel.plugins");
        expect(context, false, "plugin access", () -> Uploader.add("plugins", List.of(jar)));
        expect(context, false, "plugin access", () -> PanelNet.rename("plugins/Test/a.txt", "evil.JAR"));
        console(context, "paneltest PanelTest deny ingamepanel.files.delete");
        expect(context, false, "can't replace", () -> Uploader.add("plugins/Test", List.of(a)));
        console(context, "paneltest PanelTest deny ingamepanel.files.edit");
        expect(context, false, "can't rename", () -> PanelNet.rename("plugins/Test/a.txt", "b.txt"));
        expect(context, false, "can't make", () -> PanelNet.makeFolder("plugins/Test", "no"));
        expect(context, false, "can't upload", () -> Uploader.add("plugins/Test", List.of(empty)));
        console(context, "paneltest PanelTest deny ingamepanel.use");
        expect(context, false, "don't have access", () -> PanelNet.makeFolder("plugins/Test", "no"));
        context.runOnClient(client -> client.player.networkHandler.sendChatCommand("paneltest PanelTest reset"));
        context.waitTicks(10);

        // Losing the permission halfway stops the upload.
        drop(context, mid);
        await(context, client -> Uploader.percent() > 2, "mid upload 3");
        context.runOnClient(client -> { PanelState.status = ""; client.player.networkHandler.sendChatCommand("paneltest PanelTest deny ingamepanel.files.edit"); });
        done(context, "permission lost");
        context.runOnClient(client -> check(PanelState.status.contains("can't upload"), "kept going: " + PanelState.status));
        context.runOnClient(client -> client.player.networkHandler.sendChatCommand("paneltest PanelTest reset"));
        context.waitTicks(10);
        check(!Files.exists(T.resolve("mid.bin")) && !Files.exists(pc.resolve("escape")), "something landed that shouldn't");
        System.out.println("All file tool checks passed");
    }
}
