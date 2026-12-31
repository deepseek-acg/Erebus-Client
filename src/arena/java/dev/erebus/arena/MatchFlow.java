package dev.erebus.arena;

/**
 * Where a run of matches stands, one server tick at a time: wait until both are there and alive, reset, count down,
 * fight, and over again. It only says what is due; {@link ArenaServer} does it.
 */
public final class MatchFlow {
    /** Ticks from the reset to the start: long enough for the new ground to reach both clients. */
    static final int COUNTDOWN = 60;
    /** Matches in a row that may break off before the run is given up. */
    static final int VOIDS = 3;
    /** Ticks a player who left may stay away. */
    static final int AWAY = 600;

    /** What the server has to do this tick. */
    public enum Event {
        NONE,
        /** Put the ground, the players and their kits in place. */
        RESET,
        /** Let them fight. */
        START,
        FIRST_WINS, SECOND_WINS, BOTH_DEAD, TIME,
        /** Somebody left: this match counts for nobody and is played again. */
        VOID,
        /** Nothing to be won by going on. */
        GIVE_UP
    }

    private enum Phase { WAITING, COUNTDOWN, FIGHT }

    private final int limitTicks;
    private Phase phase = Phase.WAITING;
    private int left, fought, voids, away;

    public MatchFlow(int limitTicks) {
        this.limitTicks = limitTicks;
    }

    /** Ticks the current fight, or the last one, has gone on. */
    public int fightTicks() {
        return fought;
    }

    /**
     * One server tick.
     *
     * @param firstHere whether the first player is connected and has loaded the world
     * @param firstDead whether they are dead
     */
    public Event tick(boolean firstHere, boolean secondHere, boolean firstDead, boolean secondDead) {
        boolean here = firstHere && secondHere;
        boolean dead = firstDead || secondDead;
        switch (phase) {
            case WAITING -> {
                if (here && !dead) {
                    phase = Phase.COUNTDOWN;
                    left = COUNTDOWN;
                    away = 0;
                    return Event.RESET;
                }
                // only after a match broke off: the first join takes as long as the client takes to start
                if (!here && voids > 0 && ++away >= AWAY) return Event.GIVE_UP;
                return Event.NONE;
            }
            case COUNTDOWN -> {
                if (!here || dead) return broken();
                if (--left > 0) return Event.NONE;
                phase = Phase.FIGHT;
                fought = 0;
                return Event.START;
            }
            default -> {
                if (!here) return broken();
                fought++;
                if (dead) {
                    return over(firstDead && secondDead ? Event.BOTH_DEAD
                            : firstDead ? Event.SECOND_WINS : Event.FIRST_WINS);
                }
                return fought >= limitTicks ? over(Event.TIME) : Event.NONE;
            }
        }
    }

    private Event over(Event how) {
        phase = Phase.WAITING;
        voids = 0;
        return how;
    }

    private Event broken() {
        phase = Phase.WAITING;
        away = 0;
        return ++voids >= VOIDS ? Event.GIVE_UP : Event.VOID;
    }
}
