package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Pure: a server sample of a knock-up placed on the hit's prior path. Samples of a player come every second tick with
 * one or two moves in them, so the path, not a difference of two samples, gives the velocity.
 */
class PredictorAnchorTest {
    static final FlightModel.Floor FLAT = FlightModelTest.FLAT;
    static final Vec3 PRE_HIT = new Vec3(0, 0, 0);
    /** A sprint hit's lift: hurt and extra knockback together. */
    static final Vec3 PRIOR = new Vec3(0, 0.4, 0.42);

    private static FlightModel.State path(int moves) {
        return FlightModel.advance(new FlightModel.State(0, 0, 0, PRIOR.x, PRIOR.y, PRIOR.z, true), moves, FLAT);
    }

    @Test
    void findsTheSampleOnThePathWhateverItsArrivalSays() {
        FlightModel.State truth = path(3);
        Vec3 sample = new Vec3(truth.x(), truth.y(), truth.z());
        for (int expected = 1; expected <= 5; expected++) { // arrival jitter: the clock says one or two off
            Predictor.Anchor a = Predictor.anchor(PRE_HIT, PRIOR, sample, expected, FLAT);
            assertNotNull(a, "expected age " + expected);
            assertEquals(3, a.age(), "expected age " + expected);
            assertEquals(truth.vy(), a.at().vy(), 1e-9);
            assertEquals(truth.vz(), a.at().vz(), 1e-9);
        }
    }

    @Test
    void carriesOnAlongThePath() {
        // from the sample at 3 moves to 7: exactly where the flight is then, unlike a velocity measured over two samples
        FlightModel.State truth = path(7);
        FlightModel.State s3 = path(3);
        Predictor.Anchor a = Predictor.anchor(PRE_HIT, PRIOR, new Vec3(s3.x(), s3.y(), s3.z()), 3, FLAT);
        FlightModel.State end = FlightModel.advance(a.at(), 7 - a.age(), FLAT);
        assertEquals(truth.y(), end.y(), 1e-9);
        assertEquals(truth.z(), end.z(), 1e-9);
        // what the samples alone give: two moves (3 → 5) arriving one client tick apart read as one move's velocity
        FlightModel.State s5 = path(5);
        double measuredVy = s5.y() - s3.y();
        FlightModel.State naive = FlightModel.advance(new FlightModel.State(s5.x(), s5.y(), s5.z(), 0,
                (measuredVy - FlightModel.GRAVITY) * FlightModel.AIR_DRAG_Y, 0, false), 2, FLAT);
        assertEquals(true, Math.abs(naive.y() - truth.y()) > 0.1, "the naive extrapolation is off by " + (naive.y() - truth.y()));
    }

    @Test
    void keepsASmallDriftAsAnOffset() {
        // the victim steered a little in the air: the sample is near the path, and the prediction starts from the sample
        FlightModel.State s4 = path(4);
        Vec3 sample = new Vec3(s4.x() + 0.2, s4.y(), s4.z() - 0.1);
        Predictor.Anchor a = Predictor.anchor(PRE_HIT, PRIOR, sample, 4, FLAT);
        assertNotNull(a);
        assertEquals(sample.x, a.at().x(), 1e-9);
        assertEquals(s4.vz(), a.at().vz(), 1e-9);
    }

    @Test
    void refusesASampleOffThePath() {
        // a different flight altogether (a jump, a knockback the prior didn't foresee): the measured velocity is used
        FlightModel.State s4 = path(4);
        assertNull(Predictor.anchor(PRE_HIT, PRIOR, new Vec3(s4.x(), s4.y() + 0.6, s4.z() + 0.5), 4, FLAT));
        // and one far from the expected age isn't matched to a point it merely passes near
        FlightModel.State s10 = path(10);
        assertNull(Predictor.anchor(PRE_HIT, PRIOR, new Vec3(s10.x(), s10.y(), s10.z()), 3, FLAT));
    }

    @Test
    void forgivesTheStepsWalkedBeforeTheKnock() {
        // a strafe moved the victim 0.6 blocks sideways from the last ground sample before the knock landed: the path
        // from that sample misses the flight by more than the tolerance, but its velocity is still the flight's
        Vec3 walked = new Vec3(-0.6, 0, 0);
        FlightModel.State s4 = path(4);
        Vec3 sample = new Vec3(s4.x() + walked.x, s4.y(), s4.z());
        assertNull(Predictor.anchor(PRE_HIT, PRIOR, sample, 4, FLAT));
        Predictor.Anchor a = Predictor.anchor(PRE_HIT, PRIOR, sample, 4, FLAT, 0.56);
        assertNotNull(a);
        assertEquals(4, a.age());
        assertEquals(sample.x, a.at().x(), 1e-9);
        assertEquals(s4.vy(), a.at().vy(), 1e-9);
        // a rise the path doesn't show is a different flight however far they walked
        assertNull(Predictor.anchor(PRE_HIT, PRIOR, new Vec3(sample.x, sample.y + 0.6, sample.z), 4, FLAT, 0.56));
    }
}
