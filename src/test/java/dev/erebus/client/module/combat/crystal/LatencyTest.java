package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: latency smoothing, timeouts and the server clock. */
class LatencyTest {
    @Test
    void seedFromPing() {
        Latency l = new Latency();
        l.seedPing(100);
        assertEquals(3, l.answer(), 1e-9);
        assertEquals(2.5, l.rtt(), 1e-9);
        // 2 samples are not enough to replace the seed, even if the seed is re-read every tick
        l.sample(6);
        l.sample(6);
        l.seedPing(100);
        assertEquals(3, l.answer(), 1e-9);
        l.sample(6);
        assertEquals(6, l.answer(), 1e-9);
    }

    @Test
    void convergesToConstantStream() {
        Latency l = new Latency();
        l.seedPing(0);
        for (int i = 0; i < 60; i++) l.sample(4);
        assertEquals(4, l.answer(), 0.01);
        assertEquals(0, l.dev(), 0.01);
        assertEquals(6, l.timeout()); // ceil(4 + 0) + 2
    }

    @Test
    void livePingOnlyStretchesTheTimeout() {
        Latency l = new Latency();
        l.seedPing(0);
        for (int i = 0; i < 60; i++) l.sample(1);
        assertEquals(1, l.answer(), 0.01);
        assertEquals(3, l.timeout());
        // the ping jumps to 100 ms (3 ticks): the timeout follows at once, not after many clicks
        l.seedPing(100);
        assertEquals(11, l.timeout()); // ceil(3 + 4*1.5) + 2
        // the clicks themselves were still answered in one tick, and that is what predictions are timed by
        assertEquals(1, l.answer(), 0.01);
        assertEquals(0, l.dev(), 0.01);
        assertEquals(0.5, l.rtt(), 0.01);
        assertEquals(0.25, l.up(), 0.01);
        // the ping comes back down: the timeout is the measured one again
        l.seedPing(0);
        assertEquals(3, l.timeout());
    }

    @Test
    void aPingAHairAboveTheSamplesDoesNotAddSpread() {
        Latency l = new Latency();
        for (int i = 0; i < 60; i++) l.sample(3);
        l.seedPing(101); // 3.02 ticks: its guessed spread of 1.5 would hold every click back a tick longer
        assertEquals(3, l.answer(), 0.01);
        assertEquals(0, l.dev(), 0.01);
    }

    @Test
    void theTimeoutIsNotFlooredBeforeAPingIsKnown() {
        Latency l = new Latency();
        for (int i = 0; i < 60; i++) l.sample(1);
        assertEquals(3, l.timeout());
    }

    @Test
    void ignoresSillySamples() {
        Latency l = new Latency();
        l.sample(0);
        l.sample(101);
        assertEquals(0, l.samples());
    }

    @Test
    void timeoutClamps() {
        Latency l = new Latency();
        l.seedPing(0); // answer 1, dev 0.5: ceil(3) + 2 = 5
        assertEquals(5, l.timeout());
        for (int i = 0; i < 50; i++) l.sample(1);
        assertEquals(3, l.timeout());
        for (int i = 0; i < 200; i++) l.sample(100);
        assertEquals(40, l.timeout());
        l.tpsFactor(3);
        assertEquals(120, l.timeout());
        l.tpsFactor(10);
        assertEquals(120, l.timeout());
        l.tpsFactor(0.5);
        assertEquals(40, l.timeout());
    }

    @Test
    void tpsFromTimePackets() {
        ServerClock c = new ServerClock();
        assertEquals(20, c.tps());
        assertFalse(c.silent(1000));
        for (int i = 0; i < 6; i++) c.onTimePacket(1000 + 20L * i, 100 + 20 * i);
        assertEquals(20, c.tps(), 1e-9);
        ServerClock slow = new ServerClock();
        for (int i = 0; i < 6; i++) slow.onTimePacket(20L * i, 80 * i); // 20 game ticks every 80 client ticks
        assertEquals(5, slow.tps(), 1e-9);
    }

    @Test
    void silence() {
        ServerClock c = new ServerClock();
        for (int i = 0; i < 3; i++) c.onTimePacket(20L * i, 20 * i);
        // last packet at 40, tps 20: silent after 50 ticks
        assertFalse(c.silent(90));
        assertTrue(c.silent(91));
        ServerClock slow = new ServerClock();
        for (int i = 0; i < 3; i++) slow.onTimePacket(20L * i, 80 * i);
        // tps 5: 1000/5 = 200 ticks
        assertFalse(slow.silent(160 + 200));
        assertTrue(slow.silent(160 + 201));
    }

    @Test
    void settling() {
        ServerClock c = new ServerClock();
        Latency l = new Latency();
        l.seedPing(100); // answer 3
        assertFalse(c.settling(10, l));
        c.onTeleport(10);
        assertTrue(c.settling(15, l));
        assertFalse(c.settling(16, l));
    }
}
