package dev.erebus.arena.client;

import dev.erebus.arena.Payloads;
import dev.erebus.client.gui.style.StylePrompt;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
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
        // after Erebus' own listener, where the modules tick: a slot key a fighter pressed before them would make them
        // take that slot for the player's. Without a phase the order changes from launch to launch in development.
        Identifier afterModules = Identifier.fromNamespaceAndPath("erebus-arena", "after_modules");
        ClientTickEvents.START_CLIENT_TICK.addPhaseOrdering(Event.DEFAULT_PHASE, afterModules);
        ClientTickEvents.START_CLIENT_TICK.register(afterModules, mc -> runner.tick());
        LOG.info("arena: client ready");
    }
}
