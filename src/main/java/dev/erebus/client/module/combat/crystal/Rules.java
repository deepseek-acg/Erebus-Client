package dev.erebus.client.module.combat.crystal;

/**
 * Settings snapshot, built by the module every tick.
 *
 * @param minDamage      Min damage: the search floor (the keep floor is 2/3 of it, 1/2 in a lift)
 * @param maxSelfDamage  Max self damage
 * @param antiSuicide    refuse what could kill us (with safetyMargin)
 * @param lethalOverride a lethal blast passes under Min damage
 * @param switchGain     Switch if better by (the module's switch rule)
 * @param maxTurn        degrees: candidates further away are culled (not the current spot)
 * @param breakAny       Break = Any (otherwise only owned crystals are STANDING candidates)
 * @param waitOutHurt    hold breaks for the hurt window (design §2.5)
 * @param reactLow       Break reaction's low end, ticks
 * @param turnMaxSpeed   Turn speed high, °/s
 * @param turnMinSpeed   Turn speed low, °/s
 * @param pull           Pull as a fraction 0..1 (a value above 1 is read as a percentage)
 * @param targetCreative rate immune targets as mortal
 * @param holeMinDamage  Hole min damage: the search floor against a target in a 1×1 hole, when lower than minDamage
 */
public record Rules(float minDamage, float maxSelfDamage, boolean antiSuicide, float safetyMargin, boolean lethalOverride,
                    float switchGain, double maxTurn, boolean breakAny, boolean waitOutHurt, int reactLow,
                    double turnMaxSpeed, double turnMinSpeed, double pull, boolean targetCreative,
                    float holeMinDamage) {
}
