package dev.erebus.client.bot;

import dev.erebus.client.input.HeldViewKeys;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.combat.crystal.Protection;
import dev.erebus.client.module.combat.crystal.ThreatSearch;
import dev.erebus.client.module.combat.crystal.ThreatWorld;
import dev.erebus.client.module.combat.pearl.SelfBlocks;
import dev.erebus.client.module.combat.pearl.SelfMotion;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Walks for the player: every tick it holds the walking keys of the step {@link Footwork} likes best. Only the keys:
 * the camera, the clicks and the hotbar stay with whoever has them.
 *
 * <p>Modules and the player always come first. {@code KeyMappingMixin} tells of every walking key that is set, and when
 * it wasn't the Feet they let go at once and keep off for a moment ({@link WalkTurn}), or for as long as the player's
 * finger stays on a key.
 */
public final class Feet {
    private static final double TICK_MS = 50;
    /** What a sprint multiplies the speed by. */
    private static final double SPRINT = 1.3;
    /** Lines drawn through the world for each place that is asked what stands ready there. */
    private static final int READY_LINES = 100;

    /** The Feet that are told of the keys, or null while none are at work, as it is for every player. */
    private static @Nullable Feet working;

    private final Minecraft mc = Minecraft.getInstance();
    private final Options options = mc.options;
    private final List<KeyMapping> walking = List.of(options.keyUp, options.keyDown, options.keyLeft, options.keyRight,
            options.keyJump, options.keySprint);
    private final Footwork.Weights weights;
    private final double distance;
    private final ThreatWorld world = new ThreatWorld();
    private final Grip<KeyMapping> grip = new Grip<>();
    private int tick;
    private Footwork.@Nullable Choice last;

    /** @param distance how far from the opponent to end up, flat */
    public Feet(Footwork.Weights weights, double distance) {
        this.weights = weights;
        this.distance = distance;
    }

    /**
     * Once a client tick, before the game reads the keys.
     *
     * @param picture this tick's
     * @param foe     the opponent in it, or null while out of sight
     */
    public void tick(Picture picture, @Nullable Player foe) {
        working = this;
        tick++;
        boolean screenOpen = mc.gui.screen() != null;
        grip.finger(tick, fingerResting(), screenOpen);
        LocalPlayer p = mc.player;
        Picture.Them them = picture.them();
        if (p == null || !p.isAlive() || them == null || foe == null || foe.isRemoved() || !foe.isAlive()
                || screenOpen || !grip.ourTurn(tick) || !modelled(p)) {
            letGo();
            return;
        }
        // where the server has them by the time our keys reach it
        Vec3 foeFeet = them.feet().add(them.velocity().scale(picture.me().ping() / TICK_MS));
        AABB body = p.getBoundingBox().move(p.position().reverse());
        BadPlace.Blocks blocks = new WorldBlocks(p.level());
        Footwork.Scene scene = new Footwork.Scene(foeFeet, them.velocity(), picture.me().charge(), them.charge(),
                distance, ready(p, foe, foeFeet, body), place -> BadPlace.at(body.move(place), blocks));
        boolean blocked = p.horizontalCollision && p.onGround();
        last = Footwork.choose(Steps.all(state(p), body(p), SelfBlocks.of(p), blocked),
                last == null ? null : last.step(), scene, weights);
        hold(p, last.step());
    }

    /** Gives every key back and is done, until the next {@link #tick}. */
    public void release() {
        letGo();
        if (working == this) working = null;
    }

    /** This tick's choice, or null while the keys aren't held. */
    public Footwork.@Nullable Choice last() {
        return last;
    }

    /** Whether a module or the player has the walking keys right now. */
    public boolean keptOff() {
        return !grip.ourTurn(tick);
    }

    private boolean fingerResting() {
        for (KeyMapping key : walking) if (InputSim.heldPhysically(key)) return true;
        return false;
    }

    private void letGo() {
        last = null;
        giveBack(grip.letGo());
    }

    private void giveBack(List<KeyMapping> keys) {
        if (!keys.isEmpty()) grip.mine(() -> keys.forEach(InputSim::handBack));
    }

    private void hold(LocalPlayer p, Step step) {
        int forward = step.forward(), left = step.left();
        if (HeldViewKeys.active(p)) {
            // the game will turn the keys from the held view to the player's own yaw, so turn them the other way first
            int[] keys = HeldViewKeys.translate(forward, left, HeldViewKeys.yaw(), p.getYRot());
            forward = keys[0];
            left = keys[1];
        }
        hold(options.keyUp, forward > 0);
        hold(options.keyDown, forward < 0);
        hold(options.keyLeft, left > 0);
        hold(options.keyRight, left < 0);
        hold(options.keyJump, step.jump());
        hold(options.keySprint, step.sprint());
    }

    private void hold(KeyMapping key, boolean down) {
        grip.hold(key, () -> InputSim.setKey(key, down));
    }

    // ---------------------------------------------------------------- told by KeyMappingMixin and InputSim

    /**
     * A key is about to be put down or up, by whomever. {@link InputSim#setKey} tells as well, since it leaves a key
     * alone that already is as a module wants it, and the mixin never hears of that.
     */
    public static void keySet(KeyMapping key, boolean down) {
        Feet feet = working;
        if (feet == null || !feet.walking.contains(key)) return;
        feet.giveBack(feet.grip.set(feet.tick, key, down, feet.mc.gui.screen() != null));
    }

    /** The game begins or ends setting every key to what the fingers hold, as it does after a screen. */
    public static void gameSetsKeys(boolean now) {
        if (working != null) working.grip.gameSets(now);
    }

    /**
     * The game is about to let go of every key, for a screen. The Feet give theirs back first: with Toggle Sprint the
     * game remembers that the sprint was on and puts it back when the screen closes, and it must not remember ours.
     */
    public static void gameLetsGo() {
        if (working == null) return;
        working.letGo();
        working.grip.gameSets(true);
    }

    // ---------------------------------------------------------------- what the steps are made of

    /** {@link SelfMotion} doesn't know these ways to move, so it would lead anywhere. */
    private static boolean modelled(LocalPlayer p) {
        return !p.getAbilities().flying && !p.isFallFlying() && !p.isInLiquid() && !p.onClimbable()
                && !p.isPassenger();
    }

    private static SelfMotion.State state(LocalPlayer p) {
        Vec3 v = p.getDeltaMovement();
        return new SelfMotion.State(p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, p.onGround(),
                p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo);
    }

    /** The same numbers Pearl Catch predicts with. Sneaking and eating, which slow the keys, are left out. */
    private static Steps.Body body(LocalPlayer p) {
        double speed = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
        if (p.isSprinting()) speed /= SPRINT;
        boolean canSprint = !p.isMovingSlowly()
                && (p.getFoodData().getFoodLevel() > 6 || p.getAbilities().mayfly);
        Level level = p.level();
        BlockState below = level.getBlockState(p.getBlockPosBelowThatAffectsMyMovement());
        float inBlock = level.getBlockState(p.blockPosition()).getBlock().getJumpFactor();
        double jumpFactor = inBlock == 1f ? below.getBlock().getJumpFactor() : inBlock;
        double jumpPower = p.getAttributeValue(Attributes.JUMP_STRENGTH) * jumpFactor + p.getJumpBoostPower();
        double gravity = p.getGravity();
        if (p.hasEffect(MobEffects.SLOW_FALLING) && p.getDeltaMovement().y <= 0) gravity = Math.min(gravity, 0.01);
        return new Steps.Body(p.getYRot(), speed, below.getBlock().getFriction(), jumpPower, gravity, canSprint);
    }

    /**
     * What one click of theirs could do to us at a place. Their crystals are looked up once for all places.
     *
     * @param body our body with its feet at zero
     */
    private ToDoubleFunction<Vec3> ready(LocalPlayer p, Player foe, Vec3 foeFeet, AABB body) {
        if (weights.ready() == 0) return place -> 0; // never asked
        Vec3 eye = foeFeet.add(0, foe.getEyeHeight(), 0);
        Protection armor = Protection.of(p, -1, false);
        world.begin(p.level(), eye, p);
        return place -> ThreatSearch.ready(world, eye, place, body.move(place), armor, READY_LINES);
    }

    /** The real blocks. */
    private static final class WorldBlocks implements BadPlace.Blocks {
        private final Level level;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        private WorldBlocks(Level level) {
            this.level = level;
        }

        @Override
        public boolean harms(int x, int y, int z) {
            BlockState s = level.getBlockState(pos.set(x, y, z));
            return !s.isAir() && (s.is(Blocks.COBWEB) || s.is(BlockTags.FIRE) || s.getFluidState().is(FluidTags.LAVA));
        }

        @Override
        public boolean holds(int x, int y, int z) {
            BlockState s = level.getBlockState(pos.set(x, y, z));
            return !s.isAir() && !s.getCollisionShape(level, pos).isEmpty();
        }
    }
}
