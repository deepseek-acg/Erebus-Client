package dev.erebus.client.module.movement;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.Life;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Turns ordinary bridging into ninja bridging: walk backwards off the end of a bridge looking down, with blocks in
 * hand, and it works the crouch key so you only crouch on the tick your next step would leave the block (vanilla's edge
 * back-off stops you on it then), and stand up again once the next block is down. You walk at full speed between
 * blocks instead of crawling crouched. A crouch you hold yourself is overridden the same way while it bridges.
 *
 * <p>With <b>Place</b> on it also clicks for you, once per block, when the crosshair is on the side of the block you
 * stand on that faces the way you are walking, and the block would go at the bridge's level, next to you. The view is
 * yours: looking down about 75 to 80 degrees puts the crosshair on that side as you reach the edge. If it misses, you
 * stay crouched at the edge rather than walk off.
 *
 * <p>All real input: the crouch key and use clicks. It stands aside while another module holds the hands, and when
 * you let go of the keys it keeps guarding the edge until your slide has stopped.
 */
public final class AutoBridge extends Module {
    /** How far below the next step something must be to count as standing on it: vanilla's step height. */
    private static final double SUPPORT = 0.6;
    /** Ticks before the same cell may be clicked again, in case the first click didn't take. */
    private static final int RECLICK = 4;

    private static AutoBridge instance;

    private final NumberSetting minPitch;
    private final BoolSetting place;

    /** Whether it is working the crouch key now. */
    private boolean steering;
    /** Whether it has the crouch key down. */
    private boolean crouched;
    /** Whether the sneak key was down at the end of the previous tick: the state the previous input packet carried. */
    private boolean sneakSent;
    private BlockPos lastCell;
    private int lastClickAt = -100;
    /** Notices a respawn: {@link #lastClickAt} is a tick of the old player. */
    private final Life life = new Life();
    private String why;

    public AutoBridge() {
        super("Scaffold", "Ninja bridges for you while you walk backwards. It sneaks at the edge and places the "
                + "blocks without slowing you down.", Category.MOVEMENT);
        instance = this;
        minPitch = add(new NumberSetting("Min pitch", "How far down you have to look before it bridges. You can see "
                + "the block under you from around 75-80°.", 65, 45, 90, 1).unit("°"));
        place = add(new BoolSetting("Place",
                "Place the next block for you. Turning this off only sneaks at the edge.", true));
    }

    @Override
    public String[] formerNames() {
        return new String[]{"Auto Bridge"};
    }

    /** Whether Scaffold is working the crouch key now: others leave it alone meanwhile. */
    public static boolean steering() {
        AutoBridge m = instance;
        return m != null && m.isEnabled() && m.steering;
    }

    @Override
    protected void onEnable() {
        steering = false;
        crouched = false;
        // The state the last input packet carried. A crouch you were already holding was sent long ago; only a crouch
        // this module is about to press has to wait a tick for the server to hear it.
        sneakSent = InputSim.sneakKeyDown();
        lastCell = null;
        why = null;
    }

    @Override
    protected void onDisable() {
        stop();
        why = null;
    }

    @Override
    public String suffix() {
        return why;
    }

    @Override
    public void onTick() {
        // the input packet for this tick has gone out: the server has this sneak state for the next click
        sneakSent = InputSim.sneakKeyDown();
    }

    @Override
    public void onPreTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) {
            // no player to ask: put the key back to how it is held, not leave the module's crouch stuck down
            if (crouched) InputSim.sneak(InputSim.sneakHeldPhysically());
            steering = false;
            crouched = false;
            return;
        }
        if (life.renewed(p)) lastCell = null;
        if (!engaged(p)) {
            stop();
            why = null;
            return;
        }
        steering = true;
        why = "bridging";
        // The sneak state at the end of the previous tick: that is what the previous input packet carried. Do not read
        // the key now: Block Clutch's bridge guard runs before this module and may set it this tick. The use click goes
        // out before this tick's input packet (Minecraft.handleKeybinds before LocalPlayer.tick), so a click on the
        // tick the crouch goes down is checked from the old standing state and the old position: Grim replays the
        // place at the last claimed position, and its hidden-face check can cancel it there. The client keeps the
        // predicted block, the player walks onto a ghost block, and the server pulls them back. A click waits for the
        // next tick, when the crouch and the edge stop have had a tick to be sent. A crouch you were already holding
        // was sent long ago: it does not wait.
        boolean sneaking = sneakSent;
        // crouch only when this tick's step would leave the block: the click goes in before the move
        // (Minecraft.tick handles keys before it ticks the player), but the block only counts once it is there, so
        // the tick the crouch goes down is still on the block and the next one walks on
        double[] step = Edges.step(p);
        boolean edge = Edges.leaves(p, step[0], step[1], SUPPORT);
        setCrouch(edge);
        // still crouched after this tick's decision: a click made as the crouch comes up would go out from a moving body
        boolean clicked = place.get() && bridging(p) && sneaking && InputSim.sneakKeyDown() && placeNext(p);
        // the first crouch tick has no click yet, so it must not look like a missed one
        if (edge && !clicked && sneaking && place.get() && bridging(p)
                && p.getDeltaMovement().horizontalDistanceSqr() < 1.0E-4) {
            why = pitchHint(p);
        }
    }

    /**
     * Whether to work the crouch key: on the ground, walking backwards looking down with blocks in hand; and, once
     * started, on until your keys are let go and the slide is over (a slide left to itself goes on off the edge), or you
     * walk away from the bridge, look up or jump.
     */
    private boolean engaged(LocalPlayer p) {
        if (mc.gui.screen() != null || Freecam.active() != null || p.getAbilities().flying || p.isPassenger()) return false;
        if (!p.onGround() || mc.options.keyJump.isDown() || p.isInWater() || p.onClimbable()) return false;
        if (InputLock.heldByOther(this)) return false;
        // Block Clutch is saving you or bridging: one module placing at a time
        if (BlockClutch.busy()) return false;
        if (bridging(p) && (steering || BlockClutch.usable(p.getMainHandItem()))) return true;
        // keys let go while bridging: keep the edge guarded until the slide is over
        var o = mc.options;
        boolean keys = o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown();
        return steering && !keys && p.getDeltaMovement().horizontalDistanceSqr() > 1.0E-6;
    }

    /** Walking backwards (not forwards as well) and looking down far enough. */
    private boolean bridging(LocalPlayer p) {
        return mc.options.keyDown.isDown() && !mc.options.keyUp.isDown() && p.getXRot() >= minPitch.get();
    }

    /**
     * Clicks to place the next block, if the crosshair is on a side of the block you stand on that faces the way you
     * walk, and the cell beside it is free, at the bridge's level and next to you. True if it clicked.
     */
    private boolean placeNext(LocalPlayer p) {
        if (!BlockClutch.usable(p.getMainHandItem()) || p.isUsingItem()) return false;
        HitResult hit = Crosshair.current();
        if (!(hit instanceof BlockHitResult b) || b.getType() != HitResult.Type.BLOCK) return false;
        Direction face = b.getDirection();
        if (face.getAxis() == Direction.Axis.Y) return false;
        BlockPos support = b.getBlockPos();
        // the block you stand on: its top at your feet (on the ground over a full block)
        if (Math.abs(support.getY() + 1 - p.getY()) > 1.0E-3) return false;
        if (!BlockClutch.supports(mc.level.getBlockState(support), support)) return false;
        double[] dir = Edges.push(p);
        double len = Math.hypot(dir[0], dir[1]);
        if (len < 1.0E-6 || (face.getStepX() * dir[0] + face.getStepZ() * dir[1]) / len < 0.3) return false;
        BlockPos cell = support.relative(face);
        double dx = cell.getX() + 0.5 - p.getX(), dz = cell.getZ() + 0.5 - p.getZ();
        if (dx * dx + dz * dz > 1.25 * 1.25) return false;
        if (!mc.level.getBlockState(cell).canBeReplaced()) return false;
        AABB box = new AABB(cell);
        if (p.getBoundingBox().intersects(box)) return false;
        if (!mc.level.getEntities(p, box, e -> e.blocksBuilding && !e.isRemoved()).isEmpty()) return false;
        if (cell.equals(lastCell) && p.tickCount - lastClickAt < RECLICK) return false;
        if (p.getItemInHand(InteractionHand.MAIN_HAND).isEmpty() || !InputSim.use()) return false;
        lastCell = cell;
        lastClickAt = p.tickCount;
        return true;
    }

    /**
     * Stopped at the edge with no click: which way to look. Crouched, vanilla stops you with the hitbox's edge on the
     * block's, the eye half a hitbox out past it; from there the crosshair meets the side of the block under you only
     * between looking down atan(eye / 0.3) and atan((eye + 1) / 0.3), about 77 to 82 degrees.
     */
    private static String pitchHint(LocalPlayer p) {
        double out = p.getBbWidth() / 2, eye = p.getEyeHeight();
        double lo = Math.toDegrees(Math.atan(eye / out)), hi = Math.toDegrees(Math.atan((eye + 1) / out));
        if (p.getXRot() < lo) return "look lower";
        if (p.getXRot() > hi) return "look higher";
        return "bridging";
    }

    private void setCrouch(boolean down) {
        if (down == crouched && InputSim.sneakKeyDown() == down) return;
        InputSim.sneak(down);
        crouched = down;
    }

    /** Hands the crouch key back as you hold it, or to the bridge guard when it keeps the edge. */
    private void stop() {
        if (steering) {
            LocalPlayer p = mc.player;
            if (p != null && BlockClutch.guardHolds(p)) InputSim.sneak(true); // no tick without the edge held
            else InputSim.sneak(InputSim.sneakHeldPhysically());
        }
        steering = false;
        crouched = false;
    }
}
