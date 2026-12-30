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
 * @param targetCreative rate immune targets as mortal
 * @param holeMinDamage  Hole min damage: the search floor against a target in a 1×1 hole, when lower than minDamage
 * @param maxFriendDamage Max friend damage, or negative with Protect friends off
 * @param keepLoot       ticks after a death its items are kept from blasts, or 0 with Protect loot off
 */
public record Rules(float minDamage, float maxSelfDamage, boolean antiSuicide, float safetyMargin, boolean lethalOverride,
                    float switchGain, double maxTurn, boolean breakAny, boolean waitOutHurt, int reactLow,
                    double turnMaxSpeed, double turnMinSpeed, boolean targetCreative,
                    float holeMinDamage, float maxFriendDamage, int keepLoot) {
}
