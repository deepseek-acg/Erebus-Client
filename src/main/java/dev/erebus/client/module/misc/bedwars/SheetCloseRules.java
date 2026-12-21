package dev.erebus.client.module.misc.bedwars;

/**
 * When the Bedwars Intel sheet closes itself: when Fireball Deflect sees a fireball that would hurt you, when Anti
 * Void forecasts a fall into the void, or when the collector module is turned off. The sheet is a normal screen, so
 * with it open the camera cannot turn; closing it lets those two modules work.
 */
public final class SheetCloseRules {
    private SheetCloseRules() {
    }

    public static boolean shouldClose(boolean fireballThreat, boolean voidFall, boolean intelOff) {
        return fireballThreat || voidFall || intelOff;
    }
}
