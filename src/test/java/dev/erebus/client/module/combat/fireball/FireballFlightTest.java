package dev.erebus.client.module.combat.fireball;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class FireballFlightTest {

    private static List<Vec3> velocities(FireballFlight.Model m, Vec3 start, int n) {
        List<Vec3> out = new ArrayList<>();
        Vec3 v = start;
        for (int i = 0; i < n; i++) {
            out.add(v);
            v = v.add(v.normalize().scale(m.accel())).scale(m.inertia());
        }
        return out;
    }

    @Test
    void forecastMatchesVanillaStep() {
        Vec3[] p = FireballFlight.forecast(Vec3.ZERO, new Vec3(1, 0, 0), FireballFlight.VANILLA, 2);
        assertEquals(3, p.length);
        assertEquals(0, p[0].x, 1e-9);
        assertEquals(1.045, p[1].x, 1e-9);
        assertEquals(1.045 + (1.045 + 0.1) * 0.95, p[2].x, 1e-9);
    }

    @Test
    void speedApproachesTerminal() {
        Vec3[] p = FireballFlight.forecast(Vec3.ZERO, new Vec3(1, 0, 0), FireballFlight.VANILLA, 200);
        assertEquals(1.9, p[200].x - p[199].x, 1e-3);
    }

    @Test
    void fitRecoversModel() {
        var m = new FireballFlight.Model(0.07, 0.92);
        var fit = FireballFlight.fit(velocities(m, new Vec3(0.5, 0.1, 0), 6));
        assertEquals(0.07, fit.accel(), 1e-6);
        assertEquals(0.92, fit.inertia(), 1e-6);
    }

    @Test
    void fitFallsBackOnFewSamples() {
        assertEquals(FireballFlight.VANILLA, FireballFlight.fit(List.of(new Vec3(1, 0, 0), new Vec3(1.2, 0, 0))));
        // A deflection mid-list: the fit lands far outside the valid range.
        var reversal = List.of(new Vec3(1, 0, 0), new Vec3(-0.5, 0, 0), new Vec3(2, 0, 0), new Vec3(-1, 0, 0));
        assertEquals(FireballFlight.VANILLA, FireballFlight.fit(reversal));
    }

    @Test
    void sweepFindsFirstContact() {
        Vec3[] path = new Vec3[8];
        for (int i = 0; i < path.length; i++) path[i] = new Vec3(i, 0, 0);
        double[] hit = FireballFlight.sweep(path, new AABB(4.6, -1, -1, 5.4, 1, 1));
        assertNotNull(hit);
        assertEquals(4, hit[0], 0);
        assertEquals(0.1, hit[1], 1e-9);
    }

    @Test
    void sweepMissesWhenBoxIsOffThePath() {
        Vec3[] path = {new Vec3(0, 0, 0), new Vec3(1, 0, 0), new Vec3(2, 0, 0)};
        assertNull(FireballFlight.sweep(path, new AABB(0, 3, 0, 1, 4, 1)));
    }
}
