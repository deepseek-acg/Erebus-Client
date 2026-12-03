package dev.erebus.client.util;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Blocks the server says changed (block update packets), as they arrive: what was there before and what is now. Kept
 * free of module classes so the mixin that feeds it can't load one early.
 */
public final class BlockChanges {
    public interface Listener {
        void changed(BlockPos pos, BlockState before, BlockState after);
    }

    /** Every block state the server sends, whether or not the client already showed it. */
    public interface VerifiedListener {
        void verified(BlockPos pos, BlockState after);
    }

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<VerifiedListener> VERIFIED = new CopyOnWriteArrayList<>();

    private BlockChanges() {
    }

    public static void listen(Listener l) {
        LISTENERS.add(l);
    }

    /**
     * Hears every server block update, including ones that change nothing on the client. A block the player placed
     * is shown at once by the client's own prediction, so the server accepting it arrives as an update whose state
     * is the one already there: {@link #listen} never sees it, and that acceptance is exactly what a caller waiting
     * on its own placement needs. Some refusals (out of reach, a bad hit vector) send no update at all, only the
     * acknowledgement that rolls the prediction back, which doesn't come through here: a caller needs a timeout too.
     */
    public static void listenVerified(VerifiedListener l) {
        VERIFIED.add(l);
    }

    public static void fire(BlockPos pos, BlockState before, BlockState after) {
        for (VerifiedListener l : VERIFIED) l.verified(pos, after);
        if (before == after) return;
        for (Listener l : LISTENERS) l.changed(pos, before, after);
    }
}
