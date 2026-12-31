package dev.erebus.arena.client;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The client's half of the test arena. */
public final class ArenaClient implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("arena");

    @Override
    public void onInitializeClient() {
        LOG.info("arena: client ready");
    }
}
