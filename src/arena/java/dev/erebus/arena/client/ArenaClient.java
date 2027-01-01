package dev.erebus.arena.client;

import dev.erebus.arena.Payloads;
import dev.erebus.client.gui.style.StylePrompt;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The client's half of the test arena: plays whichever fighter the server names. */
public final class ArenaClient implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("arena");

    @Override
    public void onInitializeClient() {
        Payloads.register();
        StylePrompt.later(); // nobody is here to pick a menu
        FighterRunner runner = new FighterRunner(Minecraft.getInstance());
        ClientPlayNetworking.registerGlobalReceiver(Payloads.MatchStart.TYPE, (m, context) -> runner.start(m));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.MatchStop.TYPE, (m, context) -> runner.stop(m));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Blast.TYPE, (b, context) -> runner.blast(b));
        ClientTickEvents.START_CLIENT_TICK.register(mc -> runner.tick());
        LOG.info("arena: client ready");
    }
}
