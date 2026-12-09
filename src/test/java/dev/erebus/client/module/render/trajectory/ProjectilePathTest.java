package dev.erebus.client.module.render.trajectory;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the launch and the tick-by-tick flight as the game runs them (1.21.11). */
class ProjectilePathTest {
    private static final ProjectilePath.World AIR = new ProjectilePath.World() {
        @Override
        public double hit(double fx, double fy, double fz, double tx, double ty, double tz) {
            return -1;
        }

        @Override
        public boolean water(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
            return false;
        }
    };

    private static final ProjectilePath.World WET = new ProjectilePath.World() {
        @Override
        public double hit(double fx, double fy, double fz, double tx, double ty, double tz) {
            return -1;
        }

        @Override
        public boolean water(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
            return true;
        }
    };

    @Test
    void launchFollowsTheView() {
        double[] ahead = ProjectilePath.launch(0, 0, 0, 3, 0, 0, 0, true);
        assertEquals(0, ahead[0], 1e-9);
        assertEquals(0, ahead[1], 1e-9);
        assertEquals(3, ahead[2], 1e-9, "yaw 0 looks at +Z");

        double[] up = ProjectilePath.launch(0, -90, 0, 3, 0, 0, 0, true);
        assertEquals(3, up[1], 1e-9, "pitch -90 looks straight up");

        double[] right = ProjectilePath.launch(90, 0, 0, 3, 0, 0, 0, true);
        assertEquals(-3, right[0], 1e-9, "yaw 90 looks at -X");
        assertEquals(0, right[2], 1e-9);
    }

    @Test
    void launchAddsTheThrowersMovement() {
        double[] air = ProjectilePath.launch(0, 0, 0, 1.5, 0.1, 0.2, -0.1, false);
        assertEquals(0.1, air[0], 1e-9);
        assertEquals(0.2, air[1], 1e-9, "airborne: the vertical movement is added");
        assertEquals(1.4, air[2], 1e-9);

        double[] ground = ProjectilePath.launch(0, 0, 0, 1.5, 0.1, 0.2, -0.1, true);
        assertEquals(0.1, ground[0], 1e-9);
        assertEquals(0, ground[1], 1e-9, "on the ground the vertical movement isn't added");
        assertEquals(1.4, ground[2], 1e-9);
    }

    @Test
    void pitchOffsetLetsAPotionGoStraightDown() {
        // a potion's -20° tilts only the vertical part: looking straight down still throws it straight down
        double[] v = ProjectilePath.launch(35, 90, -20, 0.5, 0, 0, 0, true);
        assertEquals(0, v[0], 1e-9);
        assertEquals(-0.5, v[1], 1e-9);
        assertEquals(0, v[2], 1e-9);
    }

    @Test
    void throwableFallsThenDragsThenMoves() {
        ProjectilePath.Flight flight = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 1.5}, 1,
                ProjectilePath.Kind.THROWABLE, AIR);
        double[] p = flight.path();
        assertEquals(0, p[3], 1e-12);
        assertEquals(-0.0297, p[4], 1e-9, "0.03 of fall, then 1% drag");
        assertEquals(1.485, p[5], 1e-9);
        assertEquals(1, flight.ticks());
        assertFalse(flight.landed());
    }

    @Test
    void arrowMovesThenDragsThenFalls() {
        ProjectilePath.Flight flight = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 1.5}, 2,
                ProjectilePath.Kind.ARROW, AIR);
        double[] p = flight.path();
        assertEquals(1.5, p[5], 1e-12, "the first move is at the full speed");
        assertEquals(0, p[4], 1e-12, "and does not fall yet");
        assertEquals(-0.05, p[7], 1e-12, "the fall comes after the move");
        assertEquals(2.985, p[8], 1e-12);
    }

    @Test
    void windChargeFliesStraightAtItsLaunchSpeed() {
        // AbstractWindCharge: inertia 1 in air and water, acceleration 0, no gravity
        for (ProjectilePath.World world : new ProjectilePath.World[]{AIR, WET}) {
            ProjectilePath.Flight flight = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 1.5}, 3,
                    ProjectilePath.Kind.WIND_CHARGE, world);
            double[] p = flight.path();
            assertEquals(1.5, p[5], 1e-12, "no drag");
            assertEquals(0, p[4], 1e-12, "no gravity");
            assertEquals(4.5, p[11], 1e-12, "water doesn't slow it either");
        }
    }

    @Test
    void potionsAndBottlesFallFasterThanPearls() {
        // ThrowableProjectile 0.03, AbstractThrownPotion 0.05, ThrownExperienceBottle 0.07: fall, then 1% drag
        double[] pearl = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 0}, 1, ProjectilePath.Kind.THROWABLE, AIR).path();
        double[] potion = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 0}, 1, ProjectilePath.Kind.POTION, AIR).path();
        double[] bottle = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 0}, 1, ProjectilePath.Kind.EXPERIENCE_BOTTLE, AIR).path();
        assertEquals(-0.0297, pearl[4], 1e-12);
        assertEquals(-0.0495, potion[4], 1e-12);
        assertEquals(-0.0693, bottle[4], 1e-12);
    }

    @Test
    void theWaterQueryIsTheProjectilesBox() {
        // Entity.updateFluidHeightAndDoFluidPushing reads the box, deflated by 0.001: an arrow's is 0.5 wide and tall
        double[][] asked = new double[1][];
        ProjectilePath.World record = new ProjectilePath.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz) {
                return -1;
            }

            @Override
            public boolean water(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
                asked[0] = new double[]{minX, minY, minZ, maxX, maxY, maxZ};
                return false;
            }
        };
        ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 1}, 1, ProjectilePath.Kind.ARROW, record);
        double[] b = asked[0];
        assertEquals(-0.249, b[0], 1e-12);
        assertEquals(0.001, b[1], 1e-12);
        assertEquals(0.751, b[2], 1e-12);
        assertEquals(0.249, b[3], 1e-12);
        assertEquals(0.499, b[4], 1e-12);
        assertEquals(1.249, b[5], 1e-12);
    }

    @Test
    void waterStartsSlowingAThrowableOnItsSecondTick() {
        ProjectilePath.Flight flight = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 1.5}, 2,
                ProjectilePath.Kind.THROWABLE, WET);
        double[] p = flight.path();
        assertEquals(1.485, p[5], 1e-9, "the first tick still drags as air");
        assertEquals(2.673, p[8], 1e-9, "the cached state is wet for the second tick (20% drag)");
    }

    @Test
    void waterSlowsAnArrowFromItsThirdMove() {
        // AbstractArrow.tick: the water inertia is applied to the stored speed, but the move uses the speed read at
        // the top of the tick, so the first wet tick still moves at the speed the air drag left
        ProjectilePath.Flight flight = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 1}, 3,
                ProjectilePath.Kind.ARROW, WET);
        double[] p = flight.path();
        assertEquals(1, p[5], 1e-12, "the first move is at full speed");
        assertEquals(1.99, p[8], 1e-9, "the second (first wet) tick moves at 99%");
        assertEquals(2.584, p[11], 1e-9, "the third moves at 60% of that");
    }

    @Test
    void arrowEnteringWaterKeepsItsSpeedForThatMove() {
        // water from z = 1 on: the first tick starts dry and ends wet, so it gets the air drag, not water
        ProjectilePath.World entering = new ProjectilePath.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz) {
                return -1;
            }

            @Override
            public boolean water(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
                return (minZ + maxZ) / 2 >= 1;
            }
        };
        ProjectilePath.Flight flight = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 1}, 3,
                ProjectilePath.Kind.ARROW, entering);
        double[] p = flight.path();
        assertEquals(1, p[5], 1e-12, "no water drag on the move that enters the water");
        assertEquals(1.99, p[8], 1e-9, "the air drag of the entering tick, then a wet tick");
        assertEquals(2.584, p[11], 1e-9, "whose 60% shows in the move after it");
    }

    @Test
    void theWaterStateIsTheOneFromThePreviousTick() {
        // the first tick ends in water, so the next (leaving) tick still drags as water and gets no air drag
        ProjectilePath.World leaving = new ProjectilePath.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz) {
                return -1;
            }

            @Override
            public boolean water(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
                return (minZ + maxZ) / 2 < 1.2;
            }
        };
        ProjectilePath.Flight flight = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 0.8}, 3,
                ProjectilePath.Kind.ARROW, leaving);
        double[] p = flight.path();
        assertEquals(0.8, p[5], 1e-12, "the first move is dry, then 1% drag");
        assertEquals(1.592, p[8], 1e-9, "the leaving tick moves at 99%, then keeps 60% and gets no 1%");
        assertEquals(2.0672, p[11], 1e-9, "so the move after it is at 0.792 * 0.6");
    }

    @Test
    void tridentKeepsItsSpeedInWater() {
        ProjectilePath.Flight flight = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 1.5}, 3,
                ProjectilePath.Kind.TRIDENT, WET);
        double[] p = flight.path();
        assertEquals(1.5, p[5], 1e-12, "the first move is at full speed");
        assertEquals(2.985, p[8], 1e-9, "the first wet tick still moves at the air-dragged speed");
        assertEquals(1.5 * 0.99 * 0.99, p[11] - p[8], 1e-9, "a trident keeps 99% in water");
    }

    @Test
    void stopsWhereTheWorldSays() {
        ProjectilePath.World half = new ProjectilePath.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz) {
                return tz > 1 ? 0.5 : -1;
            }

            @Override
            public boolean water(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
                return false;
            }
        };
        ProjectilePath.Flight flight = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 1}, 5,
                ProjectilePath.Kind.WIND_CHARGE, half);
        assertEquals(2, flight.ticks());
        assertTrue(flight.landed());
        double[] p = flight.path();
        assertEquals(9, p.length, "start, the first tick and the impact");
        assertEquals(0, p[6], 1e-12);
        assertEquals(0, p[7], 1e-12);
        assertEquals(1.5, p[8], 1e-9, "half of the second move");
    }

    @Test
    void aMultishotCrossbowFansItsArrowsTenDegreesApart() {
        assertEquals(1, ProjectilePath.fanAngles(1).length, "one arrow has no fan");
        assertEquals(0, ProjectilePath.fanAngles(1)[0], 1e-9);

        float[] three = ProjectilePath.fanAngles(3);
        assertEquals(0, three[0], 1e-6, "the first arrow is the one on the crosshair");
        assertEquals(-10, three[1], 1e-6);
        assertEquals(10, three[2], 1e-6);

        float[] five = ProjectilePath.fanAngles(5);
        assertEquals(0, five[0], 1e-6);
        assertEquals(-10, five[1], 1e-6);
        assertEquals(10, five[2], 1e-6);
        assertEquals(-20, five[3], 1e-6);
        assertEquals(20, five[4], 1e-6);
    }

    @Test
    void aFanTurnsTheShotAcrossTheView() {
        double[] v = ProjectilePath.launch(0, 0, 0, 10, 3, 0, 0, 0, true);
        assertEquals(-3 * Math.sin(Math.toRadians(10)), v[0], 1e-9);
        assertEquals(0, v[1], 1e-9);
        assertEquals(3 * Math.cos(Math.toRadians(10)), v[2], 1e-9);

        double[] straight = ProjectilePath.launch(0, 0, 0, 0, 3, 0, 0, 0, true);
        assertEquals(0, straight[0], 1e-9, "no fan leaves the shot on the crosshair");
        assertEquals(3, straight[2], 1e-9);
    }

    @Test
    void aFanStillSpreadsLookingStraightUp() {
        // the axis is the view's own (pitch + 90°) direction, so a fan turns a vertical shot sideways too
        double[] v = ProjectilePath.launch(0, -90, 0, 10, 3, 0, 0, 0, true);
        assertEquals(-3 * Math.sin(Math.toRadians(10)), v[0], 1e-9);
        assertEquals(3 * Math.cos(Math.toRadians(10)), v[1], 1e-9);
        assertEquals(0, v[2], 1e-9);
    }

    @Test
    void aProjectileAlreadyInWaterDragsAsWaterAtOnce() {
        ProjectilePath.Flight flight = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 1.5}, 1,
                ProjectilePath.Kind.THROWABLE, true, AIR);
        double[] p = flight.path();
        assertEquals(0, p[3], 1e-12);
        assertEquals(-0.024, p[4], 1e-9, "0.03 of fall, then 20% water drag");
        assertEquals(1.2, p[5], 1e-9);
    }

    @Test
    void aClearFlightRunsItsWholeLength() {
        ProjectilePath.Flight flight = ProjectilePath.fly(0, 0, 0, new double[]{0, 0, 1}, 5,
                ProjectilePath.Kind.THROWABLE, AIR);
        assertEquals(5, flight.ticks());
        assertFalse(flight.landed());
        assertEquals(18, flight.path().length);
    }
}
