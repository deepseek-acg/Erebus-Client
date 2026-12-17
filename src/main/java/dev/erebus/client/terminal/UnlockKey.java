package dev.erebus.client.terminal;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * The passphrase that unlocks the hidden modules, kept only as a salted, slow hash: reading the code or the jar shows
 * the hash, never the passphrase. The owner makes the hash once with {@code tools/UnlockHash.java} and puts it in
 * {@link #HASH}; until then nothing unlocks them at all.
 *
 * <p>The hash is PBKDF2 with HMAC-SHA256 over the passphrase's UTF-8 bytes, written as
 * {@code pbkdf2-sha256$iterations$salt$key} with the salt and key in Base64 (the same as Python's
 * {@code hashlib.pbkdf2_hmac}). Hundreds of thousands of iterations make every guess cost a noticeable fraction of a
 * second, so a long passphrase can't be guessed from the hash in any useful time. It only stops someone who reads the
 * code: anyone willing to change it and build their own jar can take the check out, which no check inside the jar can
 * prevent.
 */
final class UnlockKey {
    /** The owner's passphrase hash from {@code tools/UnlockHash.java}. Empty: the hidden modules can't be unlocked. */
    static final String HASH = "pbkdf2-sha256$600000$QMT0HVoaJgN/CAOf5+A/xg==$6K78p2iyRGe4UV19sQdXquTI4c9daSrsrmAuF3atDxc=";

    private static final String SCHEME = "pbkdf2-sha256";

    private UnlockKey() {
    }

    /** Whether {@code passphrase} is the owner's passphrase. */
    static boolean matches(String passphrase) {
        return matches(passphrase, HASH);
    }

    /**
     * Whether {@code passphrase} (leading and trailing spaces ignored, as the terminal drops them) hashes to
     * {@code stored}. A missing, empty or malformed stored hash matches nothing.
     */
    static boolean matches(String passphrase, String stored) {
        if (passphrase == null || stored == null) return false;
        String pass = passphrase.strip();
        String[] parts = stored.strip().split("\\$");
        if (pass.isEmpty() || parts.length != 4 || !parts[0].equals(SCHEME)) return false;
        try {
            int iterations = Integer.parseInt(parts[1]);
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] key = Base64.getDecoder().decode(parts[3]);
            if (iterations < 1 || salt.length == 0 || key.length == 0) return false;
            PBEKeySpec spec = new PBEKeySpec(pass.toCharArray(), salt, iterations, key.length * 8);
            try {
                byte[] got = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
                return MessageDigest.isEqual(got, key); // the same time whichever byte differs
            } finally {
                spec.clearPassword();
            }
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            return false; // not a number, not Base64, or no PBKDF2 on this Java: nothing unlocks
        }
    }
}
