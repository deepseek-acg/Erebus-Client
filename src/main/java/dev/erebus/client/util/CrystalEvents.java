package dev.erebus.client.util;

import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * What Crystal Aura has to hear about as it happens: the attack calls the game makes (before and after its attack
 * packet goes out), entity removals, the server's time packets and teleports. Kept free of module classes, like
 * {@link BlockChanges}, so the mixins that feed it can't load the module early; the module installs its {@link Sink}.
 *
 * <p>Every call arrives on the game thread: the attack hooks run inside the game's key handling, and the packet hooks
 * run on the handler's way out, after it has made sure it is on the game thread.
 */
public final class CrystalEvents {
    public interface Sink {
        /** {@code MultiPlayerGameMode.attack} was entered: the attack packet is about to go out. */
        void attackStart(Player p, Entity target);

        /**
         * {@code MultiPlayerGameMode.attack} returned: the attack packet really was sent. (Not every sent attack gets
         * here: an {@code AttackEntityCallback} that cancels at the send skips the way out.)
         */
        void attackSent(Player p, Entity target);

        /** The server removed these entities. */
        void removed(IntList ids);

        /**
         * One of the server's time packets: one every 20 of its ticks, plus one on join, respawn and dimension change
         * and on every /time command. Under /tick freeze they keep coming with the same game time. That is vanilla's
         * habit, not a promise: some servers only send it on join, or at a pace of their own.
         */
        void time(long gameTime);

        /** Something the server only sends from its own tick arrived (an entity moved, a click was answered). */
        void heard();

        /** The server moved the player (a teleport or a setback). */
        void teleported();

        /** The player took Thorns damage from {@code wearer}'s armour. */
        void thorns(Entity wearer);
    }

    /** The one listener, set by Crystal Aura when it is created. */
    public static volatile Sink sink;

    private CrystalEvents() {
    }

    public static void attackStart(Player p, Entity target) {
        Sink s = sink;
        if (s != null) s.attackStart(p, target);
    }

    public static void attackSent(Player p, Entity target) {
        Sink s = sink;
        if (s != null) s.attackSent(p, target);
    }

    public static void removed(IntList ids) {
        Sink s = sink;
        if (s != null) s.removed(ids);
    }

    public static void time(long gameTime) {
        Sink s = sink;
        if (s != null) s.time(gameTime);
    }

    public static void heard() {
        Sink s = sink;
        if (s != null) s.heard();
    }

    public static void teleported() {
        Sink s = sink;
        if (s != null) s.teleported();
    }

    /** A damage packet for the local player: a Thorns hit tells the sink whose armour carries Thorns. */
    public static void damaged(DamageSource source) {
        if (source == null || !source.is(DamageTypes.THORNS)) return;
        Sink s = sink;
        if (s != null) s.thorns(source.getEntity());
    }
}
