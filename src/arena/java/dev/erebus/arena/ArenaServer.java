package dev.erebus.arena;

import net.fabricmc.api.DedicatedServerModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The server's half of the test arena. */
public final class ArenaServer implements DedicatedServerModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("arena");

    @Override
    public void onInitializeServer() {
        LOG.info("arena: server ready");
    }
}
