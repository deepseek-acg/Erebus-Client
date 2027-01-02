package dev.erebus.client.bot;

import dev.erebus.client.module.combat.pearl.SelfMotion;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Where each way to hold the walking keys would take you, so footwork can be chosen by where it leads.
 *
 * <p>Every way is walked with {@link SelfMotion} over the real blocks, its keys held all the way. There are 9: the
 * eight directions and standing still. With something in the way there are 18, each with and without a jump.
 */
public final class Steps {
    /** How far ahead each way is walked. */
    public static final int TICKS = 10;

    private Steps() {
    }

    /**
     * What decides how far the keys carry you.
     *
     * @param yaw       the yaw the keys walk along
     * @param walkSpeed the movement speed attribute without the sprint's 1.3
     * @param friction  the friction of the block you stand on
     * @param jumpPower the jump's vertical speed
     * @param gravity   the pull a tick
     * @param canSprint whether you are fed enough to sprint
     */
    public record Body(float yaw, double walkSpeed, double friction, double jumpPower, double gravity,
                       boolean canSprint) {
    }

    /**
     * All the ways, walked from {@code now}.
     *
     * <p>Jumps have to be for something. Crystals do next to nothing to someone standing on flat ground and a third of
     * their health to someone in the air, so a jump to gain a little speed costs far more than it wins.
     *
     * @param blocked whether a block is in the way, which is what a jump is for
     */
    public static List<Step> all(SelfMotion.State now, Body body, SelfMotion.Collide blocks, boolean blocked) {
        List<Step> all = new ArrayList<>();
        for (int forward = -1; forward <= 1; forward++) {
            for (int left = -1; left <= 1; left++) {
                all.add(walk(now, body, blocks, forward, left, false));
                if (blocked) all.add(walk(now, body, blocks, forward, left, true));
            }
        }
        return all;
    }

    private static Step walk(SelfMotion.State now, Body body, SelfMotion.Collide blocks, int forward, int left,
                             boolean jump) {
        boolean sprint = forward == 1;
        // holding the sprint key does nothing on an empty stomach
        boolean sprinting = sprint && body.canSprint();
        // the same numbers Pearl Catch predicts the real player with
        SelfMotion.Input in = new SelfMotion.Input(forward, left, 1, body.yaw(),
                sprinting ? body.walkSpeed() * 1.3 : body.walkSpeed(), sprinting ? 0.026 : 0.02, body.friction(),
                jump, sprinting, body.jumpPower(), body.gravity());
        List<Vec3> path = new ArrayList<>(TICKS);
        SelfMotion.State s = now;
        for (int tick = 0; tick < TICKS; tick++) {
            s = SelfMotion.step(s, in, blocks);
            path.add(new Vec3(s.x(), s.y(), s.z()));
        }
        return new Step(forward, left, jump, sprint, List.copyOf(path));
    }
}
