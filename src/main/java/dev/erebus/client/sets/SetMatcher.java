package dev.erebus.client.sets;

import java.util.List;
import java.util.Set;

/**
 * Picks the module set whose kit is most like the one being carried. Every kit item counts by its {@link Material#weight}:
 * one the set lists and the player carries counts for it in full, one it lists that is missing counts against it at 0.3,
 * and one the player carries that it doesn't list counts against it at 0.4. So a crystal kit picks Crystal over SMP
 * although both carry totems and pearls, and a kit with lava and cobwebs picks UHC over Axe.
 */
public final class SetMatcher {
    private SetMatcher() {
    }

    /** Below this no set is picked: there is no real kit (an empty inventory, a builder's hotbar). */
    public static final double MIN_SCORE = 1.0;
    /** A set has to beat the active one by this much to replace it, so two near-ties don't trade places. */
    public static final double MARGIN = 0.5;

    /**
     * Light, so a set that lists a whole kit still wins with only its key items: crystals, obsidian and a sword are a
     * crystal kit although the anchors, totems and pearls are missing.
     */
    static final double MISSING = 0.3;
    static final double EXTRA = 0.4;

    /** How well a set listing {@code wanted} fits a kit carrying {@code present}. */
    public static double score(Set<Material> present, Set<Material> wanted) {
        double s = 0;
        for (Material m : Material.values()) {
            boolean has = present.contains(m), wants = wanted.contains(m);
            if (has && wants) s += m.weight;
            else if (wants) s -= MISSING * m.weight;
            else if (has) s -= EXTRA * m.weight;
        }
        return s;
    }

    /**
     * The best set for this kit, or null when none scores {@link #MIN_SCORE}. Sets with no kit items never match. The
     * active set ({@code active}, may be null) is kept unless another one beats it by {@link #MARGIN}.
     */
    public static ModuleSet best(List<ModuleSet> sets, Set<Material> present, ModuleSet active) {
        ModuleSet best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (ModuleSet s : sets) {
            if (s.materials.isEmpty()) continue;
            double sc = score(present, s.materials);
            if (sc > bestScore) {
                best = s;
                bestScore = sc;
            }
        }
        if (best == null || bestScore < MIN_SCORE) return null;
        if (active != null && active != best && !active.materials.isEmpty()) {
            double activeScore = score(present, active.materials);
            if (activeScore >= MIN_SCORE && activeScore + MARGIN > bestScore) return active;
        }
        return best;
    }
}
