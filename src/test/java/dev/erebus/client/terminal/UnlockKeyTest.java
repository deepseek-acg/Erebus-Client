package dev.erebus.client.terminal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnlockKeyTest {
    /** Made with Python's hashlib.pbkdf2_hmac("sha256", ..., b"erebus-test-salt", 1000, 32): an independent maker. */
    private static final String HORSE =
            "pbkdf2-sha256$1000$ZXJlYnVzLXRlc3Qtc2FsdA==$p2aE8yFpZf6wWLEGw5ixn0YMCCdTJCbbtJ8k8qBhg5k=";
    private static final String UMLAUTS =
            "pbkdf2-sha256$1000$ZXJlYnVzLXRlc3Qtc2FsdA==$fDlv5kkaq5TE2F6y3uE6axDZsQfVyJyfxT+gmzSsIxM=";

    @Test
    void theRightPassphraseMatches() {
        assertTrue(UnlockKey.matches("correct horse battery staple", HORSE));
        assertTrue(UnlockKey.matches("  correct horse battery staple ", HORSE)); // the terminal drops the spaces
        assertTrue(UnlockKey.matches("pässwörd mit ümlauts", UMLAUTS)); // UTF-8, as the hash tool writes it
    }

    @Test
    void anythingElseDoesNot() {
        assertFalse(UnlockKey.matches("correct horse battery stapl", HORSE));
        assertFalse(UnlockKey.matches("Correct horse battery staple", HORSE));
        assertFalse(UnlockKey.matches("correct  horse battery staple", HORSE));
        assertFalse(UnlockKey.matches("", HORSE));
        assertFalse(UnlockKey.matches(null, HORSE));
    }

    /** No hash, or one that isn't ours, unlocks nothing, whatever is typed. */
    @Test
    void aMissingOrBrokenHashMatchesNothing() {
        assertFalse(UnlockKey.matches("correct horse battery staple", ""));
        assertFalse(UnlockKey.matches("correct horse battery staple", null));
        assertFalse(UnlockKey.matches("x", "pbkdf2-sha256$0$ZXJlYnVz$AAAA"));
        assertFalse(UnlockKey.matches("x", "pbkdf2-sha256$abc$ZXJlYnVz$AAAA"));
        assertFalse(UnlockKey.matches("x", "pbkdf2-sha256$1000$not base64!$AAAA"));
        assertFalse(UnlockKey.matches("correct horse battery staple", HORSE.replace("pbkdf2-sha256", "sha1")));
        assertFalse(UnlockKey.matches("correct horse battery staple", HORSE.substring(0, HORSE.lastIndexOf('$'))));
    }

    /** Nothing in the code itself unlocks them: not the command's name, not an empty line. */
    @Test
    void wordsFromTheCodeDoNotUnlock() {
        assertFalse(UnlockKey.matches("unlock"));
        assertFalse(UnlockKey.matches(""));
        assertFalse(UnlockKey.matches(UnlockKey.HASH));
    }
}
