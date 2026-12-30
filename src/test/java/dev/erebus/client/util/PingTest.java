package dev.erebus.client.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PingTest {
    @Test
    void theFirstSampleIsTheEstimate() {
        Ping.Estimate e = new Ping.Estimate();
        e.sample(240);
        assertEquals(240, e.mean(), 1e-9);
        assertEquals(300, e.high(), 1e-9);
    }

    @Test
    void aSpikeCountsForAnEighth() {
        Ping.Estimate e = new Ping.Estimate();
        for (int i = 0; i < 20; i++) e.sample(100);
        e.sample(900);
        assertEquals(200, e.mean(), 1e-6);
    }

    @Test
    void aLastingChangeTakesOver() {
        Ping.Estimate e = new Ping.Estimate();
        for (int i = 0; i < 20; i++) e.sample(50);
        for (int i = 0; i < 25; i++) e.sample(250);
        assertTrue(e.mean() > 240, "mean " + e.mean());
    }

    @Test
    void impossibleSamplesAreIgnored() {
        Ping.Estimate e = new Ping.Estimate();
        e.sample(-5);
        e.sample(9000);
        assertEquals(0, e.samples());
    }

    @Test
    void timeAPacketIsHeldBackIsLeftOutOfTheWireEstimate() throws InterruptedException {
        Ping.sent(1);
        Thread.sleep(60); // held back, as FakeLag does
        Ping.left(1);
        Ping.acked(1);
        assertTrue(Ping.lowMs() >= 40, "from the click: " + Ping.lowMs());
        assertTrue(Ping.wireLowMs() < 30, "from the send: " + Ping.wireLowMs());
    }
}
