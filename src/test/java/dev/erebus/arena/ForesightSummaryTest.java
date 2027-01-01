package dev.erebus.arena;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: how well the picture's numbers matched the blasts that really came. */
class ForesightSummaryTest {
    /** Their crystal on us, worth 10, expected at 12 five ticks before. */
    private static final BlastCheck GOOD = check(false, true, false, true, false, 40, 10, 10, 12);

    private static BlastCheck check(boolean anchor, boolean onMe, boolean own, boolean fresh, boolean deadly,
                                    float ourRaw, float lost, float full, float best5) {
        return new BlastCheck(1, anchor, onMe, own, fresh, deadly, 40, ourRaw, lost, full, 12, best5, 12, best5,
                "CRYSTAL", 3, 0);
    }

    private static BlastCheck expected(float best5) {
        return check(false, true, false, true, false, 40, 10, 10, best5);
    }

    private static BlastCheck worth(float full) {
        return check(false, true, false, true, false, 40, full, full, 12);
    }

    private static BlastCheck ourRaw(float ours) {
        return check(false, true, false, true, false, ours, 10, 10, 12);
    }

    private static BlastCheck took(boolean fresh, boolean deadly, float lost) {
        return check(false, true, false, fresh, deadly, 40, lost, 10, 12);
    }

    private static ForesightSummary of(BlastCheck... rows) {
        return ForesightSummary.of(List.of(rows));
    }

    @Test
    void aRowSurvivesJson() {
        assertEquals(GOOD, BlastCheck.fromJson(GOOD.toJson()));
    }

    @Test
    void sameMomentCountsWithinOneHalfHeart() {
        ForesightSummary s = of(ourRaw(40.9f), ourRaw(41.1f), ourRaw(38.9f));
        assertEquals(new ForesightSummary.Share(1, 3), s.sameMoment(false));
    }

    @Test
    void aBlastThatOnlyScratchesProvesNothing() {
        BlastCheck shaded = shaded(1);
        assertEquals(new ForesightSummary.Share(0, 1), of(shaded, ourRaw(20)).sameMoment(false));
        BlastCheck weThoughtItWasOpen = shaded(40);
        assertEquals(new ForesightSummary.Share(0, 1), of(weThoughtItWasOpen).sameMoment(false));
    }

    private static BlastCheck shaded(float ourRaw) {
        return new BlastCheck(1, false, true, false, true, false, 1, ourRaw, 0.06f, 0.06f, 12, 12, 12, 12, "", 9, 0);
    }

    @Test
    void armorIsOnlyCheckedOnWholeHitsThatLeftThemAlive() {
        ForesightSummary s = of(took(true, false, 10.5f), took(true, false, 7), took(false, false, 2),
                took(true, true, 2));
        assertEquals(new ForesightSummary.Share(1, 2), s.armor());
    }

    @Test
    void foreseenMeansNoWorseThanExpected() {
        ForesightSummary s = of(expected(9.1f), expected(8.9f), expected(30));
        assertEquals(new ForesightSummary.Share(2, 3), s.foreseen(5, false));
    }

    @Test
    void aBlastInsideHurtTimeStillCounts() {
        assertEquals(1, of(took(false, false, 2)).foreseen(5, false).of());
    }

    @Test
    void smallBlastsAreLeftOut() {
        assertEquals(0, of(worth(3.9f)).foreseen(5, false).of());
        assertEquals(1, of(worth(4)).foreseen(5, false).of());
    }

    @Test
    void onlyTheirBlastsOnUsCountAsForeseen() {
        BlastCheck own = check(false, true, true, true, false, 40, 10, 10, 12);
        BlastCheck onThem = check(false, false, false, true, false, 40, 10, 10, 12);
        assertEquals(0, of(own, onThem).foreseen(5, false).of());
    }

    @Test
    void noPictureThatFarBackIsLeftOut() {
        assertEquals(0, of(expected(-1)).foreseen(5, false).of());
        assertEquals(1, of(expected(-1)).foreseen(1, false).of());
    }

    @Test
    void crystalsAndAnchorsAreListedApart() {
        BlastCheck anchor = check(true, true, false, true, false, 40, 10, 10, 2);
        ForesightSummary s = of(GOOD, anchor, anchor);
        assertEquals(new ForesightSummary.Share(1, 1), s.foreseen(5, false));
        assertEquals(new ForesightSummary.Share(0, 2), s.foreseen(5, true));
    }

    @Test
    void theMiddleOfExpectedAgainstReal() {
        assertEquals(1.2, of(expected(8), expected(12), expected(30)).expectedAgainstReal(), 1e-6);
    }

    @Test
    void aCutOffLineIsSkipped() {
        List<String> lines = new ArrayList<>(List.of(GOOD.toJson(), GOOD.toJson().substring(0, 20)));
        lines.add(new PictureCost(1, 100, 0.5, 3, 2.5, 0, 2).toJson());
        lines.add(new PictureCost(2, 300, 0.9, 2, 7.5, 1, 0).toJson());
        String report = ForesightSummary.report(lines);
        assertTrue(report.contains("1 crystal"), report);
        assertTrue(report.contains("0.80 ms a tick"), report); // weighted by ticks
        assertTrue(report.contains("worst 3.0 ms"), report);
        assertTrue(report.contains("Work: worst 7.5 ms, over 5 ms in 1 of 400 ticks"), report);
        assertTrue(report.contains("1 line could not be read"), report);
    }
}
