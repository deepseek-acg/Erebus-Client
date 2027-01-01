package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the worst blast somebody can do to somebody, in a world built by hand. */
class ThreatSearchTest {
    /** Full netherite with Protection IV and one piece of Blast Protection IV, on Hard. */
    private static final Protection FULL =
            new Protection(20, 12, 20, -1, Difficulty.HARD, false, false, 0.4f, false, 0, false);
    private static final Protection GOD =
            new Protection(20, 12, 20, -1, Difficulty.HARD, true, false, 0.4f, false, 0, false);
    private static final Vec3 FEET = new Vec3(0.5, 1, 0.5);
    private static final int PLENTY = 100_000;

    private final Set<BlockPos> obsidian = new HashSet<>(), dirt = new HashSet<>(), fire = new HashSet<>();
    private final Set<BlockPos> hidden = new HashSet<>();
    private final Map<BlockPos, Integer> anchors = new HashMap<>();
    private final List<Vec3> crystals = new ArrayList<>();
    private final List<AABB> items = new ArrayList<>(), bodies = new ArrayList<>();
    private double exposure = 1, shaded = 1;
    private boolean blind, nether;
    private int rays;
    private Vec3 eye = new Vec3(4.5, 2.62, 0.5);

    private final ThreatSearch.World world = new ThreatSearch.World() {
        private boolean free(BlockPos p) {
            return !obsidian.contains(p) && !dirt.contains(p) && !anchors.containsKey(p);
        }

        @Override
        public boolean base(BlockPos p) {
            return obsidian.contains(p);
        }

        @Override
        public boolean air(BlockPos p) {
            return free(p) && !fire.contains(p);
        }

        @Override
        public int anchorCharge(BlockPos p) {
            return anchors.getOrDefault(p, -1);
        }

        @Override
        public boolean canHoldBlock(BlockPos p) {
            return free(p);
        }

        @Override
        public boolean support(BlockPos p) {
            return obsidian.contains(p) || dirt.contains(p);
        }

        @Override
        public boolean bodyIn(AABB space, boolean onlyBlocking) {
            return bodies.stream().anyMatch(space::intersects)
                    || !onlyBlocking && items.stream().anyMatch(space::intersects);
        }

        @Override
        public List<Vec3> crystals() {
            return crystals;
        }

        @Override
        public boolean anchorsExplode() {
            return !nether;
        }

        @Override
        public boolean sees(Vec3 from, Vec3 point, BlockPos target) {
            rays++;
            return !blind && !hidden.contains(target);
        }

        @Override
        public double exposure(Vec3 center, AABB box, BlockPos extraSolid, BlockPos ignoredSolid) {
            rays += 45;
            BlockPos at = BlockPos.containing(center);
            if (anchors.containsKey(at) && !at.equals(ignoredSolid)) return 0; // the anchor itself is in the way
            return extraSolid == null ? exposure : shaded;
        }

        @Override
        public int rays() {
            return rays;
        }
    };

    private static BlockPos at(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }

    private Threats search(Protection p, int budget) {
        return ThreatSearch.search(world, eye, FEET, new AABB(0.2, 1, 0.2, 0.8, 2.8, 0.8), p, budget);
    }

    private Threats search() {
        return search(FULL, PLENTY);
    }

    @Test
    void nothingAroundIsNone() {
        assertEquals(Threats.NONE, search());
    }

    @Test
    void aStandingCrystalBesideThemIsOneClick() {
        crystals.add(new Vec3(2.5, 1, 0.5));
        Threats t = search();
        assertEquals(Threat.Kind.STANDING, t.now().kind());
        assertEquals(1, t.now().kind().clicks());
        assertEquals(at(2, 0, 0), t.now().block());
        assertEquals(16.42f, t.now().damage(), 0.01f);
        assertEquals(t.now(), t.best());
        assertEquals(t.best().damage(), t.atMost());
    }

    @Test
    void halfHiddenHurtsLess() {
        crystals.add(new Vec3(2.5, 1, 0.5));
        exposure = 0.5;
        assertEquals(3.94f, search().now().damage(), 0.01f);
    }

    @Test
    void obsidianUnderAirTakesACrystal() {
        obsidian.add(at(2, 0, 0));
        Threats t = search();
        assertEquals(Threat.Kind.CRYSTAL, t.best().kind());
        assertEquals(at(2, 0, 0), t.best().block());
        assertEquals(new Vec3(2.5, 1, 0.5), t.best().center());
        assertEquals(2, t.best().kind().clicks());
        assertNull(t.now());
    }

    @Test
    void dirtNeedsObsidianFirst() {
        dirt.add(at(2, 0, 0));
        Threats t = search();
        assertEquals(Threat.Kind.OBSIDIAN, t.best().kind());
        assertEquals(at(2, 1, 0), t.best().block());
        assertEquals(3, t.best().kind().clicks());
    }

    @Test
    void freshObsidianShadesItsOwnCrystal() {
        dirt.add(at(2, 0, 0));
        shaded = 0.3; // what an anchor there does is not shaded, so that is the worse one now
        assertEquals(Threat.Kind.ANCHOR, search().best().kind());
    }

    @Test
    void fireStopsACrystalButNotABlock() {
        obsidian.add(at(2, 0, 0));
        fire.add(at(2, 1, 0));
        Threat best = search().best();
        assertEquals(Threat.Kind.OBSIDIAN, best.kind());
        assertEquals(at(2, 1, 0), best.block());
    }

    @Test
    void anItemStopsACrystalButNotABlock() {
        obsidian.add(at(2, 0, 0));
        items.add(new AABB(2.4, 1.1, 0.4, 2.6, 1.3, 0.6));
        Threat best = search().best();
        assertEquals(Threat.Kind.OBSIDIAN, best.kind());
        assertEquals(at(2, 1, 0), best.block());
    }

    @Test
    void aBodyStopsBoth() {
        obsidian.add(at(2, 0, 0));
        bodies.add(new AABB(2.2, 1, 0.2, 2.8, 2.8, 0.8));
        assertEquals(at(3, 0, 0), search().best().block()); // obsidian against its side
    }

    @Test
    void nothingGoesWhereTheyStand() {
        obsidian.add(at(0, 0, 0));
        Threat best = search().best();
        assertEquals(at(1, 0, 0), best.block()); // beside it, never on it
    }

    @Test
    void outOfReachIsNoThreat() {
        obsidian.add(at(1, 0, 0));
        eye = new Vec3(7.5, 2.62, 0.5);
        assertEquals(Threats.NONE, search());
    }

    @Test
    void aCrystalJustOutOfReachIsNoThreat() {
        crystals.add(new Vec3(2.5, 1, 0.5)); // its box ends at 3.5
        eye = new Vec3(7.1, 2.62, 0.5);
        assertNull(search().now());
        eye = new Vec3(6.9, 2.62, 0.5);
        assertNotNull(search().now());
    }

    @Test
    void aSpotTheyCannotSeeIsNoThreat() {
        obsidian.add(at(2, 0, 0));
        hidden.add(at(2, 0, 0));
        assertEquals(Threats.NONE, search());
    }

    @Test
    void aCrystalTheyCannotSeeIsNoThreat() {
        crystals.add(new Vec3(2.5, 1, 0.5));
        blind = true;
        assertEquals(Threats.NONE, search());
    }

    @Test
    void anAnchorUsesItsOwnPowerAndCenter() {
        anchors.put(at(2, 1, 0), 1);
        Threat now = search().now();
        assertEquals(Threat.Kind.CHARGED, now.kind());
        assertEquals(new Vec3(2.5, 1.5, 0.5), now.center());
        assertEquals(12.36f, now.damage(), 0.02f);
    }

    @Test
    void anEmptyAnchorNeedsTwoClicks() {
        anchors.put(at(2, 1, 0), 0);
        Threats t = search();
        assertEquals(Threat.Kind.EMPTY_ANCHOR, t.best().kind());
        assertEquals(2, t.best().kind().clicks());
        assertNull(t.now());
    }

    @Test
    void inTheNetherAnchorsAreHarmless() {
        anchors.put(at(2, 1, 0), 4);
        nether = true;
        assertEquals(Threats.NONE, search());
    }

    @Test
    void bestAndNowCanDiffer() {
        crystals.add(new Vec3(3.5, 1, 2.5));
        obsidian.add(at(1, 0, 0));
        Threats t = search();
        assertEquals(Threat.Kind.CRYSTAL, t.best().kind());
        assertEquals(Threat.Kind.STANDING, t.now().kind());
        assertTrue(t.best().damage() > t.now().damage());
    }

    @Test
    void outOfBudgetSaysHowBadItCouldBe() {
        crystals.add(new Vec3(2.5, 1, 0.5));
        Threats t = search(FULL, 0);
        assertNull(t.best());
        assertEquals(16.42f, t.atMost(), 0.01f);
    }

    @Test
    void immuneTakesNothing() {
        crystals.add(new Vec3(2.5, 1, 0.5));
        assertEquals(Threats.NONE, search(GOD, PLENTY));
    }
}
