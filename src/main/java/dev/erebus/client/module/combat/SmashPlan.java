package dev.erebus.client.module.combat;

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
}
