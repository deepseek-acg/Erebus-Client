package dev.erebus.arena.client;

import dev.erebus.arena.Payloads;
import dev.erebus.client.Erebus;
import dev.erebus.client.bot.PearlMoves;
import dev.erebus.client.bot.Picture;
import dev.erebus.client.debug.Debuggable;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Module;
import dev.erebus.client.setting.Setting;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;

/**
 * Plays the fighter the server asks for and tidies up around it: every match begins with all modules off, every setting
 * at its default and no key down. A fighter only gets modules anybody can see; the locked ones aren't there for it.
 */
final class FighterRunner {
    /** Ticks before the frame rate counts: the game's own number is that of the second before. */
    private static final int FPS_FROM = 30;
    /** With -Darena.debug=true every module that is on writes what it is doing to the client's log once a second. */
    static final boolean DEBUG = Boolean.getBoolean("arena.debug");

    private final Minecraft mc;
    private final Foresight foresight;
    private Fighter fighter;
    private Picture picture;
    private int match, ticks, fpsTicks, minFps;
    private long fpsSum;
    private String foe;

    FighterRunner(Minecraft mc) {
        this.mc = mc;
        foresight = new Foresight(mc);
    }

    void start(Payloads.MatchStart m) {
        if (fighter != null) end();
        else clean();
        match = m.match();
        foe = m.foe();
        ticks = fpsTicks = 0;
        fpsSum = 0;
        minFps = Integer.MAX_VALUE;
        foresight.start();
        fighter = Fighters.byName(m.fighter());
        fighter.begin(this);
        ArenaClient.LOG.info("arena: match {}, playing {}", match, m.fighter());
    }

    /** Before the game's own tick. */
    void tick() {
        if (mc.player == null || mc.level == null) {
            if (fighter != null) end();
            return;
        }
        // nobody clicks into this window, and the modules only turn a camera that has the mouse
        if (mc.gui.screen() == null && !mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
        if (fighter == null) return;
        if (++ticks > FPS_FROM) {
            int fps = mc.getFps();
            fpsSum += fps;
            fpsTicks++;
            minFps = Math.min(minFps, fps);
        }
        if (mc.player.isDeadOrDying()) {
            fighter.letGo();
            letGo(); // the server's word that it is over is still on its way
            return;
        }
        picture = foresight.tick(opponent());
        fighter.tick(mc.player, opponent());
        if (DEBUG && ticks % 20 == 0) debug();
    }

    /** This tick's picture of the fight, for a fighter that wants to know more than where they are. */
    Picture picture() {
        return picture;
    }

    /** Tells the server of a pearl that is being thrown this tick, which knows best what becomes of it. */
    void pearl(PearlMoves.Move move) {
        ClientPlayNetworking.send(new Payloads.Pearl(match, move.why().name().toLowerCase(Locale.ROOT),
                move.toss().lands()));
    }

    private void debug() {
        Player foe = opponent();
        ArenaClient.LOG.info("arena: {} ticks, at {}, holding {}, crosshair on {}, they are {} away", ticks,
                mc.player.position(), mc.player.getMainHandItem().getItem(), mc.hitResult == null ? "?"
                        : mc.hitResult.getType(), foe == null ? "?" : String.format("%.1f", foe.distanceTo(mc.player)));
        for (Module m : Erebus.modules().enabled()) {
            StringBuilder line = new StringBuilder(m.name).append(" | ").append(m.info())
                    .append(" | ").append(m.suffix());
            if (m instanceof Debuggable d) {
                d.debugState((label, value) -> line.append(" | ").append(label).append(": ").append(value));
            }
            ArenaClient.LOG.info("arena: {}", line);
        }
    }

    /** The server says a blast hit one of the two. */
    void blast(Payloads.Blast b) {
        if (fighter == null || b.match() != match) return;
        if (DEBUG) ArenaClient.LOG.info("arena: {}", b);
        foresight.blast(b, opponent());
    }

    void stop(Payloads.MatchStop m) {
        if (fighter == null) return;
        end();
        foresight.stop(m.match());
        ClientPlayNetworking.send(new Payloads.Report(m.match(), fpsTicks == 0 ? 0 : (int) (fpsSum / fpsTicks),
                fpsTicks == 0 ? 0 : minFps));
    }

    private void end() {
        fighter.letGo();
        fighter.end(match);
        fighter = null;
        clean();
    }

    private Player opponent() {
        for (Player p : mc.level.players()) if (p.getGameProfile().name().equals(foe)) return p;
        return null;
    }

    private void clean() {
        for (Module m : Erebus.modules().all()) {
            if (m.isEnabled()) m.setEnabled(false, false);
            m.settings().forEach(Setting::reset);
        }
        if (mc.gui.screen() != null && mc.player != null) mc.player.closeContainer();
        letGo();
    }

    private void letGo() {
        Options o = mc.options;
        for (KeyMapping key : new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keySprint, o.keyJump}) {
            InputSim.handBack(key);
        }
    }

    /** A module by its name in the menu; a locked or misspelled one is a mistake in the fighter. */
    Module module(String name) {
        for (Module m : Erebus.modules().all()) if (m.name.equals(name)) return m;
        throw new IllegalArgumentException("no module called " + name);
    }

    /** Switches a module on, with these of its switches. */
    void on(String module, String... switches) {
        for (String each : switches) set(module, each, true);
        module(module).setEnabled(true, false);
        if (!module(module).isEnabled()) throw new IllegalStateException(module + " didn't switch on");
    }

    /** Sets a module's setting and makes sure the module will really use it. */
    @SuppressWarnings("unchecked")
    void set(String module, String setting, Object value) {
        for (Setting<?> s : module(module).settings()) {
            if (!s.name.equals(setting)) continue;
            ((Setting<Object>) s).set(value);
            // a value that isn't one of the choices is dropped, and a minor setting is ignored outside Advanced mode
            if (!value.equals(s.get())) {
                throw new IllegalArgumentException(module + ": " + setting + " is " + s.get() + ", not " + value);
            }
            return;
        }
        throw new IllegalArgumentException(module + " has no setting called " + setting);
    }
}
