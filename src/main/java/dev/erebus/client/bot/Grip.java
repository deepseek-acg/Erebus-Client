package dev.erebus.client.bot;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which walking keys the {@link Feet} hold, and which of them they give back when somebody else takes one.
 *
 * <p>Pure: it is told of every key that is set, by whomever, and never touches one itself.
 *
 * @param <K> a key
 */
final class Grip<K> {
    private final WalkTurn turn = new WalkTurn();
    private final Set<K> held = new LinkedHashSet<>();
    private boolean mine, gameSets;

    boolean ourTurn(int tick) {
        return turn.ours(tick);
    }

    /** The Feet put a key down or up with {@code set}, and have it from now on. */
    void hold(K key, Runnable set) {
        held.add(key);
        mine(set);
    }

    /** Runs something that sets keys for the Feet, so that it isn't taken for somebody else. */
    void mine(Runnable set) {
        mine = true;
        try {
            set.run();
        } finally {
            mine = false;
        }
    }

    /**
     * Once a tick: whether a finger of the player's rests on a walking key. It only sets the key once, but the player
     * wants to walk for as long as it stays there.
     */
    void finger(int tick, boolean resting, boolean screenOpen) {
        if (resting) turn.pressed(tick, false, screenOpen);
    }

    /** The game begins or ends setting every key at once, as it does when a screen opens or closes. */
    void gameSets(boolean now) {
        gameSets = now;
    }

    /**
     * A walking key is about to be set, perhaps to what it already is; being told twice of the same does no harm. When
     * somebody else does it the key is theirs: giving it back would undo what they just did, so the Feet forget it.
     *
     * @return the keys the Feet have to give back now
     */
    List<K> set(int tick, K key, boolean down, boolean screenOpen) {
        // a key the game lets go of after a screen only says that no finger is on it; one it puts down is a finger
        boolean nobody = screenOpen || gameSets && !down;
        turn.pressed(tick, mine, nobody);
        if (mine || nobody) return List.of();
        held.remove(key);
        return letGo();
    }

    /** All keys the Feet still hold, to be given back: they don't hold them any more. */
    List<K> letGo() {
        List<K> all = List.copyOf(held);
        held.clear();
        return all;
    }
}
