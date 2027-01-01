package dev.erebus.client.module.combat;

import dev.erebus.client.module.combat.crystal.FlightModel;

/** What a smash is for when crystals come after it, as plain rules. */
final class SmashPlan {
    private SmashPlan() {
    }

    /**
     * What a smash of {@code raw} damage does through armor: {@code CombatRules.getDamageAfterAbsorb}, with Breach
     * taking 15 points a level off the share the armor stops, then {@code getDamageAfterMagicAbsorb}.
     */
    static double dealt(double raw, float armor, float toughness, int protection, int breach) {
        double points = Math.max(armor * 0.2, Math.min(20, armor - raw / (2 + toughness / 4)));
        double stopped = Math.max(0, Math.min(1, points / 25 - 0.15 * breach));
        return raw * (1 - stopped) * (1 - Math.max(0, Math.min(20, protection)) / 25.0);
    }

    /**
     * Whether a smash goes out sprinting rather than as a crit. Crystals do little to someone on the ground, and a
     * plain hit lifts someone in netherite for six ticks: they stand again before their hurt time is over. A sprint
     * hit throws them up for twelve, so the next crystal finds them in the air. A crit is worth more only when it
     * alone takes the {@code health} they have left.
     *
     * @param follows whether crystals will follow the smash at all
     */
    static boolean keepsSprint(boolean follows, double plain, double crit, float armor, float toughness, int protection,
                               int breach, double health) {
        if (!follows) return false;
        return dealt(plain, armor, toughness, protection, breach) >= health
                || dealt(crit, armor, toughness, protection, breach) < health;
    }

    /**
     * Whether the chestplate stays on after a smash that landed: in crystal PvP the crystals come next, and an elytra
     * is no armor for them. Wind Burst throws you up, which the wings are for.
     *
     * @param chestplate whether a real chestplate is what came on for the wings
     */
    static boolean keepsChestplate(boolean cpvp, boolean chestplate, int windBurst) {
        return cpvp && chestplate && windBurst <= 0;
    }

    /** What comes after a dive's smash: see what it does to them, hit them up, or leave them be. */
    enum After { WAIT, HIT, LEAVE }

    /** Ticks after a smash in which the next hit still belongs to it. */
    static final int FOLLOW_TICKS = 40;

    /**
     * What to do about someone a dive smashed, {@code since} ticks ago. A crystal does little to someone on the
     * ground, so one who isn't in the air when they can be hurt again needs a hit that lifts them first.
     *
     * @param answer    ticks within which the server shows that the smash landed
     * @param hurt      it did
     * @param hurtAgain something has hurt them since: the crystal came after all
     * @param lifting   the smash is carrying them up, or may still turn out to
     * @param staysUp   it keeps them up long enough for a crystal ({@link FlightModel#staysUp}), as far as is known
     * @param due       a crystal is on its way to them
     */
    static After after(int since, int answer, boolean hurt, boolean hurtAgain, boolean lifting, boolean staysUp,
                       boolean due) {
        if (hurtAgain || since > FOLLOW_TICKS) return After.LEAVE;
        if (!hurt) return since > answer ? After.LEAVE : After.WAIT;
        if (lifting ? staysUp : due) return After.WAIT;
        return After.HIT;
    }
}
