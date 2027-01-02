package dev.erebus.arena;

import dev.erebus.arena.MatchFlow.Event;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * The server's half of the test arena: puts the ground and the players in place, says when to fight, watches who does
 * what to whom, and writes a line for every finished match. It runs by itself and stops the server when it is done.
 *
 * <p>Set up by system properties: {@code arena.a} and {@code arena.b} (fighters), {@code arena.matches},
 * {@code arena.seed}, {@code arena.limit} (seconds), {@code arena.difficulty}, {@code arena.totems},
 * {@code arena.health} (what both start with), {@code arena.out} (the results file, added to) and {@code arena.pearls}
 * (a line for every pearl, added to).
 */
public final class ArenaServer implements DedicatedServerModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("arena");
    /** The two clients' player names, by number. */
    private static final String[] NAMES = {"First", "Second"};
    /** Ticks to wait for the clients' reports after a match. */
    private static final int REPORT_WAIT = 20;
    /** How far from the middle each starts. */
    private static final double START = 8;

    private static ArenaServer instance;

    private final String a = System.getProperty("arena.a", "still"), b = System.getProperty("arena.b", "still");
    private final int matches = Integer.getInteger("arena.matches", 200);
    private final long seed = Long.getLong("arena.seed", 1);
    private final int totems = Integer.getInteger("arena.totems", 3);
    private final float health = Float.parseFloat(System.getProperty("arena.health", "20"));
    private final Path out = Path.of(System.getProperty("arena.out", "results.jsonl"));
    private final Path pearlsOut = Path.of(System.getProperty("arena.pearls", "pearls.jsonl"));
    private final MatchFlow flow = new MatchFlow(Integer.getInteger("arena.limit", 120) * 20);
    private final Ledger ledger = new Ledger();
    private final PearlWatch pearls = new PearlWatch();
    private final int[] popsBefore = new int[2];
    private final Payloads.Report[] reports = new Payloads.Report[2];

    private int match;
    private boolean fighting, stopped;
    /** The match that has just ended, while the clients' reports are on their way; else null. */
    private Event ended;
    private int waited;
    /** Who is clicking an anchor right now: its blast names nobody, but goes off while the click is handled. */
    private int anchorUser = Ledger.NOBODY;
    /** What the hit being dealt right now has taken so far. */
    private float lostNow;

    @Override
    public void onInitializeServer() {
        instance = this;
        Payloads.register();
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Report.TYPE, (report, context) -> {
            int who = who(context.player());
            if (who != Ledger.NOBODY && report.match() == match) reports[who] = report;
        });
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Pearl.TYPE, (pearl, context) -> {
            int who = who(context.player());
            if (who != Ledger.NOBODY && fighting && pearl.match() == match) {
                pearls.announced(who, pearl.why(), pearl.spot());
            }
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (!fighting || !(entity instanceof ThrownEnderpearl pearl)) return;
            int who = who(pearl.getOwner());
            if (who != Ledger.NOBODY) pearls.thrown(who, pearl.getId());
        });
        ServerLifecycleEvents.SERVER_STARTED.register(this::started);
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            boolean anchor = level.getBlockState(hit.getBlockPos()).is(Blocks.RESPAWN_ANCHOR);
            anchorUser = anchor ? who(player) : Ledger.NOBODY;
            return InteractionResult.PASS;
        });
        LOG.info("arena: server ready");
    }

    private void started(MinecraftServer server) {
        for (String command : new String[]{"gamerule spawn_mobs false", "gamerule immediate_respawn true",
                "gamerule keep_inventory false", "gamerule advance_time false", "gamerule advance_weather false",
                "gamerule show_advancement_messages false",
                "difficulty " + System.getProperty("arena.difficulty", "hard")}) {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
        }
        Ground.reset(server.overworld());
        LOG.info("arena: {} matches, {} against {}", matches, a, b);
    }

    private void tick(MinecraftServer server) {
        anchorUser = Ledger.NOBODY;
        pearls.tick();
        if (stopped) return;
        ServerPlayer first = player(server, 0), second = player(server, 1);
        if (ended != null) {
            boolean all = reports[0] != null && reports[1] != null;
            if (!all && ++waited < REPORT_WAIT) return;
            write(server, first, second);
            ended = null;
            if (stopped) return; // the results file can't be written
            if (++match >= matches) stop(server, "arena: finished");
            return;
        }
        Event e = flow.tick(here(first), here(second), dead(first), dead(second));
        switch (e) {
            case NONE -> {
            }
            case RESET -> reset(server, first, second);
            case START -> start(first, second);
            case VOID, GIVE_UP -> {
                fighting = false;
                LOG.warn("arena: match {} broke off", match);
                tellStop(first, second);
                if (e == Event.GIVE_UP) stop(server, "arena: gave up");
            }
            default -> {
                fighting = false;
                ended = e;
                waited = 0;
                tellStop(first, second);
            }
        }
    }

    private void reset(MinecraftServer server, ServerPlayer first, ServerPlayer second) {
        Schedule.Slot slot = Schedule.slot(match, seed);
        boolean firstWest = slot.aOnFirst() == slot.aWest();
        // out of the way first, or the new ground would be built around whoever stands in a crater
        place(server, first, firstWest, slot);
        place(server, second, !firstWest, slot);
        Ground.reset(server.overworld());
    }

    private void place(MinecraftServer server, ServerPlayer p, boolean west, Schedule.Slot slot) {
        p.closeContainer();
        p.setGameMode(GameType.SURVIVAL);
        p.removeAllEffects();
        p.setAbsorptionAmount(0);
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5);
        p.clearFire();
        p.damageCooldownTime = 0;
        p.setDeltaMovement(Vec3.ZERO);
        double x = START - slot.offsetX(), z = slot.offsetZ();
        // west looks east and east looks west
        p.teleportTo(server.overworld(), west ? -x : x, Ground.FLOOR, west ? z : -z, Set.of(), west ? -90 : 90, 0,
                true);
        p.resetFallDistance();
        Kit.give(p, totems);
        p.getInventory().setSelectedSlot(0);
        p.connection.send(new ClientboundSetHeldSlotPacket(0));
    }

    private void start(ServerPlayer first, ServerPlayer second) {
        ledger.clear();
        pearls.clear();
        reports[0] = reports[1] = null;
        popsBefore[0] = pops(first);
        popsBefore[1] = pops(second);
        // only now: on a full stomach they would heal a little while they wait
        first.setHealth(health);
        second.setHealth(health);
        fighting = true;
        boolean aOnFirst = Schedule.slot(match, seed).aOnFirst();
        ServerPlayNetworking.send(first, new Payloads.MatchStart(match, aOnFirst ? a : b, NAMES[1]));
        ServerPlayNetworking.send(second, new Payloads.MatchStart(match, aOnFirst ? b : a, NAMES[0]));
    }

    private void tellStop(ServerPlayer... players) {
        for (ServerPlayer p : players) {
            if (p != null) ServerPlayNetworking.send(p, new Payloads.MatchStop(match));
        }
    }

    private void write(MinecraftServer server, ServerPlayer first, ServerPlayer second) {
        Schedule.Slot slot = Schedule.slot(match, seed);
        String winner = switch (ended) {
            case FIRST_WINS -> slot.aOnFirst() ? "a" : "b";
            case SECOND_WINS -> slot.aOnFirst() ? "b" : "a";
            default -> "draw";
        };
        String end = ended == Event.TIME ? "time" : ended == Event.BOTH_DEAD ? "both" : "death";
        MatchResult.Side one = side(0, first), two = side(1, second);
        MatchResult r = new MatchResult(match, a, b, winner, end, slot.aOnFirst(), slot.aWest(), flow.fightTicks(),
                slot.aOnFirst() ? one : two, slot.aOnFirst() ? two : one,
                Math.round(server.getAverageTickTimeNanos() / 1e5) / 10.0);
        try {
            // opened and closed for every line, so a run that is stopped keeps what it has
            Files.writeString(out, r.toJson() + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            // only for a match that counts, so the two files always tell of the same ones
            Files.write(pearlsOut, pearlLines(slot.aOnFirst()), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOG.error("arena: could not write {} or {}", out, pearlsOut, e);
            stop(server, "arena: gave up");
        }
        LOG.info("arena: match {} of {}: {} by {} after {} ticks", match + 1, matches, winner, end, r.ticks());
    }

    private List<String> pearlLines(boolean aOnFirst) {
        List<PearlSummary.Line> lines = new ArrayList<>(pearls.lines(match, aOnFirst ? 0 : 1, "a", a));
        lines.addAll(pearls.lines(match, aOnFirst ? 1 : 0, "b", b));
        for (PearlSummary.Line l : lines) {
            if (l.pearl().why() == null) LOG.warn("arena: {} threw a pearl without announcing it", l.fighter());
        }
        return lines.stream().map(PearlSummary.Line::toJson).toList();
    }

    private MatchResult.Side side(int who, ServerPlayer p) {
        Payloads.Report r = reports[who];
        return new MatchResult.Side(ledger.dealt(who), ledger.taken(who), ledger.self(who),
                p == null ? 0 : pops(p) - popsBefore[who], r == null ? 0 : r.fps(), r == null ? 0 : r.minFps(),
                p == null ? 0 : p.connection.latency());
    }

    private void stop(MinecraftServer server, String why) {
        stopped = true;
        LOG.info(why);
        server.halt(false);
    }

    /** A player lost this much health and absorption to {@code source}. */
    public static void lost(ServerPlayer victim, DamageSource source, float lost) {
        if (instance != null && instance.fighting) instance.record(victim, source, lost);
    }

    private void record(ServerPlayer victim, DamageSource source, float lost) {
        int who = who(victim);
        if (who == Ledger.NOBODY || lost <= 0) return;
        lostNow += lost;
        int by = by(source);
        ledger.hurt(who, by, lost);
        if (source.is(DamageTypes.ENDER_PEARL)) pearls.landingCost(who, lost);
        else pearls.hurt(who, by, lost);
        if (Boolean.getBoolean("arena.debug")) {
            LOG.info("arena: {} lost {} to {} by {}, {} left", NAMES[who], lost, source.getMsgId(),
                    by == Ledger.NOBODY ? "nobody" : NAMES[by], victim.getHealth() + victim.getAbsorptionAmount());
        }
    }

    /** A pearl has just put {@code p} where they are now, and hurts them next. */
    public static void landed(ServerPlayer p, ThrownEnderpearl pearl, HitResult hit) {
        if (instance == null || !instance.fighting) return;
        instance.pearls.landed(pearl.getId(), pearl.tickCount, p.position(), name(hit));
        if (Boolean.getBoolean("arena.debug")) {
            LOG.info("arena: {} came out of a pearl at {} after {} ticks: it hit {} at {}", p.getGameProfile().name(),
                    p.position(), pearl.tickCount, name(hit), hit.getLocation());
        }
    }

    /** What ended a pearl's flight, as its row has it. A player can only be the opponent: nobody else is here. */
    private static String name(HitResult hit) {
        if (!(hit instanceof EntityHitResult e)) return "block";
        if (e.getEntity() instanceof Player) return "opponent";
        return e.getEntity() instanceof EndCrystal ? "crystal" : e.getEntity().getType().toShortString();
    }

    /** A blast is about to hit {@code victim} for {@code raw} damage; {@code hit} deals it. Tells both clients. */
    public static boolean blast(ServerPlayer victim, DamageSource source, Vec3 center, float raw, BooleanSupplier hit) {
        if (instance == null || !instance.fighting || who(victim) == Ledger.NOBODY) return hit.getAsBoolean();
        return instance.report(victim, source, center, raw, hit);
    }

    private boolean report(ServerPlayer victim, DamageSource source, Vec3 center, float raw, BooleanSupplier hit) {
        Vec3 feet = victim.position();
        boolean fresh = victim.damageCooldownTime <= 10; // the game's own line between a whole hit and the excess
        int popped = pops(victim);
        lostNow = 0;
        boolean hurt = hit.getAsBoolean();
        Payloads.Blast blast = new Payloads.Blast(match, source.is(DamageTypes.BAD_RESPAWN_POINT), center,
                victim.getGameProfile().name(), by(source) == who(victim), feet, raw, lostNow, fresh,
                pops(victim) > popped || victim.isDeadOrDying());
        for (int who = 0; who < 2; who++) {
            ServerPlayer p = player(victim.level().getServer(), who);
            if (p != null) ServerPlayNetworking.send(p, blast);
        }
        return hurt;
    }

    private int by(DamageSource source) {
        return source.is(DamageTypes.BAD_RESPAWN_POINT) ? anchorUser : who(source.getEntity());
    }

    /** 0 or 1 for the two fighters, else {@link Ledger#NOBODY}. */
    private static int who(Entity e) {
        if (!(e instanceof ServerPlayer p)) return Ledger.NOBODY;
        String name = p.getGameProfile().name();
        return name.equals(NAMES[0]) ? 0 : name.equals(NAMES[1]) ? 1 : Ledger.NOBODY;
    }

    private static ServerPlayer player(MinecraftServer server, int who) {
        return server.getPlayerList().getPlayerByName(NAMES[who]);
    }

    private static boolean here(ServerPlayer p) {
        return p != null && (p.isDeadOrDying() || p.connection.hasClientLoaded());
    }

    private static boolean dead(ServerPlayer p) {
        return p != null && p.isDeadOrDying();
    }

    /** Totems this player has ever popped; it lives in their statistics, so it survives a respawn. */
    private static int pops(ServerPlayer p) {
        return p.getStats().getValue(Stats.ITEM_USED, Items.TOTEM_OF_UNDYING);
    }
}
