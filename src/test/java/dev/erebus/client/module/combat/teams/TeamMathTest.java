package dev.erebus.client.module.combat.teams;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static dev.erebus.client.module.combat.teams.TeamMath.Reason;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TeamMathTest {
    private static final int RED = 0xB02E26;
    private static final int BLUE = 0x3C44AA;
    private static final String SILENCE_GOLD = "minecraft:silence/minecraft:gold";
    private static final String WARD_IRON = "minecraft:ward/minecraft:iron";

    private static Reason decide(Set<Integer> mine, Set<Integer> theirs, String myTrim, String theirTrim) {
        return TeamMath.decide(true, true, true, false, mine, theirs, myTrim, theirTrim);
    }

    @Test
    void sharedDyeOnAnyPieceIsATeammate() {
        assertEquals(Reason.LEATHER, decide(Set.of(RED), Set.of(BLUE, RED), null, null));
    }

    @Test
    void differentDyeIsNotEvenWithMatchingTrims() {
        // leather comes first: a matching trimmed set does not override a different dye
        assertEquals(Reason.NONE, decide(Set.of(RED), Set.of(BLUE), SILENCE_GOLD, SILENCE_GOLD));
    }

    @Test
    void trimsDecideWhenEitherWearsNoDyedLeather() {
        assertEquals(Reason.TRIMS, decide(Set.of(), Set.of(BLUE), SILENCE_GOLD, SILENCE_GOLD));
        assertEquals(Reason.TRIMS, decide(Set.of(), Set.of(), SILENCE_GOLD, SILENCE_GOLD));
        assertEquals(Reason.NONE, decide(Set.of(), Set.of(), SILENCE_GOLD, WARD_IRON));
        assertEquals(Reason.NONE, decide(Set.of(), Set.of(), null, null));
    }

    @Test
    void scoreboardTeamWinsAndEachRuleCanBeTurnedOff() {
        assertEquals(Reason.SCOREBOARD,
                TeamMath.decide(true, true, true, true, Set.of(RED), Set.of(BLUE), null, null));
        assertEquals(Reason.NONE,
                TeamMath.decide(false, true, true, true, Set.of(RED), Set.of(BLUE), null, null));
        assertEquals(Reason.NONE,
                TeamMath.decide(true, false, true, false, Set.of(RED), Set.of(RED), null, null));
        // with leather off, a dye mismatch no longer blocks the trim rule
        assertEquals(Reason.TRIMS,
                TeamMath.decide(true, false, true, false, Set.of(RED), Set.of(BLUE), WARD_IRON, WARD_IRON));
        assertEquals(Reason.NONE,
                TeamMath.decide(true, true, false, false, Set.of(), Set.of(), WARD_IRON, WARD_IRON));
    }

    @Test
    void trimSetNeedsAllFourPiecesTrimmedAlike() {
        assertEquals(WARD_IRON, TeamMath.trimSet(List.of(WARD_IRON, WARD_IRON, WARD_IRON, WARD_IRON)));
        assertNull(TeamMath.trimSet(Arrays.asList(WARD_IRON, WARD_IRON, WARD_IRON, null)));
        assertNull(TeamMath.trimSet(List.of(WARD_IRON, WARD_IRON, SILENCE_GOLD, WARD_IRON)));
        assertNull(TeamMath.trimSet(List.of(WARD_IRON, WARD_IRON, WARD_IRON)));
    }
}
