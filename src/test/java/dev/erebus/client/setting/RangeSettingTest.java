package dev.erebus.client.setting;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The two-ended slider, the single value a config written before it still holds, and the paths the sliders use. */
class RangeSettingTest {
    /** A turn speed like the converted camera modules: a gentle floor, a fast top end, and the old single form. */
    private static RangeSetting speed() {
        return new RangeSetting("Turn speed", "", 25, 900, 5, 3000, 5).legacyNumber();
    }

    @Test
    void aRangeLoadsItsTwoEnds() {
        RangeSetting s = speed();
        JsonArray a = new JsonArray();
        a.add(200);
        a.add(1800);
        s.fromJson(a);
        assertEquals(200, s.low(), 1e-9);
        assertEquals(1800, s.high(), 1e-9);
    }

    @Test
    void aSingleSavedValueBecomesTheTopSpeedWithTheGentleFloor() {
        RangeSetting s = speed();
        s.fromJson(new JsonPrimitive(1200));
        assertEquals(25, s.low(), 1e-9);
        assertEquals(1200, s.high(), 1e-9);
    }

    @Test
    void aSavedValueBelowTheFloorBecomesBothEnds() {
        RangeSetting s = speed();
        s.fromJson(new JsonPrimitive(10));
        assertEquals(10, s.low(), 1e-9);
        assertEquals(10, s.high(), 1e-9);
    }

    /** A delay that used to be one number keeps that exact number as both ends. */
    @Test
    void aLegacyExactValueBecomesBothEnds() {
        RangeSetting s = new RangeSetting("Swap back after", "", 2, 4, 1, 10, 1).legacyExact();
        s.fromJson(new JsonPrimitive(5));
        assertEquals(5, s.low(), 1e-9);
        assertEquals(5, s.high(), 1e-9);
    }

    /** The old default was not a choice: it takes the whole new range, or a saved client would never see one. */
    @Test
    void theOldDefaultSingleValueTakesTheNewRange() {
        RangeSetting s = new RangeSetting("Swap back after", "", 2, 4, 1, 10, 1).legacyExact();
        s.fromJson(new JsonPrimitive(2));
        assertEquals(2, s.low(), 1e-9);
        assertEquals(4, s.high(), 1e-9);
    }

    /** Auto Stun Slam's Mace gap: one number that started at 0, then 0 to 1, then 1 to 2. No old default may stay. */
    @Test
    void everyOldDefaultTakesTheNewRangeWhenItsLowEndMoved() {
        RangeSetting s = new RangeSetting("Mace gap", "", 1, 2, 0, 4, 1).legacyExact(0).formerDefault(4, 0, 1);
        s.fromSaved(new JsonPrimitive(0), 3);
        assertEquals(new RangeSetting.Range(1, 2), s.get());
        s.fromSaved(new JsonPrimitive(1), 3); // picked by hand: stays
        assertEquals(new RangeSetting.Range(1, 1), s.get());
        com.google.gson.JsonArray was = new com.google.gson.JsonArray();
        was.add(0);
        was.add(1);
        s.fromSaved(was, 3);
        assertEquals(new RangeSetting.Range(1, 2), s.get());
        s.fromSaved(was, 4); // picked after the change: stays
        assertEquals(new RangeSetting.Range(0, 1), s.get());
    }

    /** A range that never had a single form keeps ignoring a bare number, exactly as it did before. */
    @Test
    void aRangeThatNeverHadOneValueIgnoresASingleValue() {
        RangeSetting s = new RangeSetting("Turn speed", "", 25, 900, 5, 3000, 5);
        s.fromJson(new JsonPrimitive(1200));
        assertEquals(25, s.low(), 1e-9);
        assertEquals(900, s.high(), 1e-9);
    }

    @Test
    void theRatioSliderPutsTheMiddleAtTheGeometricMean() {
        RangeSetting s = speed().logScale();
        s.setLowFraction(0.5);
        assertEquals(120, s.low(), 1e-9); // 5 · √(3000/5) = 122.5, snapped to the 5 °/s step
        assertEquals(900, s.high(), 1e-9);
    }

    @Test
    void theOldMinAndMaxSlidersLoadAsTheTwoEnds() {
        RangeSetting s = speed().legacy("min_speed", "max_speed");
        JsonObject o = new JsonObject();
        o.addProperty("min_speed", 200);
        o.addProperty("max_speed", 1800);
        s.fromLegacy(o);
        assertEquals(200, s.low(), 1e-9);
        assertEquals(1800, s.high(), 1e-9);
    }

    @Test
    void theLowEndCannotBeDraggedPastTheHighOne() {
        RangeSetting s = speed();
        s.setLowFraction(1);
        assertEquals(s.high(), s.low(), 1e-9);
    }

    @Test
    void theHighEndCannotBeDraggedPastTheLowOne() {
        RangeSetting s = speed();
        s.setHighFraction(0);
        assertEquals(s.low(), s.high(), 1e-9);
    }

    @Test
    void aLoadedValueSnapsToTheStep() {
        RangeSetting s = speed();
        s.fromJson(new JsonPrimitive(1203));
        assertEquals(1205, s.high(), 1e-9);
    }

    @Test
    void aSavedFormerDefaultLoadsAsTheNewOne() {
        RangeSetting s = new RangeSetting("Gap", "", 0, 50, 0, 600, 5).formerDefault(1, 60, 140);
        com.google.gson.JsonArray a = new com.google.gson.JsonArray();
        a.add(60);
        a.add(140);
        s.fromSaved(a, 0);
        assertEquals(0, s.low(), 1e-9);
        assertEquals(50, s.high(), 1e-9);
        // anything else was picked, and stays
        com.google.gson.JsonArray b = new com.google.gson.JsonArray();
        b.add(60);
        b.add(145);
        s.fromSaved(b, 0);
        assertEquals(60, s.low(), 1e-9);
        assertEquals(145, s.high(), 1e-9);
    }
}
