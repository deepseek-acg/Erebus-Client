package dev.erebus.client.module.movement;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.HeldView;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.AutoTotem;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Catches you on blocks when you are knocked off a bridge: towards the void, or a drop long enough to hurt. The way
 * players do it by hand (a "block clutch"): turn round, look down at the side of the bridge and place blocks out from
 * it, under where you are flying, before you are below it.
 *
 * <p>Each tick it follows your flight ({@link BridgeMath#fly}, vanilla's air physics, the first tick's drag the block's
 * when the hit lands while you stand), finds the empty cells whose tops you will pass down through, and the shortest
 * run of blocks from something solid out to one of them ({@link BridgeMath#plan}). Each block can only go on a face the
 * eye is outside of (the raycast can't reach a face from behind it), so the run is timed to your flight: you fly out
 * past the side of one block, then the next goes on it. None may go into your hitbox (the game refuses that), and the
 * last has to be down before you get there.
 *
 * <p>A knock is a hit, a shot or a blast (not fall damage, which moves you too, see {@link #hurt}), and it lasts until
 * you are down somewhere you stay. A fall of your own (walking or jumping off) is only caught over the void by default
 * (<b>Own falls</b>): a walk once steering back could no longer save it, a jump as it takes off when the whole arc
 * would come down in the void.
 *
 * <p>All real input: the hotbar slot picked with its number key, the camera turned by simulated mouse movement, and a
 * use click when the crosshair is on the face. The movement keys are let go while it places, so you fly the way it
 * planned. Keys, slot and view go back as soon as the keys you hold would still land you on the new blocks, or at the
 * latest when you touch down.
 *
 * <p>A landing is planned to leave {@link BridgeMath#GOOD_MARGIN} of room in front of the player, with up to two spare
 * blocks past the run: without that room, a catch that leaves them on the edge only puts the fall off by a moment. And
 * the <b>Bridge guard</b> (always, by default) keeps them from stepping off at all: crouch on just the ticks their next
 * step would go off an edge with a long drop or the void below, so vanilla's edge stop holds them on the block. A jump
 * off the edge can't be stopped by crouching, so at take-off the whole arc is planned for and caught when it would come
 * down in the void, instead of when steering back can no longer save it. With <b>Keep view</b> your screen stays on your
 * own view while your player turns to place ({@link HeldView}, as in Auto Pearl Catch), and your player turns back onto
 * it afterwards.
 */
public final class BlockClutch extends Module {
    /** Ticks of flight the plan looks at for a cell to land on: about a second covers any knockback off a bridge. */
    private static final int HORIZON = 30;
    /** Ticks of flight followed for the danger: about 200 blocks of fall. */
    private static final int FLIGHT = 120;
    /** Ticks after a hit's damage that a push from the server still counts as its knockback. */
    private static final int HIT_WINDOW = 15;
    /** Ticks to spare when a fall of your own is caught at the last moment it can be. */
    private static final int SPARE = 4;
    /** Ticks a step may be late, a normal one included, before the catch plans again from where the player is. */
    private static final int STEP_GRACE = 1;
    /** Ticks the catch keeps trying a block no run can be planned for before it lets go for Auto Clutch. */
    private static final int STALL_LIMIT = 4;
    /** How long one save may take at most. */
    private static final int TIMEOUT = 60;

    private static BlockClutch instance;

    private final NumberSetting minFall;
    private final ModeSetting ownFalls;
    private final NumberSetting maxBlocks;
    private final BoolSetting spare;
    private final BoolSetting letGo;
    private final ModeSetting bridgeGuard;
    private final NumberSetting guardFor;
    private final RangeSetting turnSpeed;
    private final BoolSetting keepView;
    private final BoolSetting lookBack;
    private final BoolSetting swapBack;

    private boolean active;
    private int ticks;
    private int originalSlot = -1;
    private int ourSlot = -1;
    private float startYaw, startPitch;
    private float aimYaw, aimPitch;
    private boolean turned;
    private boolean released;
    private boolean useHeldBack;
    private int placed;
    /** Ticks on the ground since touching down during a catch: the spare block gets a few. */
    private int downTicks;
    /** Whether this tick acts on a spare block, and how many have gone in this catch. */
    private boolean padding;
    private int spares;
    /** The run this catch follows: its blocks go in at its ticks, not by a fresh plan every tick. */
    private BridgeMath.Plan catchPlan;
    /** The step of {@link #catchPlan} that goes in next. */
    private int nextStep;
    /** Ticks running where no run could be planned and the next block has not gone in: let go for Auto Clutch after a few. */
    private int stalled;
    /** The player's tick count the bridge guard stays on until, after a catch: -1 when it isn't timed. */
    private int guardUntil = -1;
    /** Whether the bridge guard is holding crouch down now. */
    private boolean guarding;
    /** Set by a knock (a hit's motion, an explosion), until you are down somewhere you stay. */
    private boolean knocked;
    /** The player's tick count at the last damage from something (a hit, a shot): -1 for none. */
    private int hitAt = -1;
    /** The player's tick count when a wind charge of their own (or Auto Clutch's) was last on cooldown: -1 for none. */
    private int ownChargeAt = -1;
    private static final ItemStack WIND_CHARGE = new ItemStack(Items.WIND_CHARGE);
    private String why;
    /** This tick's answers about cells, for the planner's many questions about the same few. */
    private final Long2ByteOpenHashMap cells = new Long2ByteOpenHashMap();

    public BlockClutch() {
        super("Block Clutch", "Catches you on blocks when you are knocked off a bridge, towards the void or a long drop: "
                + "turns round and places blocks out from the bridge under where you are flying, one a tick, the way a block "
                + "clutch is done by hand. Uses real input: number keys, a visible turn of the camera and use clicks.",
                Category.MOVEMENT);
        instance = this;
        group("When");
        minFall = add(new NumberSetting("Min fall", "Only catch a fall at least this many blocks long (the void always "
                + "counts). Falls of 4 blocks or more hurt.", 6, 4, 40, 1).unit(" blocks"));
        ownFalls = add(new ModeSetting("Own falls", "Falls nobody knocked you into, when you walk or jump off an edge "
                + "yourself: caught only once steering back can't save you any more. Void: only into the void. Void and drops: "
                + "also drops of Min fall. Off: only knocks.", "Void", "Void", "Void and drops", "Off"));
        group("Placing");
        maxBlocks = add(new NumberSetting("Max blocks", "The most blocks one catch may place. A landing is planned to "
                + "leave 0.45 of a block of room in front of you, and up to two spare blocks may go past the run, so five "
                + "covers a sprint hit or Knockback I with room to spare.", 5, 1, 6, 1));
        spare = add(new BoolSetting("Spare block", "When you would come to rest with less than 0.45 of a block of room "
                + "in front of you, place up to two more blocks past the run, within Max blocks, so a landing a little "
                + "further than forecast still stops well on blocks. They go in as you slide out over the edge, a few ticks "
                + "after landing at most.", true));
        letGo = add(new BoolSetting("Let go of movement", "Let go of the movement keys while it places, so you fly the way "
                + "it planned. They come back as you hold them afterwards.", true));
        bridgeGuard = add(new ModeSetting("Bridge guard", "Stop you stepping off the edge of a bridge over the void: "
                + "crouch on just the ticks your next step would go off an edge with a drop of Min fall below, so vanilla's "
                + "edge stop holds you on the block. A jump off the edge is caught as you take off, when it would come down "
                + "in the void (with Own falls on). Always: everywhere, all the time. After catches: for Guard for seconds "
                + "after a catch. Off: "
                + "never. It never acts over ground with a short drop, while you hold crouch yourself, or while another "
                + "module works the keys.", "Always", "Always", "After catches", "Off"));
        guardFor = add(new NumberSetting("Guard for", "How long the bridge guard stays on after a catch, in seconds "
                + "(After catches).", 3, 0, 10, 0.5).unit(" s").visibleWhen(() -> bridgeGuard.is("After catches")));
        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns to the side of the bridge, in degrees per "
                + "second: the high end is its top speed, easing down to the low end as it lines up. A catch has a few "
                + "ticks at most, so it is fast.", 300, 2400, 60, 3600, 10).unit("°/s").logScale());
        keepView = add(new BoolSetting("Keep view", "Your screen stays where you were looking while your player turns to "
                + "place, and your mouse keeps turning your view. Afterwards your player turns back onto your view at Turn "
                + "speed and the two join up again (this replaces Look back); meanwhile your mouse turns both, so the gap only "
                + "closes. The server still sees every turn, as usual: only your screen doesn't show it.", false));
        lookBack = add(new BoolSetting("Look back", "Turn back to where you were looking afterwards.", true)
                .visibleWhen(() -> !keepView.get()));
        swapBack = add(new BoolSetting("Swap back", "Go back to the hotbar slot you had afterwards.", true));
    }

    @Override
    public void migrateSettings(com.google.gson.JsonObject saved) {
        ClutchSettings.migrate(saved);
    }

    /** Whether it is catching a fall now: Auto Clutch waits for it. */
    public static boolean catching() {
        BlockClutch m = instance;
        return m != null && m.isEnabled() && m.active;
    }

    /**
     * The player took damage. The server sends the player's motion after any damage that isn't drowning
     * (LivingEntity.hurtServer marks them hurt), fall damage and a cactus included, so only damage from something (an
     * attacker, an arrow, a blast) makes the motion after it a knock.
     */
    public static void hurt(DamageSource source) {
        BlockClutch m = instance;
        if (m == null || !m.isEnabled() || mc.player == null) return;
        if (source.getEntity() != null || source.getDirectEntity() != null || source.getSourcePosition() != null) {
            m.hitAt = mc.player.tickCount;
        }
    }

    /**
     * The server set the player's motion: a knock if a hit came just before. A hit while the last one's hurt time still
     * shields you sends no damage of its own but still knocks, hence the window; the motion the game sends after your
     * own moves (a mace's bounce, a spear's lunge) comes with no damage at all.
     */
    public static void moved() {
        BlockClutch m = instance;
        if (m == null || !m.isEnabled() || mc.player == null || m.hitAt < 0) return;
        int since = mc.player.tickCount - m.hitAt;
        if (since >= 0 && since <= HIT_WINDOW) m.knocked = true;
    }

    /**
     * An explosion pushed the player: a knock, unless it is the burst of a wind charge of their own (a wind charge jump)
     * and nothing hit them. A blast that hurts (a crystal, an anchor) sends its damage first.
     */
    public static void blasted() {
        BlockClutch m = instance;
        if (m == null || !m.isEnabled() || mc.player == null) return;
        int now = mc.player.tickCount;
        boolean hit = m.hitAt >= 0 && now - m.hitAt >= 0 && now - m.hitAt <= HIT_WINDOW;
        boolean ownCharge = m.ownChargeAt >= 0 && now - m.ownChargeAt >= 0 && now - m.ownChargeAt <= 30;
        if (ownCharge && !hit) return;
        m.knocked = true;
    }

    @Override
    protected void onEnable() {
        reset();
        knocked = false;
        hitAt = -1;
        ownChargeAt = -1;
    }

    @Override
    protected void onDisable() {
        if (active) finish(true);
        stopGuarding();
        guardUntil = -1;
        InputLock.release(this);
    }

    @Override
    public String suffix() {
        return why;
    }

    @Override
    public void onPreTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) {
            if (active) finish(false);
            return;
        }
        cells.clear();
        padding = false;
        if (!active) guardEdge(p);
        // the screen stays on your view while your player turns to place: renewed every tick of the catch
        else if (keepView.get()) HeldView.hold(this, profile());
        // the throw's cooldown (WindChargeItem.use) outlasts the flight down to a burst at your feet
        if (p.getCooldowns().isOnCooldown(WIND_CHARGE)) ownChargeAt = p.tickCount;
        boolean down = p.onGround() || p.isInWater() || p.isInLava() || p.onClimbable() || p.isPassenger();
        if (down && !p.onGround()) knocked = false; // water, a ladder: the knock is over

        if (active && InputLock.lost(this)) { // another module took the hands: it handles slot and view now
            finish(false);
            return;
        }
        if (active && ++ticks > TIMEOUT) {
            why = "gave up";
            finish(true);
            return;
        }
        if (active && placed > 0 && down && p.getDeltaMovement().y <= 0) {
            // on the new blocks (or caught by something else): the spare block if it is due in the next few ticks, then
            // everything back, the bridge guard sees to the slide
            if (p.onGround() && ++downTicks <= BridgeMath.SPARE_TICKS + BridgeMath.MAX_SPARES) {
                int slot = blockSlot(p);
                BridgeMath.Plan extra = spareBlock(p, slot, body(p), world(p));
                int left = Math.max(0, BridgeMath.SPARE_TICKS + 1 - downTicks);
                if (extra != null && extra.first().tick() <= left) {
                    act(p, slot, extra, extra.first(), false);
                    return;
                }
            }
            why = "caught";
            finish(true);
            guardEdge(p);
            return;
        }
        if (!eligible(p)) {
            if (active) {
                finish(true);
                guardEdge(p);
            } else {
                why = null;
            }
            return;
        }

        int slot = blockSlot(p);
        BridgeMath.Body body = body(p);
        BridgeMath.World world = world(p);
        BridgeMath.Flight flight = BridgeMath.fly(body, world, java.util.List.of(), FLIGHT);
        boolean own = !knocked && !active;
        // about to jump off the edge: the whole arc is still ahead, so plan for it now instead of when steering back can
        // no longer save it, when the blocks that would give room to spare may not fit any more
        boolean leap = false;
        double power = jumpPower(p);
        if (own && p.onGround() && mc.options.keyJump.isDown() && !p.isInWater() && !p.isInLava()
                && !p.onClimbable() && p.level().noCollision(p, p.getBoundingBox().move(0, power, 0))) {
            BridgeMath.Body jumped = jumpBody(p, body, power);
            BridgeMath.Flight f = BridgeMath.fly(jumped, world, java.util.List.of(), FLIGHT);
            if (dangerous(f)) {
                body = jumped;
                flight = f;
                leap = true;
            }
        }
        if (!leap && safe(flight, body, world, own)) {
            if (active && placed > 0) {
                BridgeMath.Plan extra = spareBlock(p, slot, body, world);
                if (extra != null) { // a landing on the edge of the last block: one more past it
                    act(p, slot, extra, extra.first(), false);
                    return;
                }
                // the run is down: give everything back now if the keys you hold would still land you on it, else keep
                // still until you are down (a key held into the fall can push you past the end of the last block)
                if (!letGo.get() || safe(BridgeMath.fly(withHeldKeys(p, body), world, java.util.List.of(), FLIGHT),
                        body, world, false)) {
                    why = "caught";
                    finish(true);
                    guardEdge(p);
                    return;
                }
                letGoOfMovement();
                keepAim();
                return;
            }
            if (active) { // caught some other way before a block went down
                finish(true);
                guardEdge(p);
            }
            if (p.onGround()) knocked = false; // down where you stay: the knock is over
            why = null;
            return;
        }
        // the plan is for the flight it will steer: once it starts, the movement keys are let go
        BridgeMath.Body planned = letGo.get() ? coast(body) : body;
        // your own fall: yours to stop while steering back still can, unless the catch has to start now or never
        // crouched on the ground (or Auto Bridge working the crouch key), vanilla's edge back-off keeps you on: the
        // forecast doesn't know that
        boolean yours = !leap && own && (p.onGround() && (InputSim.sneakKeyDown() || AutoBridge.steering())
                || canSteerBack(p, body, world));
        if (yours && (p.onGround() || BridgeMath.plan(planned, world, this::laterTurnTicks, maxBlocks.get().intValue(),
                p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) + 1, p.blockInteractionRange(), HORIZON, FLIGHT) != null)) {
            why = null;
            return;
        }
        boolean voidBelow = !flight.lands() || flight.at(flight.land())[1] < mc.level.getMinY();
        if (slot < 0) {
            if (active) finish(true);
            why = "no blocks";
            return;
        }
        double okFall = p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) + 1;
        if (active && catchPlan != null && nextStep < catchPlan.steps().size()) {
            followRun(p, slot, planned, world, okFall);
            return;
        }
        BridgeMath.Plan plan = BridgeMath.plan(planned, world, this::turnTicks, maxBlocks.get().intValue(), okFall,
                p.blockInteractionRange(), HORIZON, FLIGHT, spare.get() && spares == 0);
        if (plan == null) {
            // lost on the way down: the view and slot stay where they got to, for another try or Auto Clutch, instead
            // of turning back up for nothing
            if (active) finish(false);
            why = yours ? null : "out of reach";
            return;
        }
        if (!active) {
            if (!claim(voidBelow || flight.fall() >= p.getHealth() + p.getAbsorptionAmount())) return;
            start(p);
        }
        catchPlan = plan;
        nextStep = 0;
        int before = placed;
        act(p, slot, plan, plan.first(), false);
        if (placed > before) nextStep++;
    }

    /**
     * One tick of a catch that has a run under way: place the run's next block, and when its time has gone, plan again
     * from where the player really is, before the run falls behind. The first run is kept for what a new plan misses:
     * once the knock has lifted the player into the air, a fresh plan can be shorter or missing, and dropping the run
     * there is how a catch came up short. If no new run and no rest of this one can be timed, the block is kept for a
     * few ticks (a block a tick late may still catch), then the hands go back for Auto Clutch.
     */
    private void followRun(LocalPlayer p, int slot, BridgeMath.Body planned, BridgeMath.World world, double okFall) {
        BridgeMath.Step s = catchPlan.steps().get(nextStep);
        if (!mc.level.getBlockState(new BlockPos(s.x(), s.y(), s.z())).canBeReplaced()) {
            nextStep++; // already there (another module, or a click a tick late): on to the next
            stalled = 0;
            return;
        }
        if (!world.support(s.sx(), s.sy(), s.sz())) {
            // the block before this one never went in (a click the game refused): try that one again
            if (nextStep > 0) nextStep--;
            return;
        }
        int before = placed;
        act(p, slot, catchPlan, s, ticks > s.tick());
        if (placed > before) {
            nextStep++;
            stalled = 0;
            return;
        }
        if (ticks <= s.tick() + STEP_GRACE) return; // its turn has not come, or it is a normal tick late
        // its time has gone (a slow turn, a refused click): a run from where the player is now may still catch, and it
        // should be followed from here; the rest of this run is next, since a fresh plan from the air may be shorter or
        // missing; keeping the block is the last chance
        BridgeMath.Plan again = BridgeMath.plan(planned, world, this::turnTicks, maxBlocks.get().intValue(), okFall,
                p.blockInteractionRange(), HORIZON, FLIGHT, spare.get() && spares == 0);
        if (again == null) {
            again = BridgeMath.retime(planned, world, this::turnTicks, catchPlan.steps(), nextStep,
                    p.blockInteractionRange(), FLIGHT);
        }
        if (again != null) {
            catchPlan = again;
            nextStep = 0;
            stalled = 0;
            act(p, slot, again, again.first(), false);
            if (placed > before) nextStep++;
            return;
        }
        if (++stalled > STALL_LIMIT) {
            // nothing can be planned and the block is still not in: let go, so Auto Clutch can plan the fall with
            // water, charges or pearls rather than the keys staying held for the whole timeout
            why = "out of reach";
            finish(false);
        }
    }

    /** Whether a fall can hurt here at all, and the module may act. */
    private boolean eligible(LocalPlayer p) {
        if (p.isCreative() || p.isSpectator() || p.getAbilities().mayfly || p.getAbilities().invulnerable) return false;
        if (p.isFallFlying() || p.hasEffect(MobEffects.SLOW_FALLING) || p.hasEffect(MobEffects.LEVITATION)) return false;
        if (mc.screen != null || Freecam.active() != null) return false;
        return active || knocked || !ownFalls.is("Off");
    }

    /**
     * Whether a flight ends somewhere it may: not in the void, and from a knock (or with Void and drops) not after a fall
     * of Min fall or more, nor on the very edge of a block, where the slide goes on off it.
     */
    private boolean safe(BridgeMath.Flight f, BridgeMath.Body body, BridgeMath.World world, boolean own) {
        if (!f.lands() || f.at(f.land())[1] < mc.level.getMinY()) return false;
        if (own && !ownFalls.is("Void and drops")) return true;
        return f.fall() < minFall.get() && (f.land() <= 1 || BridgeMath.holds(f, body, world, java.util.List.of()));
    }

    /**
     * Whether a fall of your own could still be stopped: by letting go of the keys, or by pushing back the way you came
     * (against a fall off an edge nothing you could press does better). On the ground it nearly always can, and the
     * block under an edge would have to go in before you are off it, so a walk off an edge is left to you; holding you
     * back there would get in the way of moving about.
     */
    private boolean canSteerBack(LocalPlayer p, BridgeMath.Body body, BridgeMath.World world) {
        // Player.getFlyingSpeed in the air, LivingEntity.getFrictionInfluencedSpeed on the ground; pressing back stops a
        // sprint
        double ground = Edges.groundSpeed(p) / (p.isSprinting() ? 1.3 : 1);
        return safe(BridgeMath.fly(coast(body), world, java.util.List.of(), FLIGHT), body, world, true) // letting go
                || safe(BridgeMath.steerBack(body, world, FLIGHT, 0.02, ground), body, world, true);
    }

    /**
     * {@link #turnTicks} {@link #SPARE} ticks later: a catch that would still work from then can wait. The spare ticks
     * cover a turn slower than the estimate (its easing, a low frame rate: the camera moves once a frame).
     */
    private int laterTurnTicks(int x, int y, int z, int face) {
        int t = turnTicks(x, y, z, face);
        return t < 0 ? -1 : t + SPARE;
    }

    /** The movement keys' push at {@code speed} (Entity.getInputVector). */
    private static double[] push(LocalPlayer p, double speed) {
        var mv = p.input.getMoveVector();
        double len = Math.sqrt(mv.x * mv.x + mv.y * mv.y);
        if (len < 1.0E-4) return new double[2];
        double sx = mv.x / Math.max(1, len) * speed, sz = mv.y / Math.max(1, len) * speed;
        float rad = p.getYRot() * Mth.DEG_TO_RAD;
        double sin = Mth.sin(rad), cos = Mth.cos(rad);
        return new double[]{sx * cos - sz * sin, sz * cos + sx * sin};
    }

    /** Takes the hands: when they are free, or over the void from anyone but Auto Totem. */
    private boolean claim(boolean deadly) {
        if (InputLock.tryClaim(this)) return true;
        if (deadly && !(InputLock.holder() instanceof AutoTotem) && !(InputLock.holder() instanceof AutoClutch)) {
            InputLock.take(this);
            return true;
        }
        why = "hands busy";
        return false;
    }

    private void start(LocalPlayer p) {
        stopGuarding(); // crouching lowers the eye the plan reaches from
        guardUntil = -1;
        active = true;
        ticks = 0;
        placed = 0;
        spares = 0;
        catchPlan = null;
        nextStep = 0;
        stalled = 0;
        originalSlot = InputSim.selectedSlot();
        ourSlot = -1;
        startYaw = p.getYRot();
        startPitch = p.getXRot();
        turned = false;
        if (keepView.get()) HeldView.hold(this, profile()); // from your view as it is now
    }

    /** One tick of a plan: the keys, the slot, the camera, and the click when the crosshair is on the face. */
    private void act(LocalPlayer p, int slot, BridgeMath.Plan plan, BridgeMath.Step s, boolean late) {
        if (letGo.get()) letGoOfMovement();
        if (p.isUsingItem() || mc.options.keyUse.isDown()) {
            // a held use key eats clicks (Minecraft.handleKeybinds drops them while an item is in use): let go of it
            if (mc.options.keyUse.isDown()) {
                mc.options.keyUse.setDown(false);
                useHeldBack = true;
            }
            if (p.isUsingItem()) return;
        }
        if (InputSim.selectedSlot() != slot) {
            InputSim.selectSlot(slot);
            ourSlot = slot;
        }
        BlockPos support = new BlockPos(s.sx(), s.sy(), s.sz());
        BlockPos cell = new BlockPos(s.x(), s.y(), s.z());
        Direction face = Direction.from3DDataValue(s.face());
        aimAt(p, s, plan, support, face, late);
        keepAim();
        why = String.format(Locale.ROOT, "%d block%s", plan.steps().size(), plan.steps().size() == 1 ? "" : "s");
        // the click goes out before this tick's move (Minecraft.tick: handleKeybinds, then tickEntities), so it is
        // checked against the hitbox where it is now: the game refuses a block that would go into it
        if (!Crosshair.hits(Crosshair.current(), support, face)) return;
        if (!mc.level.getBlockState(cell).canBeReplaced() || p.getBoundingBox().intersects(new AABB(cell))) return;
        if (InputSim.use()) {
            placed++;
            if (padding) spares++;
            why = "placing";
        }
    }

    /**
     * Aims at the middle of the face the first block goes on, from where the eye will be when the click can come: the
     * next tick at the soonest, since the camera turns between ticks and the click is checked at the next one. Flying out
     * from the bridge, the view to the face gets flatter every tick; a view worked out from where the eye is now is a
     * tick late and passes under the bridge, and the edge of the face nearest the view is the first part it misses.
     */
    private void aimAt(LocalPlayer p, BridgeMath.Step s, BridgeMath.Plan plan, BlockPos support, Direction face,
                       boolean late) {
        double[] feet = plan.flight().at(Math.max(1, s.tick()));
        Vec3 eye = late ? p.getEyePosition() : new Vec3(feet[0], feet[1] + p.getEyeHeight(), feet[2]);
        Vec3 to = Vec3.atCenterOf(support).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5).subtract(eye);
        double flat = Math.sqrt(to.x * to.x + to.z * to.z);
        aimYaw = flat < 0.05 ? p.getYRot() : (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        aimPitch = (float) Mth.clamp(Math.toDegrees(-Math.atan2(to.y, flat)), -90, 90);
        turned = true;
    }

    private void keepAim() {
        if (!turned || mc.player == null) return;
        float yaw = mc.player.getYRot();
        MouseSim.aim(yaw + Mth.wrapDegrees(aimYaw - yaw), aimPitch, profile(), true);
    }

    /**
     * Ticks the camera needs to turn onto the middle of a face from the view now, at the top speed with some of it lost
     * to easing in and out; 0 when it is about there. The angle is the one between the two directions: looking nearly
     * straight down, a point a little behind you is a yaw of 180 degrees away but only a few degrees of turn.
     */
    private int turnTicks(int x, int y, int z, int face) {
        LocalPlayer p = mc.player;
        Direction d = Direction.from3DDataValue(face);
        Vec3 to = new Vec3(x + 0.5 + d.getStepX() * 0.5, y + 0.5 + d.getStepY() * 0.5, z + 0.5 + d.getStepZ() * 0.5)
                .subtract(p.getEyePosition());
        Vec3 view = Vec3.directionFromRotation(p.getXRot(), p.getYRot());
        double cos = Mth.clamp(view.dot(to.normalize()), -1, 1);
        double angle = Math.toDegrees(Math.acos(cos));
        if (angle < 3) return 0;
        double perTick = turnSpeed.high() / 20.0 * 0.6;
        return (int) Math.ceil(angle / perTick);
    }

    private MouseSim.Profile profile() {
        MouseSim.Profile d = MouseSim.Profile.DEFAULT;
        float top = (float) (turnSpeed.high() * (1 + ThreadLocalRandom.current().nextGaussian() * 0.04));
        top = (float) Mth.clamp(top, turnSpeed.low(), turnSpeed.high());
        return new MouseSim.Profile(top, turnSpeed.lowFloat(), d.ease(), d.curve(), 0f, d.overshootDeg(), d.overshootMin());
    }

    /**
     * The spare blocks for a run that is down, if the landing leaves less than {@link BridgeMath#GOOD_MARGIN}: up to
     * {@link BridgeMath#MAX_SPARES} of them, within Max blocks. Null if they needn't or can't.
     */
    private BridgeMath.Plan spareBlock(LocalPlayer p, int slot, BridgeMath.Body body, BridgeMath.World world) {
        int left = maxBlocks.get().intValue() - placed;
        if (!spare.get() || spares >= BridgeMath.MAX_SPARES || slot < 0 || left <= 0) return null;
        BridgeMath.Plan extra = BridgeMath.pad(body, world, this::turnTicks,
                p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) + 1, p.blockInteractionRange(), FLIGHT,
                Math.min(left, BridgeMath.MAX_SPARES - spares));
        padding = extra != null;
        return extra;
    }

    /**
     * The bridge guard: crouch on a tick your next step on the ground would go off an edge with a drop of Min fall below,
     * so vanilla's edge back-off stops you on the block; crouch as you hold it otherwise. It is on always, or for a
     * while after a catch, by the setting, and never while jumping (crouching doesn't stop a jump), while Auto Bridge
     * works the crouch key, or while another module has the hands. Off a short drop (ordinary ground) it never acts.
     */
    private void guardEdge(LocalPlayer p) {
        if (guardUntil >= 0 && p.tickCount > guardUntil) guardUntil = -1;
        boolean want = false;
        if (!active && mc.screen == null && Freecam.active() == null && !AutoBridge.steering()
                && !InputLock.heldByOther(this) && guardOn(p) && p.onGround() && !mc.options.keyJump.isDown()
                && steady(p) && !InputSim.sneakHeldPhysically()) {
            double[] step = Edges.step(p);
            want = Edges.leaves(p, step[0], step[1], minFall.get());
        }
        if (want == guarding) return;
        if (want) InputSim.sneak(true);
        else if (!AutoBridge.steering()) InputSim.sneak(InputSim.sneakHeldPhysically());
        guarding = want;
    }

    /** Whether the bridge guard is on now: always, or for a while after a catch. */
    private boolean guardOn(LocalPlayer p) {
        if (bridgeGuard.is("Off")) return false;
        return bridgeGuard.is("Always") || guardUntil >= 0 && p.tickCount <= guardUntil;
    }

    /** Whether the player is somewhere the crouch key does anything for the guard: standing, not flying or riding, and
     * not in water or on a ladder, where crouching does nothing. */
    private static boolean steady(LocalPlayer p) {
        return !p.getAbilities().flying && !p.isPassenger() && !p.isInWater() && !p.isInLava() && !p.onClimbable();
    }

    private void stopGuarding() {
        if (!guarding) return;
        if (mc.player != null && !AutoBridge.steering()) InputSim.sneak(InputSim.sneakHeldPhysically());
        guarding = false;
    }

    /**
     * The vertical speed the player's next jump would start with (LivingEntity.getJumpPower): the jump strength of the
     * block under them or in them (the one they stand in wins unless it is the usual 1), and Jump Boost.
     */
    private double jumpPower(LocalPlayer p) {
        float inBlock = mc.level.getBlockState(p.blockPosition()).getBlock().getJumpFactor();
        double below = mc.level.getBlockState(p.getBlockPosBelowThatAffectsMyMovement()).getBlock().getJumpFactor();
        return p.getAttributeValue(Attributes.JUMP_STRENGTH) * (inBlock == 1f ? below : inBlock)
                + p.getJumpBoostPower();
    }

    /**
     * The body at the take-off of the jump the player is about to make: the game's jump power up, the keys they hold
     * pushing at the ground's speed on that tick and the air's after, and a sprint's boost along the view.
     */
    private BridgeMath.Body jumpBody(LocalPlayer p, BridgeMath.Body b, double power) {
        var o = mc.options;
        float forward = held(o.keyUp, o.keyDown), strafe = held(o.keyLeft, o.keyRight);
        double slow = p.isMovingSlowly() ? p.getAttributeValue(Attributes.SNEAKING_SPEED) : 1;
        return BridgeMath.jump(b, forward, strafe, p.getYRot(), p.isSprinting(), Edges.groundSpeed(p) * slow,
                p.isSprinting() ? 0.026 : 0.02, power);
    }

    /** Whether a flight ends somewhere you don't stay: in the void, below the world, or (with Void and drops) after a
     * fall of Min fall, when that is what a fall of your own is caught for. */
    private boolean dangerous(BridgeMath.Flight f) {
        if (!f.lands() || f.at(f.land())[1] < mc.level.getMinY()) return true;
        return ownFalls.is("Void and drops") && f.fall() >= minFall.get();
    }

    /**
     * The body with the movement keys the player holds pushing it, from the view it will have once handed back: what
     * the flight would be if the keys went back now.
     */
    private BridgeMath.Body withHeldKeys(LocalPlayer p, BridgeMath.Body b) {
        var o = mc.options;
        float forward = held(o.keyUp, o.keyDown), strafe = held(o.keyLeft, o.keyRight);
        // handed back, your player turns onto your held view, or back to where it was with Look back
        float yaw = HeldView.owner() == this ? HeldView.yaw() : turned && lookBack.get() ? startYaw : p.getYRot();
        double[] a = Edges.push(forward, strafe, yaw, p.isSprinting() ? 0.026 : 0.02);
        return new BridgeMath.Body(b.x(), b.y(), b.z(), b.vx(), b.vy(), b.vz(), b.gravity(), b.halfWidth(), b.height(),
                b.eye(), b.fallSoFar(), b.onGround(), b.groundDrag(), a[0], a[1]);
    }

    private static float held(KeyMapping plus, KeyMapping minus) {
        boolean a = InputSim.heldPhysically(plus), b = InputSim.heldPhysically(minus);
        return a == b ? 0 : a ? 1 : -1;
    }

    private void letGoOfMovement() {
        KeyMapping[] keys = {mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight};
        for (KeyMapping k : keys) {
            if (k.isDown()) k.setDown(false);
        }
        released = true;
    }

    /** Done or called off: keys as the player holds them, slot and view back, the hands let go. */
    private void finish(boolean giveBack) {
        if (mc.screen == null) {
            if (released) {
                for (KeyMapping k : new KeyMapping[]{mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight}) {
                    k.setDown(InputSim.heldPhysically(k)); // held keys walk on at once, the bridge guard keeps you on
                }
            }
            if (useHeldBack) mc.options.keyUse.setDown(InputSim.heldPhysically(mc.options.keyUse));
        }
        released = false;
        useHeldBack = false;
        boolean heldView = HeldView.owner() == this;
        if (heldView) {
            // your player turns back onto your view (HeldView's catch-up), whatever the outcome
            if (turned && MouseSim.aimingAt(aimYaw, aimPitch)) MouseSim.stop();
            HeldView.release(this);
        }
        if (giveBack && mc.player != null) {
            if (swapBack.get() && originalSlot >= 0 && ourSlot >= 0 && InputSim.selectedSlot() == ourSlot
                    && originalSlot != ourSlot && mc.screen == null) {
                InputSim.selectSlot(originalSlot);
            }
            if (turned && !heldView) {
                if (lookBack.get()) MouseSim.returnTo(startYaw, startPitch, profile(), 0);
                else if (MouseSim.aimingAt(aimYaw, aimPitch)) MouseSim.stop();
            }
        } else if (turned && !heldView && MouseSim.aimingAt(aimYaw, aimPitch)) {
            MouseSim.stop();
        }
        InputLock.release(this);
        if (placed > 0) {
            knocked = false; // a catch is one save: the next needs another knock
            if (bridgeGuard.is("After catches") && guardFor.get() > 0 && mc.player != null) {
                guardUntil = mc.player.tickCount + (int) Math.round(guardFor.get() * 20);
            }
        }
        reset();
    }

    private void reset() {
        active = false;
        ticks = 0;
        originalSlot = -1;
        ourSlot = -1;
        turned = false;
        placed = 0;
        spares = 0;
        downTicks = 0;
        catchPlan = null;
        nextStep = 0;
        stalled = 0;
    }

    // =====================================================================================================
    // The player and the world, for the planner
    // =====================================================================================================

    private BridgeMath.Body body(LocalPlayer p) {
        Vec3 v = p.getDeltaMovement();
        // the tick that starts on the ground takes the block's slipperiness (LivingEntity.travelInAir)
        double groundDrag = p.level().getBlockState(p.getBlockPosBelowThatAffectsMyMovement()).getBlock().getFriction() * 0.91;
        double ax = 0, az = 0;
        if (!letGo.get() || !active && !knocked) {
            // the input keeps pushing the way it does now while in the air (Player.getFlyingSpeed)
            double[] a = push(p, p.isSprinting() ? 0.026 : 0.02);
            ax = a[0];
            az = a[1];
        }
        return new BridgeMath.Body(p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, p.getGravity(), p.getBbWidth() / 2,
                p.getBbHeight(), p.getEyeHeight(), p.fallDistance, p.onGround(), groundDrag, ax, az);
    }

    /** The body with nothing pressed: the flight once the movement keys are let go. */
    private static BridgeMath.Body coast(BridgeMath.Body b) {
        if (b.ax() == 0 && b.az() == 0) return b;
        return new BridgeMath.Body(b.x(), b.y(), b.z(), b.vx(), b.vy(), b.vz(), b.gravity(), b.halfWidth(), b.height(),
                b.eye(), b.fallSoFar(), b.onGround(), b.groundDrag(), 0, 0);
    }

    private BridgeMath.World world(LocalPlayer p) {
        return new BridgeMath.World() {
            @Override
            public boolean empty(int x, int y, int z) {
                return (cell(x, y, z) & 1) != 0;
            }

            @Override
            public boolean support(int x, int y, int z) {
                return (cell(x, y, z) & 2) != 0;
            }

            @Override
            public double floor(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
                return AutoClutch.floor(AutoClutch::topOf, minX, minZ, maxX, maxZ, fromY, toY);
            }
        };
    }

    /** Bit 1: a block can be placed in this cell. Bit 2: a block can be placed on this one's faces. */
    private byte cell(int x, int y, int z) {
        long key = BridgeMath.pack(x, y, z);
        if (cells.containsKey(key)) return cells.get(key);
        BlockPos pos = new BlockPos(x, y, z);
        byte v = 0;
        if (mc.level.isInWorldBounds(pos)) {
            BlockState state = mc.level.getBlockState(pos);
            if (state.canBeReplaced()) {
                // nobody else in the way: the game refuses a block that would go into any entity (isUnobstructed)
                boolean free = mc.level.getEntities(mc.player, new AABB(pos),
                        e -> e.blocksBuilding && !e.isRemoved()).isEmpty();
                if (free) v |= 1;
            } else if (supports(state, pos)) {
                v |= 2;
            }
        }
        cells.put(key, v);
        return v;
    }

    /**
     * A full block a click places against rather than uses: one with a menu (a crafting table, a chest) or a reaction
     * (a note block, a respawn anchor) would take the click instead.
     */
    static boolean supports(BlockState state, BlockPos pos) {
        if (!state.isCollisionShapeFullBlock(mc.level, pos) || state.hasBlockEntity()) return false;
        Block b = state.getBlock();
        if (b instanceof NoteBlock || b instanceof RespawnAnchorBlock) return false;
        return state.getMenuProvider(mc.level, pos) == null;
    }

    /**
     * The hotbar slot of a block to catch with: a full solid block that stays where it is put (not sand or gravel) and
     * you stop on (not slime or ice) safely (not magma). The one in hand first, then the biggest stack.
     */
    private static int blockSlot(LocalPlayer p) {
        int sel = p.getInventory().getSelectedSlot();
        if (usable(p.getInventory().getItem(sel))) return sel;
        int best = -1, count = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (usable(s) && s.getCount() > count) {
                best = i;
                count = s.getCount();
            }
        }
        return best;
    }

    static boolean usable(ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof BlockItem bi)) return false;
        Block b = bi.getBlock();
        if (b instanceof FallingBlock || b instanceof TntBlock || b instanceof MagmaBlock) return false;
        // slime bounces you and ice slides you on: either can throw you off the end of the new blocks
        if (b.getFriction() > 0.6f) return false;
        BlockState state = b.defaultBlockState();
        return !state.hasBlockEntity() && state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }
}
