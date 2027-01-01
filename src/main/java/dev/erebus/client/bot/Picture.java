package dev.erebus.client.bot;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * One tick of a fight as the bot sees it, with nothing of the game in it: what the client knows about both players, and
 * the worst each could do to the other with a blast. Health and damage are in half hearts.
 *
 * @param tick   the client tick it was taken on
 * @param them   the opponent, or null while there is none in sight
 * @param onMe   what they could do to us
 * @param onThem what we could do to them, counted by the same rules, so the two can be compared
 */
public record Picture(int tick, Me me, @Nullable Them them, Danger onMe, Danger onThem) {
    /**
     * @param armorLeft  how much is left of the most worn armor piece, 0 to 1; 0 when one is missing
     * @param velocity   blocks a tick
     * @param ping       milliseconds, as the tab list has it
     * @param hands      the module that has the mouse and the hotbar, or null
     * @param screenOpen an inventory or menu is open, so nothing can be done in the world
     * @param charge     of our attack, 0 to 1
     */
    public record Me(float health, float absorption, float armorLeft, Vec3 feet, Vec3 velocity, boolean onGround,
                     Supplies supplies, int ping, @Nullable String hands, boolean screenOpen, float charge) {
    }

    /**
     * @param feet        where the server last said they are
     * @param velocity    blocks a tick between the last two of those
     * @param inHole      in a one-block hole
     * @param totemInHand in either hand
     * @param usingItem   eating, drinking, blocking or drawing a bow
     * @param pops        totems seen used this life; how many are left can't be known
     * @param charge      of their attack, 0 to 1, as far as their swings and the item in hand tell; 1 when nothing was seen
     */
    public record Them(float health, float absorption, float armorLeft, Vec3 feet, Vec3 velocity, boolean onGround,
                       boolean inHole, boolean totemInHand, boolean usingItem, int pops, float charge) {
    }
}
