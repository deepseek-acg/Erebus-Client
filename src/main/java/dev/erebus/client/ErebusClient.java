package dev.erebus.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.gui.Menus;
import dev.erebus.client.gui.style.StylePrompt;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Modules;
import dev.erebus.client.module.world.MapModule;
import dev.erebus.client.module.PreviewModules;
import dev.erebus.client.module.WorldRender;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.InteractionResult;
import dev.erebus.client.util.Attacks;
import net.minecraft.client.KeyMapping;

public final class ErebusClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // only the game itself follows the switch: settings made in tests keep the values they are given
        dev.erebus.client.setting.Setting.advancedMode(Erebus.client().advancedMode::get);
        Erebus.hud().registerDefaults();
        // its chunk listeners go before the modules' own, so a chunk's stamp is already new when they look at a load
        dev.erebus.client.util.ChunkStamps.init();
        Modules.registerAll(Erebus.modules());
        if (Boolean.getBoolean("erebus.previewModules")) PreviewModules.register(Erebus.modules());
        Erebus.config().load();

        KeyMapping.Category category = KeyMapping.Category.register(Erebus.id("main"));
        KeyMapping menu = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.erebus.open_menu", InputConstants.KEY_RSHIFT, category), KeyMappingContext.IN_GAME);
        Erebus.setMenuKey(menu);
        KeyMapping map = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.erebus.open_map", InputConstants.KEY_M, category), KeyMappingContext.IN_GAME);
        Erebus.setMapKey(map);
        KeyMapping sheet = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.erebus.open_bedwars_sheet", InputConstants.KEY_I, category), KeyMappingContext.IN_GAME);
        Erebus.setSheetKey(sheet);
        KeyMapping quick = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.erebus.open_quick_panel", InputConstants.UNKNOWN.getValue(), category), KeyMappingContext.IN_GAME);
        Erebus.setQuickKey(quick);
        dev.erebus.client.gui.PauseButtons.register();

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Erebus.id("hud"), Erebus.hud()::extractRenderState);

        // Not END_EXTRACTION: by then the game has already collected this frame's gizmos, so every box, line and ring
        // would be drawn a frame late, where its player was the frame before
        LevelExtractionEvents.AFTER_BLOCK_OUTLINE_EXTRACTION.register((ctx, hit) -> {
            // the camera's render state is extracted just before the level's, so it already holds this frame's
            // view rotation and projection for the screen projection of world labels
            var cam = ctx.levelState().cameraRenderState;
            WorldRender wr = new WorldRender(ctx.camera(), ctx.deltaTracker().getGameTimeDeltaPartialTick(false));
            dev.erebus.client.render.Projection.update(cam.viewRotationMatrix, cam.projectionMatrix, ctx.camera().position());
            Erebus.modules().renderWorld(wr);
            dev.erebus.client.module.basefinding.BaseFinds.render(wr);
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide()) Attacks.clicked(player, level, hand, hit);
            return InteractionResult.PASS;
        });

        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            // a module's inventory input still waiting for its sub-tick moment goes out before anything reads the
            // inventory again, however few frames there were since the last tick
            dev.erebus.client.input.Jitter.flush();
            // from here on, an attack click a macro or a module queues is counted as simulated, not the player's own
            InputSim.beginTick();
            // which keys and buttons you hold, before any module asks
            dev.erebus.client.input.PlayerKeys.tick();
            // held packets go out on their own if a hold ran out or the world was left
            dev.erebus.client.input.PacketGate.tick();
            dev.erebus.client.input.InboundGate.tick();
            dev.erebus.client.module.combat.Backtrack.tickStart();
            // a disabled FakeLag steps any delay still in the queue down to zero before it lets go
            dev.erebus.client.module.combat.FakeLag.tickRetiring();
            // the tick the terminal's module recordings (crystal rec, anchor rec, ...) stamp their lines with
            dev.erebus.client.debug.Trace.tick();
            // the view this tick's movement packet will carry, before any module clicks: the anchor modules' settle reads it
            dev.erebus.client.input.ViewHistory.record();
            // a view held for a module that stopped renewing it is let go of here, and one that can't go on is ended
            dev.erebus.client.input.HeldView.tick();
            // a restore that couldn't finish when the modern side was opened gets another try on join
            LegacyMode.settle();
            // the Blatant section belongs to one server: a new connection turns it off and clears its confirmation,
            // and a warning a player asked for opens at the start of this tick
            dev.erebus.client.BlatantMode.tick();
            // the player's own macros first: the modules then see the keys a macro pressed or let go and may
            // override them, instead of a module's key press being undone by a macro later in the tick
            dev.erebus.client.macro.Macros.tick();
            // auto detect's set switch goes before the modules' tick, so a module turned on runs from this tick
            dev.erebus.client.sets.ModuleSets.tick();
            // who died where and what they dropped, for the modules that keep blasts away from it
            dev.erebus.client.module.combat.crystal.LootWatch.tick();
            // who is moving where, for a pearl whose key may be pressed this tick
            dev.erebus.client.module.combat.AutoPearl.watch();
            Erebus.modules().preTick();
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            dev.erebus.client.input.InboundGate.tickEnded();
            Erebus.hud().tick(mc);
            Erebus.modules().tick();
            StylePrompt.tick(mc);
            while (menu.consumeClick()) {
                if (mc.gui.screen() == null) Menus.open();
            }
            while (quick.consumeClick()) {
                if (mc.gui.screen() == null) mc.gui.setScreen(new dev.erebus.client.gui.QuickPanelScreen());
            }
            while (map.consumeClick()) {
                if (mc.gui.screen() == null) MapModule.openFullMap();
            }
            while (sheet.consumeClick()) {
                if (mc.gui.screen() != null) continue;
                if (dev.erebus.client.module.misc.BedwarsIntel.model() != null) {
                    mc.gui.setScreen(new dev.erebus.client.gui.bedwars.IntelSheetScreen());
                } else if (mc.player != null) {
                    mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
                            "Bedwars Intel is off: turn it on in the module list (Dashboard or Right Shift) "
                                    + "to open the sheet."));
                }
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            Erebus.config().save();
            dev.erebus.client.map.MapStore.close();
        });
    }
}
