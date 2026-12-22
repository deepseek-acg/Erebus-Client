package dev.erebus.client.module.movement.antivoid;

import dev.erebus.client.module.combat.pearl.PearlPhysics;
import dev.erebus.client.module.movement.BridgeMath;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Landing;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Setup;
import java.util.List;

/**
 * Plays a fall tick by tick as the module does: {@link FallWatch} judges each tick, a throw it calls for turns a camera
 * with the movement keys up, and the click goes out when {@link VoidSave} says so. The server's side is played too: the
 * pearl flies from where the player really was, he falls on meanwhile, and is then put where it brings him.
 */
final class VoidSim {
    /** The top of the platform the falls start from, with open void below, as on the in-game test rig. */
    static final int TOP = -30;
    static final double KILL = -128, EYE = 1.62, GRAVITY = 0.08;
    /** Push of the keys in the air, a tick, as the game scales them: W sprinting, and W or S walking. */
    static final double SPRINT = 0.0255, WALK = 0.0196;
    static final int MAX_TICKS = 240;
    /** The fall that kills a player at full health. */
    static final double DEADLY = 23;
    /** Room for a slow test machine: what a search costs is pinned in VoidPearlPlannerTest, by counting. */
    static final long BUDGET = 10_000_000_000L;

    private VoidSim() {
    }

    /** The movement keys the player holds: his push along z on this tick of the fall. */
    @FunctionalInterface
    interface Keys {
        Keys NONE = (tick, p) -> 0;

        double push(int tick, Player p);
    }

    /** The camera: the ticks it needs to a view, and its way there. */
    interface Camera {
        int ticks(float yaw, float pitch);

        /** The turn between this tick and the next. */
        void toward(Landing at);

        float yaw();

        float pitch();
    }

    /** A camera that is on the throw a fixed number of ticks after the turn starts, and follows it from then on. */
    static Camera fixed(float yaw, int turnTicks) {
        return new Camera() {
            private float toYaw = yaw, toPitch;
            private int turned;

            @Override
            public int ticks(float y, float p) {
                return Math.max(0, turnTicks - turned);
            }

            @Override
            public void toward(Landing at) {
                if (++turned < turnTicks) return;
                toYaw = at.yaw();
                toPitch = at.pitch();
            }

            @Override
            public float yaw() {
                return toYaw;
            }

            @Override
            public float pitch() {
                return toPitch;
            }
        };
    }

    /** The camera as the game turns it at the default Turn speed, sweeping over everything on its way. */
    static Camera turning(float yaw, float pitch) {
        return new Camera() {
            private double atYaw = yaw, atPitch = pitch;

            @Override
            public int ticks(float y, float p) {
                return BridgeMath.turnTicks(Math.hypot(wrap(y - atYaw), p - atPitch), 1, 16, 700, 1000);
            }

            @Override
            public void toward(Landing at) {
                double dy = wrap(at.yaw() - atYaw), dp = at.pitch() - atPitch, gap = Math.hypot(dy, dp);
                if (gap < 1.0E-6) return;
                double part = Math.min(gap, Math.min(Math.max(gap * (1 - Math.exp(-0.8)), 35), 50)) / gap;
                atYaw += dy * part;
                atPitch += dp * part;
            }

            @Override
            public float yaw() {
                return (float) atYaw;
            }

            @Override
            public float pitch() {
                return (float) atPitch;
            }
        };
    }

    private static double wrap(double d) {
        double w = d % 360;
        return w >= 180 ? w - 360 : w < -180 ? w + 360 : w;
    }

    /** A player off the ground: where, how fast, and where he was a tick ago. */
    static final class Player {
        final VoidWorld world;
        double x, y, z, vx, vy, vz;
        double[] before;
        boolean ownJump, wings;
        double fallen;
        /** Ticks from the start in which Block Clutch says it is saving him. */
        int clutchFor;
        List<double[]> enemies = List.of();

        /** On the first tick in the air, {@code up} above the platform. */
        Player(VoidWorld world, double x, double up, double z, double vx, double vy, double vz) {
            this.world = world;
            this.x = x;
            this.y = TOP + up;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            before = new double[]{x - vx, y - vy, z - vz};
        }

        BridgeMath.Body body(double push) {
            return new BridgeMath.Body(x, y, z, vx, vy, vz, GRAVITY, 0.3, 1.8, EYE, fallen, false,
                    BridgeMath.GROUND_DRAG, 0, push);
        }

        /** One tick of the game; false once the player is on the ground. */
        boolean move(double push) {
            BridgeMath.Flight f = BridgeMath.fly(body(push), VoidFall.world(world, KILL), List.of(), 1);
            before = new double[]{x, y, z};
            double[] to = f.at(1);
            vx = left(vx, to[0] - x) * BridgeMath.AIR_DRAG;
            vz = left(vz + push, to[2] - z) * BridgeMath.AIR_DRAG;
            fallen += Math.max(0, y - to[1]);
            vy = (left(vy, to[1] - y) - GRAVITY) * BridgeMath.DRAG;
            x = to[0];
            y = to[1];
            z = to[2];
            return f.touch() < 0;
        }

        /** The speed that is left of a move that got this far: what stops it takes all of it. */
        private static double left(double speed, double moved) {
            return Math.abs(speed - moved) > 1.0E-9 ? 0 : speed;
        }

        VoidPearlPlanner planner(Camera view, VoidFall.Result fall, int delay) {
            Setup s = new Setup(fall.path(), before, EYE, GRAVITY, fall.ticks(), 300.5, 0.5, enemies, 40);
            return new VoidPearlPlanner(s, view::ticks, world, world, world, KILL, delay);
        }
    }

    /**
     * How a fall went.
     *
     * @param start   the tick the first throw started on (-1: none)
     * @param thrown  the tick of the click (-1: none)
     * @param planned the throw chosen at the start of the last one
     * @param pearl   the pearl's flight as the server has it
     * @param stands  whether the player ends up standing
     * @param restY   the height he stands at
     * @param restZ   where he stands
     */
    record Run(int start, int thrown, Landing planned, PearlPhysics.Flight pearl, boolean stands, double restY,
               double restZ) {
    }

    /** Plays a fall for up to {@code maxTicks}; the player has {@code keys} held until a throw takes them. */
    static Run play(Player p, Keys keys, Camera view, int maxTicks) {
        VoidSave save = new VoidSave();
        int start = -1;
        Landing planned = null;
        boolean aiming = false;
        for (int tick = 0; tick < maxTicks && p.y > KILL; tick++) {
            double push = aiming ? 0 : keys.push(tick, p);
            VoidSave.Aim aim = null;
            if (aiming) {
                VoidFall.Result fall = FallWatch.underWay(p.body(0), p.body(keys.push(tick, p)), p.world, KILL,
                        MAX_TICKS, DEADLY);
                if (fall != null) aim = save.aim(p.planner(view, fall, 0), view.yaw(), view.pitch(), BUDGET);
                if (fall == null || aim.at() == null && !aim.click() && save.hopeless()) { // given up, the keys are his
                    aiming = false;
                    save.clear();
                    aim = null;
                    push = keys.push(tick, p);
                }
            } else {
                FallWatch.Call c = FallWatch.judge(new FallWatch.Look(p.body(0), p.body(push), p.world, KILL, MAX_TICKS,
                        DEADLY, SPRINT, VoidRules.inOwnJump(p.ownJump, p.y, TOP), p.wings, true, false, false,
                        tick < p.clutchFor, 2, BUDGET), (f, delay) -> p.planner(view, f, delay), save, now -> false);
                if (c.act() == DeferRules.Act.THROW) {
                    aiming = true;
                    if (start < 0) start = tick;
                    planned = c.plan();
                    push = 0;
                    aim = save.aim(c.now(), view.yaw(), view.pitch(), BUDGET);
                }
            }
            if (aim != null && aim.click()) return thrown(p, start, tick, planned, view.yaw(), view.pitch());
            if (aim != null && aim.at() != null) view.toward(aim.at());
            if (!p.move(push)) return new Run(start, -1, planned, null, true, p.y, p.z);
        }
        return new Run(start, -1, planned, null, false, p.y, p.z);
    }

    /** The server's side: the pearl from the player's place with his last move, then him where it puts him. */
    private static Run thrown(Player p, int start, int tick, Landing planned, float yaw, float pitch) {
        double[] v = PearlPhysics.launch(yaw, pitch, 0.5, -0.5, p.x - p.before[0], p.y - p.before[1],
                p.z - p.before[2], false);
        PearlPhysics.Flight f = PearlPhysics.fly(p.x, p.y + EYE - 0.1, p.z, v, 80, p.world, false);
        boolean alive = true;
        for (int i = 0; i < f.ticks(); i++) {
            if (p.move(0)) continue;
            alive = p.fallen < DEADLY; // down before the pearl is: it fetches him from there
            break;
        }
        boolean inTime = f.landed() && alive && p.y > KILL;
        p.x = f.landX();
        p.y = f.landY();
        p.z = f.landZ();
        BridgeMath.Flight rest = BridgeMath.fly(p.body(0), VoidFall.world(p.world, KILL), List.of(), 60);
        double[] at = rest.at(rest.lands() ? rest.land() : 0);
        return new Run(start, tick, planned, f, inTime && rest.lands(), at[1], at[2]);
    }
}
