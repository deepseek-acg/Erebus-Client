package dev.erebus.client.module.render;

import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.misc.BedwarsIntel;
import dev.erebus.client.module.misc.bedwars.IntelFeed;
import dev.erebus.client.module.misc.bedwars.IntelModel;
import dev.erebus.client.module.misc.bedwars.TeamIntel;
import dev.erebus.client.module.render.bedesp.BedEspRules;
import dev.erebus.client.render.Projection;
import dev.erebus.client.render.Visuals;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.BlockChanges;
import dev.erebus.client.gui.Ui;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;

/**
 * Shows beds through walls: a box or corner brackets coloured by the bed's team colour, a tracer, and a label with
 * the team colour and, when Bedwars Intel is on, how many defence layers surround it. Beds are found by scanning the
 * loaded chunks around you a slice at a time within a small budget each tick; a broken bed leaves the list on the
 * block-change event. With "Enemy beds only" your own team's bed is hidden when Bedwars Intel knows your team.
 */
public final class BedESP extends Module {
    private static final long SCAN_BUDGET_NANOS = 1_000_000;

    private final ModeSetting box;
    private final NumberSetting fill;
    private final BoolSetting tracers;
    private final NumberSetting lineWidth;
    private final BoolSetting labels;
    private final NumberSetting range;
    private final BoolSetting enemyOnly;

    /** A bed: its foot block, the step to its head block, and its colour name. */
    private record Bed(BlockPos foot, int dx, int dz, String colour) {
    }

    private final Map<BlockPos, Bed> beds = new ConcurrentHashMap<>();
    private final Deque<Long> queue = new ArrayDeque<>();
    /** Feet seen in the running scan pass: after a pass, beds not in here are gone or unloaded. */
    private final Set<BlockPos> seen = new HashSet<>();
    /** Ticks in this world since the module came on. */
    private int ticks;
    private net.minecraft.client.multiplayer.ClientLevel level;

    public BedESP() {
        super("Bed ESP", "Shows beds through walls in their team's color. With Bedwars Intel on, you can also see how "
                + "many layers of defense they have.", Category.RENDER);
        group("Beds");
        box = add(new ModeSetting("Box", "Full box, just the corners, or none.", "Box", "Box", "Corners", "None"));
        fill = add(new NumberSetting("Fill", "Opacity of the box fill. 0 leaves only the outline.", 40, 0, 160, 5)
                .visibleWhen(() -> box.is("Box")));
        tracers = add(new BoolSetting("Tracers", "Draw a line from your crosshair to each bed.", true));
        lineWidth = add(new NumberSetting("Line width", "Thickness of boxes and tracers.", 2, 0.5, 5, 0.5));
        labels = add(new BoolSetting("Labels", "Draw the bed's colour and defence layers above it.", true));
        range = add(new NumberSetting("Range", "Farthest distance at which beds are shown.", 128, 32, 256, 16)
                .unit(" blocks"));
        enemyOnly = add(new BoolSetting("Enemy beds only", "Hide your own team's bed when Bedwars Intel knows it.",
                false));
        BlockChanges.listen((pos, before, after) -> {
            if (!isEnabled()) return;
            // a bed leaves the list only when its own foot or head block stops being a bed
            if (after.getBlock() instanceof BedBlock) return;
            for (Map.Entry<BlockPos, Bed> e : beds.entrySet()) {
                BlockPos foot = e.getKey();
                if (pos.equals(foot) || pos.equals(foot.offset(e.getValue().dx(), 0, e.getValue().dz()))) {
                    beds.remove(foot);
                }
            }
        });
        advanced("Fill", "Line width");
    }

    @Override
    protected void onDisable() {
        beds.clear();
        queue.clear();
        ticks = 0;
        level = null; // or the world left behind stays in memory for as long as the module is off
    }

    @Override
    public void onPreTick() {
        if (mc.level == null) level = null;
        if (mc.player == null || mc.level == null) return;
        if (level != mc.level) {
            level = mc.level;
            beds.clear();
            queue.clear();
            ticks = 0;
        }
        ticks++;
        if (BedEspRules.scanDue(ticks) && queue.isEmpty()) startScan();
        process();
    }

    private void startScan() {
        seen.clear();
        int r = Math.max(1, range.intValue() / 16);
        int cx = mc.player.chunkPosition().x(), cz = mc.player.chunkPosition().z();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                queue.add(((long) (cx + dx) << 32) | ((cz + dz) & 0xFFFFFFFFL));
            }
        }
    }

    private void process() {
        long start = System.nanoTime();
        boolean wasScanning = !queue.isEmpty();
        while (!queue.isEmpty() && System.nanoTime() - start < SCAN_BUDGET_NANOS) {
            long c = queue.poll();
            int cx = (int) (c >> 32), cz = (int) c;
            LevelChunk chunk = mc.level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
            if (chunk != null) scanChunk(chunk);
        }
        if (wasScanning && queue.isEmpty()) beds.keySet().retainAll(seen);
    }

    private void scanChunk(LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        int baseX = chunk.getPos().getMinBlockX(), baseZ = chunk.getPos().getMinBlockZ();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(s -> s.getBlock() instanceof BedBlock)) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(i) * 16;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState s = section.getBlockState(x, y, z);
                        if (s.getBlock() instanceof BedBlock bed && s.getValue(BedBlock.PART) == BedPart.FOOT) {
                            BlockPos foot = new BlockPos(baseX + x, baseY + y, baseZ + z);
                            beds.put(foot, new Bed(foot, s.getValue(BedBlock.FACING).getStepX(),
                                    s.getValue(BedBlock.FACING).getStepZ(), bed.getColor().getName()));
                            seen.add(foot);
                        }
                    }
                }
            }
        }
    }

    private String ownTeam() {
        IntelModel m = BedwarsIntel.model();
        if (m == null) return null;
        TeamIntel mine = m.yourTeam();
        return mine == null ? null : mine.name;
    }

    private static Integer layers(String colour, IntelModel m, List<String> names, Map<String, Integer> cache) {
        if (m == null) return null;
        if (cache.containsKey(colour)) return cache.get(colour);
        Integer value = null;
        String name = IntelFeed.bedTeam("minecraft:" + colour + "_bed", names);
        TeamIntel t = name == null ? null : m.team(name);
        if (t != null && t.defence != null) value = BedEspRules.defenceLayers(t.defence.value().layers());
        cache.put(colour, value);
        return value;
    }

    @Override
    public void onRenderWorld(WorldRender ctx) {
        if (mc.player == null) return;
        float w = lineWidth.floatValue();
        double r = range.intValue();
        String mine = ownTeam();
        Vec3 start = ctx.tracerStart();
        for (Bed bed : beds.values()) {
            double d2 = mc.player.distanceToSqr(Vec3.atCenterOf(bed.foot()));
            boolean own = BedEspRules.own(bed.colour(), mine);
            if (!BedEspRules.show(enemyOnly.get(), own, d2, r)) continue;
            BedEspRules.Box b = BedEspRules.boxOf(bed.foot().getX(), bed.foot().getY(), bed.foot().getZ(), bed.dx(),
                    bed.dz());
            AABB aabb = new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
            int c = 0xFF000000 | BedEspRules.colorOf(bed.colour());
            if (box.is("Box")) {
                int a = fill.intValue();
                Gizmos.cuboid(aabb, a > 0 ? GizmoStyle.strokeAndFill(c, w, (a << 24) | (c & 0xFFFFFF))
                        : GizmoStyle.stroke(c, w)).setAlwaysOnTop();
            } else if (box.is("Corners")) {
                Visuals.brackets(aabb.inflate(0.05), c, w);
            }
            if (tracers.get()) {
                Gizmos.line(start, new Vec3(b.centreX(), b.minY() + 0.2, b.centreZ()), c, w).setAlwaysOnTop();
            }
        }
    }

    @Override
    public void onRenderOverlay(Ui ui) {
        if (!labels.get() || mc.player == null || mc.gui.hud.isHidden()) return;
        double r = range.intValue();
        String mine = ownTeam();
        IntelModel m = BedwarsIntel.model();
        List<String> names = null;
        Map<String, Integer> layerCache = null;
        if (m != null) {
            names = new ArrayList<>(m.teams().size());
            for (TeamIntel t : m.teams()) names.add(t.name);
            layerCache = new HashMap<>();
        }
        for (Bed bed : beds.values()) {
            double d2 = mc.player.distanceToSqr(Vec3.atCenterOf(bed.foot()));
            if (!BedEspRules.show(enemyOnly.get(), BedEspRules.own(bed.colour(), mine), d2, r)) continue;
            BedEspRules.Box b = BedEspRules.boxOf(bed.foot().getX(), bed.foot().getY(), bed.foot().getZ(), bed.dx(),
                    bed.dz());
            float[] s = Projection.toScreen(new Vec3(b.centreX(), b.maxY() + 0.25, b.centreZ()));
            if (s == null) continue;
            int c = 0xFF000000 | BedEspRules.colorOf(bed.colour());
            String label = BedEspRules.labelOf(bed.colour(), layers(bed.colour(), m, names, layerCache));
            ui.worldLabel(Icon.FLAG, label, Math.round(Math.sqrt(d2)) + "m", c, s[0], s[1] - 14);
        }
    }
}
