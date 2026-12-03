package dev.erebus.client.module.combat.crystal;
public record Rules(float minDamage, float maxSelfDamage, boolean antiSuicide, float safetyMargin, boolean lethalOverride,
                    float switchGain, double maxTurn, boolean breakAny, boolean waitOutHurt, int reactLow,
                    double turnMaxSpeed, double turnMinSpeed, double pull, boolean targetCreative) {}
