package dev.erebus.client.util;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.world.level.ChunkPos;

/**
 * When each loaded chunk last changed: its blocks, its light, or it (re)loading. The world scanners (X-Ray, Player
 * Blocks, Storage ESP, Light Finder) sweep the chunks around you over and over so they notice changes; with this they
 * skip the ones nothing has happened to since they last looked, instead of reading every block again.
 *
 * <p>Every change takes a new stamp from one counter, so a stamp is never reused: a chunk that unloads and loads again
 * gets a newer one, and the newest stamp in an area changes whenever anything in it does. Fed by Fabric's chunk events,
 * a hook on the client chunks' {@code setBlockState} (every block change the client makes, the server's and its own
 * predictions alike) and one where the client applies light data. Main thread only.
 */
public final class ChunkStamps {
    private static final Long2LongOpenHashMap STAMPS = new Long2LongOpenHashMap();
    private static long counter;
    private static Object level;

    static {
        ClientChunkEvents.CHUNK_LOAD.register((lvl, chunk) -> {
            if (lvl != level) { // a new world or dimension: the old one's chunks are gone
                level = lvl;
                STAMPS.clear();
            }
            bump(chunk.getPos().x, chunk.getPos().z);
        });
        ClientChunkEvents.CHUNK_UNLOAD.register((lvl, chunk) -> {
            int cx = chunk.getPos().x, cz = chunk.getPos().z;
            STAMPS.remove(ChunkPos.asLong(cx, cz));
            // what a scan of the chunks around it saw at its border (or of loaded neighbours) is out of date now
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    long k = ChunkPos.asLong(cx + dx, cz + dz);
                    if (STAMPS.containsKey(k)) STAMPS.put(k, ++counter);
                }
            }
        });
    }

    private ChunkStamps() {
    }

    /** Loads the class, so its chunk events are listening from the start. */
    public static void init() {
    }

    /** Something in this chunk changed. */
    public static void bump(int cx, int cz) {
        STAMPS.put(ChunkPos.asLong(cx, cz), ++counter);
    }

    /** The chunk's last change, 0 for one that isn't loaded. */
    public static long stamp(long chunkKey) {
        return STAMPS.get(chunkKey);
    }

    /** The newest change within {@code r} chunks of this one (a scan that reads its neighbours depends on them too). */
    public static long around(long chunkKey, int r) {
        int cx = ChunkPos.getX(chunkKey), cz = ChunkPos.getZ(chunkKey);
        long max = 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) max = Math.max(max, STAMPS.get(ChunkPos.asLong(cx + dx, cz + dz)));
        }
        return max;
    }

    /**
     * What one scanner last saw of each chunk: its stamp then, and the settings it scanned with. A chunk is due again
     * when its stamp moved or the settings did.
     */
    public static final class Seen {
        private final Long2LongOpenHashMap seen = new Long2LongOpenHashMap();
        private int settings;

        /** Whether this chunk (whose current stamp is {@code stamp}) has to be scanned again; 0 is never up to date. */
        public boolean due(long chunkKey, long stamp) {
            return stamp == 0 || seen.get(chunkKey) != stamp;
        }

        /** Remembers that it was scanned at this stamp. */
        public void scanned(long chunkKey, long stamp) {
            seen.put(chunkKey, stamp);
        }

        public void forget(long chunkKey) {
            seen.remove(chunkKey);
        }

        /** Forgets every key that isn't kept (what the scanner dropped, so it is scanned again if it comes back). */
        public void retain(java.util.function.LongPredicate keep) {
            seen.keySet().removeIf((long k) -> !keep.test(k));
        }

        /** Everything is due again when the settings it scans with changed (pass a hash of them). */
        public void settings(int hash) {
            if (hash != settings) {
                settings = hash;
                seen.clear();
            }
        }

        public void clear() {
            seen.clear();
        }
    }

    /** A hash of a module's setting values and the dimension, for {@link Seen#settings}. */
    public static int settingsHash(dev.erebus.client.module.Module m, Object dimension) {
        int h = dimension == null ? 0 : dimension.hashCode();
        for (dev.erebus.client.setting.Setting<?> s : m.settings()) h = h * 31 + s.toJson().hashCode();
        return h;
    }
}
