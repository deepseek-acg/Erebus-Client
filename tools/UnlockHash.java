import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.BufferedReader;
import java.io.Console;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * Makes the hash of the passphrase that unlocks Erebus's hidden modules, for {@code UnlockKey.HASH}. Run it from the
 * repository with {@code java tools/UnlockHash.java}; it asks for the passphrase twice without showing it and prints
 * one line to paste into {@code src/main/java/dev/erebus/client/terminal/UnlockKey.java}.
 *
 * <p>The passphrase never leaves this program: only the hash is printed, and the hash is safe to commit. Pick something
 * long that nobody could guess (four or more random words), because anyone with the jar has the hash and can try
 * guesses against it offline; each guess costs them as much as the 600,000 iterations below.
 */
public final class UnlockHash {
    private static final int ITERATIONS = 600_000;
    private static final int MIN_LENGTH = 16;
    /** Standard input when piped: one reader for both lines, since a second would miss what the first buffered. */
    private static BufferedReader piped;

    public static void main(String[] args) throws Exception {
        String pass = read("Passphrase: ");
        if (pass.length() < MIN_LENGTH) {
            System.err.println("Too short: use at least " + MIN_LENGTH + " characters (four or more random words).");
            System.exit(1);
        }
        if (!pass.equals(read("Again: "))) {
            System.err.println("The two don't match.");
            System.exit(1);
        }
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        PBEKeySpec spec = new PBEKeySpec(pass.toCharArray(), salt, ITERATIONS, 256);
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        spec.clearPassword();
        Base64.Encoder b64 = Base64.getEncoder();
        System.out.println("pbkdf2-sha256$" + ITERATIONS + "$" + b64.encodeToString(salt) + "$"
                + b64.encodeToString(key));
        Arrays.fill(key, (byte) 0);
    }

    /** One line, hidden while typed when there is a terminal; spaces at either end are dropped, as Erebus does. */
    private static String read(String prompt) throws Exception {
        Console console = System.console();
        if (console != null) {
            char[] typed = console.readPassword(prompt);
            return typed == null ? "" : new String(typed).strip();
        }
        System.err.print(prompt); // piped in: nothing to hide it from
        if (piped == null) piped = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        String line = piped.readLine();
        return line == null ? "" : line.strip();
    }
}
