package emberforge.ingamepanel;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class HelpersTest {

    @Test
    void protoRoundTrip() throws Exception {
        byte[] d = new Proto.Out(Proto.FILE).s("plugins/a é.yml").z(true).l(42L).i(-7).bytes(new byte[]{1, 2, 3}).build();
        Proto.In in = new Proto.In(d);
        assertEquals(Proto.FILE, in.op());
        assertEquals("plugins/a é.yml", in.s());
        assertTrue(in.z());
        assertEquals(42L, in.l());
        assertEquals(-7, in.i());
        assertArrayEquals(new byte[]{1, 2, 3}, in.bytes());
    }

    @Test
    void protoRejectsBadLength() {
        byte[] d = new Proto.Out(Proto.CMD).i(9999).build();
        Proto.In in = new Proto.In(d);
        assertThrows(Exception.class, () -> { in.op(); in.s(); });
    }

    @Test
    void masksAndRestoresSecrets() {
        String orig = "BotToken: \"abc.def\"\r\nChannels: {\"global\": \"123\"}\npassword: hunter2\napi-key: ''\n  webhook_url = https://x/y\n";
        String masked = Secrets.mask(orig);
        assertFalse(masked.contains("abc.def"));
        assertFalse(masked.contains("hunter2"));
        assertFalse(masked.contains("https://x/y"));
        assertTrue(masked.contains("api-key: ''"));
        assertTrue(masked.contains("Channels: {\"global\": \"123\"}"));
        // Unchanged save gives back the exact original.
        assertEquals(orig, Secrets.restore(masked, orig));
        // Editing another line keeps the secrets.
        String edited = masked.replace("123", "456");
        assertEquals(orig.replace("123", "456"), Secrets.restore(edited, orig));
        // Typing a new value replaces it.
        String changed = masked.replace("password: " + Secrets.MASK, "password: newpass");
        assertTrue(Secrets.restore(changed, orig).contains("password: newpass"));
        // A hidden value with no original can't be restored.
        assertNull(Secrets.restore("token: " + Secrets.MASK, "nothing here"));
    }

    @Test
    void pathsStayInside(@TempDir Path tmp) throws Exception {
        Path root = Files.createDirectory(tmp.resolve("server"));
        Files.createDirectories(root.resolve("plugins/X"));
        Files.writeString(root.resolve("plugins/X/config.yml"), "a: 1");
        Path outside = Files.writeString(tmp.resolve("secret.txt"), "no");
        Files.createSymbolicLink(root.resolve("link"), outside);
        Files.createSymbolicLink(root.resolve("dirlink"), tmp);
        Files.createSymbolicLink(root.resolve("dangling"), tmp.resolve("nope.txt"));
        SafePaths sp = new SafePaths(root);
        assertNotNull(sp.resolve(""));
        assertEquals(root.toAbsolutePath().normalize(), sp.resolve(""));
        assertNotNull(sp.resolve("plugins/X/config.yml"));
        assertNotNull(sp.resolve("/plugins/X/config.yml"));
        assertNull(sp.resolve("../secret.txt"));
        assertNull(sp.resolve("plugins/../../secret.txt"));
        // An absolute path is read as relative to the server folder, so it stays inside.
        Path abs = sp.resolve(tmp.resolve("secret.txt").toString());
        assertTrue(abs == null || abs.startsWith(root.toAbsolutePath().normalize()));
        assertFalse(abs != null && java.nio.file.Files.exists(abs));
        assertNull(sp.resolve("link"));
        assertNull(sp.resolve("dirlink/secret.txt"));
        assertNull(sp.resolve("dangling"));
        assertNull(sp.resolve("a\0b"));
        assertEquals("plugins/X/config.yml", sp.rel(sp.resolve("plugins/X/config.yml")));
        assertEquals("", sp.rel(sp.resolve("")));
    }

    @Test
    void jarNamesAreSafe() throws Exception {
        assertEquals("GravesX-4.9.jar", JarNames.safe("GravesX-4.9.jar"));
        assertEquals("evil.jar", JarNames.safe("../../evil.jar"));
        assertEquals("a_b.jar", JarNames.safe("a%20b"));
        assertEquals("plugin.jar", JarNames.safe(""));
        assertEquals("x.jar", JarNames.safe("...x.jar"));
    }

    @Test
    void fileNamesArePlainNames() {
        for (String ok : new String[]{"config.yml", "New folder", "a é.txt", ".env", "x..y", "\uD83D\uDE00.txt"})
            assertNull(FileNames.problem(ok), ok);
        for (String bad : new String[]{null, "", "  ", ".", "..", "../x", "a/b", "a\\b", "a\0b", "a\nb", "C:x", " a", "a ", "a.", "...",
                "what?", "\uD83D.txt", "x".repeat(201)})
            assertNotNull(FileNames.problem(bad), String.valueOf(bad));
    }

    @Test
    void jarsAreRecognised() {
        assertTrue(FileNames.isJar("a.jar"));
        assertTrue(FileNames.isJar("A.JAR"));
        assertTrue(FileNames.isJar("a.jar.disabled"));
        assertFalse(FileNames.isJar("a.jar.txt"));
    }
}
