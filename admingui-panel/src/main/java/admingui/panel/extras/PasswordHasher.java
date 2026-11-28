package admingui.panel.extras;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Salted PBKDF2 password hashing.
 *
 * Stored format: {@code pbkdf2$<iterations>$<base64 salt>$<base64 hash>}. Hashes written by older versions
 * (plain unsalted SHA-256 hex) still verify, and {@link #needsRehash} tells the caller to upgrade them.
 * Hashing is deliberately slow, so call it off the main thread.
 */
public final class PasswordHasher {
   private static final String PREFIX = "pbkdf2";
   private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
   private static final int ITERATIONS = 210_000;
   private static final int SALT_BYTES = 16;
   private static final int HASH_BITS = 256;
   private static final SecureRandom RANDOM = new SecureRandom();

   private PasswordHasher() {
   }

   public static String hash(String password) {
      byte[] salt = new byte[SALT_BYTES];
      RANDOM.nextBytes(salt);
      byte[] hash = pbkdf2(password, salt, ITERATIONS);
      Base64.Encoder b64 = Base64.getEncoder();
      return PREFIX + "$" + ITERATIONS + "$" + b64.encodeToString(salt) + "$" + b64.encodeToString(hash);
   }

   public static boolean verify(String password, String stored) {
      if (stored == null || password == null) {
         return false;
      }

      if (!stored.startsWith(PREFIX + "$")) {
         return MessageDigest.isEqual(legacySha256(password).getBytes(StandardCharsets.US_ASCII), stored.getBytes(StandardCharsets.US_ASCII));
      }

      String[] parts = stored.split("\\$");
      if (parts.length != 4) {
         return false;
      }

      try {
         int iterations = Integer.parseInt(parts[1]);
         byte[] salt = Base64.getDecoder().decode(parts[2]);
         byte[] expected = Base64.getDecoder().decode(parts[3]);
         return MessageDigest.isEqual(pbkdf2(password, salt, iterations), expected);
      } catch (IllegalArgumentException e) {
         return false;
      }
   }

   /** True when {@code stored} uses an old format or weaker settings and should be replaced after a successful login. */
   public static boolean needsRehash(String stored) {
      if (stored == null || !stored.startsWith(PREFIX + "$")) {
         return true;
      }
      String[] parts = stored.split("\\$");
      try {
         return parts.length != 4 || Integer.parseInt(parts[1]) < ITERATIONS;
      } catch (NumberFormatException e) {
         return true;
      }
   }

   private static byte[] pbkdf2(String password, byte[] salt, int iterations) {
      PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, HASH_BITS);
      try {
         return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
      } catch (GeneralSecurityException e) {
         throw new IllegalStateException("PBKDF2 is not available on this JVM", e);
      } finally {
         spec.clearPassword();
      }
   }

   private static String legacySha256(String password) {
      try {
         return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(password.getBytes(StandardCharsets.UTF_8)));
      } catch (GeneralSecurityException e) {
         throw new IllegalStateException(e);
      }
   }
}
