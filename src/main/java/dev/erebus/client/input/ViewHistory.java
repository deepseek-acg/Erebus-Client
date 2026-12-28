package dev.erebus.client.input;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * The camera's view at the start of each recent client tick, so a click gate can ask how long the server has had a
 * view that puts the crosshair on a block, even when that block only just became the target.
 *
 * <p>The camera only turns between ticks, in the frames the mouse moves it, so the view seen at the start of a tick is
 * the rotation that tick's movement packet carries. A click goes out in the tick's key step, before that packet
 * (MC Minecraft.java handleKeybinds, then tickEntities): when a click is made, the server has the views of the ticks
 * before this one. A settle of {@code n} ticks therefore needs this tick's view on the target (the game's own crosshair,
 * which makes the click) and the {@code n} before it.
 *
 * <p>A counter that starts when the click's target is chosen can't see that: each new click (placing, then charging the
 * block it placed) would start it over although the camera hadn't moved, and every click would wait for views the
 * server already had. Looking back at the views themselves gives the same answer at once.
 */
public final class ViewHistory {
    /** Ticks kept: the longest settle any module asks for (10) and this tick's own view. */
    static final int SIZE = 12;

    private static final float[] yaw = new float[SIZE];
    private static final float[] pitch = new float[SIZE];
    /** Index of the newest view. */
    private static int head = -1;
    /** Views recorded since the last break, at most {@link #SIZE}. */
    private static int count;

    private ViewHistory() {
    }

    /**
     * Records this tick's view, at the start of the client tick before any module acts. A tick with no player, a dead
     * one or an open screen is a break: no click is made then, and the first click after it waits for fresh views
     * rather than riding on ones from before.
     */
    public static void record() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || p.isDeadOrDying() || mc.gui.screen() != null) {
            count = 0;
            return;
        }
        head = (head + 1) % SIZE;
        yaw[head] = p.getYRot();
        pitch[head] = p.getXRot();
        count = Math.min(count + 1, SIZE);
    }

    /**
     * How many of the latest ticks in a row, this one included, had a view that puts the crosshair on {@code face} of
     * {@code pos} (any face when null), checked with the game's raycast from where the player is now. Stops counting at
     * {@code max}.
     */
    public static int ticksOn(BlockPos pos, Direction face, int max) {
        int n = 0;
        for (int i = 0; i < Math.min(count, max); i++) {
            int at = Math.floorMod(head - i, SIZE);
            if (!Crosshair.hits(yaw[at], pitch[at], pos, face)) break;
            n++;
        }
        return n;
    }

    /**
     * Whether the server has had a view on the target for {@code settle} ticks by the time a click made this tick
     * reaches it: this tick's view and the {@code settle} before it. 0 needs only this tick's.
     */
    public static boolean settled(BlockPos pos, Direction face, int settle) {
        int need = Math.max(0, settle) + 1;
        return ticksOn(pos, face, need) >= need;
    }
}
