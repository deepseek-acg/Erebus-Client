package dev.erebus.arena.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

/**
 * Opens with an anchor, then fights like {@link WalkAtThem}, and goes back to anchors when there is room. It isn't
 * better than that one: an anchor hurts whoever sets it off almost as much. It is there to be different, and because
 * nobody else here uses anchors.
 */
final class AnchorFirst implements Fighter {
    private static final String[] PRESS = {"Crystal Aura", "Trigger Bot", "Aim Assist"};

    private final WalkAtThem walk = new WalkAtThem();
    private final AnchorTurns turns = new AnchorTurns();
    private FighterRunner runner;
    private AnchorTurns.Phase phase = AnchorTurns.Phase.ANCHOR;
    private int glowstone = Integer.MAX_VALUE;

    @Override
    public void begin(FighterRunner runner) {
        this.runner = runner;
        walk.begin(runner);
        for (String each : PRESS) runner.module(each).setEnabled(false, false);
        runner.set("Auto Pearl", "Kit", "Chase");
        runner.set("Anchor Aura", "Max self damage", 12.0);
        runner.on("Anchor Aura", "Swap back", "Anti suicide", "Lethal override");
    }

    @Override
    public void tick(LocalPlayer me, Player foe) {
        int left = me.getInventory().countItem(Items.GLOWSTONE);
        boolean charged = left < glowstone && glowstone != Integer.MAX_VALUE;
        glowstone = left;
        AnchorTurns.Phase next = turns.tick(charged, foe == null ? 0 : foe.distanceTo(me));
        if (next != phase) {
            phase = next;
            runner.module("Anchor Aura").setEnabled(next == AnchorTurns.Phase.ANCHOR
                    || next == AnchorTurns.Phase.BLAST, false);
            runner.module("Auto Pearl").setEnabled(next == AnchorTurns.Phase.PEARL, false);
            for (String each : PRESS) runner.module(each).setEnabled(next == AnchorTurns.Phase.PRESS, false);
        }
        if (phase == AnchorTurns.Phase.PEARL) walk.stand();
        else walk.tick(me, foe);
    }
}
