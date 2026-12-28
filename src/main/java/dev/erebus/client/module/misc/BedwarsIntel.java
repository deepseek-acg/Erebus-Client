package dev.erebus.client.module.misc;

import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.teams.Teams;
import dev.erebus.client.module.misc.bedwars.BedDefence;
import dev.erebus.client.module.misc.bedwars.BedPath;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts;
import dev.erebus.client.module.misc.bedwars.Fact;
import dev.erebus.client.module.misc.bedwars.GearReader;
import dev.erebus.client.module.misc.bedwars.IntelFeed;
import dev.erebus.client.module.misc.bedwars.IntelModel;
import dev.erebus.client.module.misc.bedwars.PlayerIntel;
import dev.erebus.client.module.misc.bedwars.TeamIntel;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.BlockChanges;
import dev.erebus.client.util.BreakTime;
import dev.erebus.client.util.Sidebar;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

/**
 * Gathers what the client alone sees of a BedWars1058 match and keeps it in an {@link IntelModel} for the sheet: the
 * sidebar's team and next-event lines, chat events, the players in view with their gear, the beds found in loaded
 * chunks with their defence layers, and the generator holograms. Nothing comes from the server beyond the normal
 * client packets, and nothing is guessed: a line or a colour the client doesn't recognise is skipped. A world change
 * resets the model so a past match never shows. The sheet screen is opened with its own key.
 */
public final class BedwarsIntel extends Module {
    private static final int SIDEBAR_EVERY = 5;
    /** Players are looked at this often, and every {@link #SAMPLE_EVERY} ticks for their averages too. */
    private static final int PLAYERS_EVERY = 2;
    private static final int SAMPLE_EVERY = 10;
    private static final int TAB_EVERY = 20;
    private static final int HOLOGRAMS_EVERY = 10;
    private static final int BED_SCAN_EVERY = 100;
    /** The beds already found are measured again this often: the time to break in depends on your tools too. */
    private static final int REMEASURE_EVERY = 20;
    /** How far out from a bed its cover may reach. */
    private static final int COVER_RANGE = 5;
    private static final int FORGET_EVERY = 200;
    private static final int RESCAN_RANGE = 4;
    private static final long MATCH_WINDOW_MS = 10_000;
    private static final long SCAN_BUDGET_NANOS = 1_000_000;

    private static BedwarsIntel instance;

    private final NumberSetting scanRadius;
    private final NumberSetting defenceDepth;
    private final NumberSetting forgetAfter;

    private IntelModel model;
    private ClientLevel level;
    private int ticks;
    /** The teams there were at the last look for beds: a bed is only known by its team, so a new one starts another. */
    private int scannedTeams;
    /** Chunks left to look through for beds in the current pass, as {chunkX, chunkZ}. */
    private final Deque<int[]> scanQueue = new ArrayDeque<>();
    /** Feet of the beds found, rescanned when a block near them changes. */
    private final List<BlockPos> beds = new ArrayList<>();
    private final Set<BlockPos> rescan = new LinkedHashSet<>();
    /** Where each player was at their last sample, for how they move. */
    private final Map<String, Fact<Vec3>> sampled = new HashMap<>();

    public BedwarsIntel() {
        super("Bedwars Intel", "Keeps track of every team in your BedWars game and shows you their players, beds, how "
                + "dangerous they are and what to do next, all on one screen.",
                Category.MISC);
        instance = this;
        group("Scan");
        scanRadius = add(new NumberSetting("Scan radius", "How far around you beds and players are looked for, in "
                + "blocks.", 128, 32, 256, 16).unit(" blocks"));
        defenceDepth = add(new NumberSetting("Defence depth", "How many block layers around a bed are measured.",
                4, 1, 8, 1).unit(" layers"));
        forgetAfter = add(new NumberSetting("Forget after", "Drop facts not seen for this many minutes; 0 never "
                + "forgets. Final kills are always kept.", 0, 0, 60, 1).unit(" min"));
        // the listener lives as long as the client; it only acts while the module is on
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && isEnabled() && model != null) onChat(message.getString());
        });
        BlockChanges.listen((pos, before, after) -> {
            if (isEnabled()) onBlockChanged(pos);
        });
        advanced("Defence depth", "Forget after");
    }

    /** The intel of the current match while the module is on, else null. */
    public static IntelModel model() {
        BedwarsIntel m = instance;
        return m != null && m.isEnabled() ? m.model : null;
    }

    /** Whether a BedWars sidebar team line was seen in the last 10 seconds: a match is on. */
    public static boolean inMatch() {
        BedwarsIntel m = instance;
        return m != null && m.isEnabled() && m.model != null
                && m.model.sidebarFresh(System.currentTimeMillis(), MATCH_WINDOW_MS);
    }

    @Override
    protected void onEnable() {
        model = new IntelModel();
        level = mc.level;
        ticks = 0;
        scanQueue.clear();
        beds.clear();
        rescan.clear();
        sampled.clear();
    }

    @Override
    protected void onDisable() {
        model = null;
        level = null; // or the world left behind stays in memory for as long as the module is off
        scanQueue.clear();
        beds.clear();
        rescan.clear();
        sampled.clear();
    }

    @Override
    public void onPreTick() {
        if (mc.level == null) level = null;
        if (mc.player == null || mc.level == null || model == null) return;
        long now = System.currentTimeMillis();
        if (level != mc.level) { // a new world or server is a new match: nothing from the old one may show
            level = mc.level;
            model.reset();
            scanQueue.clear();
            beds.clear();
            rescan.clear();
            sampled.clear();
        }
        ticks++;
        if (ticks % SIDEBAR_EVERY == 0) readSidebar(now);
        if (ticks % TAB_EVERY == 0) readTabList(now);
        if (ticks % PLAYERS_EVERY == 0) readPlayers(now);
        if (ticks % HOLOGRAMS_EVERY == 0) readHolograms(now);
        if (model.teams().size() != scannedTeams) {
            scannedTeams = model.teams().size();
            scanQueue.clear();
            startBedScan();
        }
        if (ticks % BED_SCAN_EVERY == 0) startBedScan();
        if (ticks % REMEASURE_EVERY == 0) rescan.addAll(beds);
        processScans(now);
        int forget = forgetAfter.intValue();
        if (forget > 0 && ticks % FORGET_EVERY == 0) model.prune(now - forget * 60_000L);
    }

    // =====================================================================================================
    // Chat, sidebar and players
    // =====================================================================================================

    private void onChat(String line) {
        Set<String> names = new LinkedHashSet<>();
        if (mc.getConnection() != null) {
            // everyone, also those a tab list plugin keeps off the list: a line about a name not in here is ignored
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                names.add(info.getProfile().name());
            }
        }
        String self = mc.player == null ? null : mc.player.getGameProfile().name();
        if (self != null && !self.isEmpty()) names.add(self);
        Set<String> teams = new HashSet<>();
        for (TeamIntel team : model.teams()) teams.add(team.name);
        BedwarsTexts.Event e = BedwarsTexts.chat(BedwarsTexts.selfLine(line, self), names, teams);
        if (e != null) model.apply(e, System.currentTimeMillis());
    }

    private void readSidebar(long now) {
        for (String line : Sidebar.lines(mc.level.getScoreboard())) {
            BedwarsTexts.TeamLine tl = BedwarsTexts.teamLine(line);
            if (tl != null) {
                model.apply(tl, now);
                continue;
            }
            BedwarsTexts.NextEvent ev = BedwarsTexts.nextEvent(line);
            if (ev != null) model.setNextEvent(ev, now);
        }
    }

    /** Everyone in the tab list goes on the board with their team; their world facts stay unknown until seen. */
    private void readTabList(long now) {
        if (mc.getConnection() == null) return;
        for (PlayerInfo info : mc.getConnection().getListedOnlinePlayers()) {
            String name = info.getProfile().name();
            if (name == null || name.isEmpty() || mc.player != null && name.equals(mc.player.getGameProfile().name())) {
                continue;
            }
            model.listed(name, teamFrom(info), now);
        }
    }

    private void readPlayers(long now) {
        double radius = scanRadius.intValue();
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p == mc.player || p.isSpectator()) continue;
            if (p.distanceToSqr(mc.player) > radius * radius) continue;
            recordPlayer(p, null, now);
        }
        if (mc.player != null && !mc.player.isSpectator()) {
            TeamIntel mine = model.yourTeam();
            PlayerIntel old = model.player(mc.player.getName().getString());
            boolean ended = old != null && old.life != null && old.life.value() == PlayerIntel.Life.FINAL;
            // Your own row is in your team so your gear, position, purchases and stats show in the roster and dossier.
            if (!ended) recordPlayer(mc.player, mine == null ? teamOf(mc.player) : mine.name, now);
        }
    }

    private void recordPlayer(AbstractClientPlayer p, String teamName, long now) {
        // A dead or dying entity must not overwrite the death state the chat line or last sighting set.
        if (p.isDeadOrDying() || p.getHealth() <= 0f) return;
        boolean sample = ticks % SAMPLE_EVERY == 0;
        String name = p.getName().getString();
        PlayerIntel old = model.player(name);
        GearReader.Gear previous = old == null || old.gear == null ? null : old.gear.value();
        GearReader.Seen worn = seen(p);
        GearReader.Gear gear = GearReader.read(worn, previous);
        Vec3 pos = p.position();
        model.seePlayer(name, teamName == null ? teamOf(p) : teamName, worn, gear, pos, p.getYRot(),
                p.getHealth(), now, sample);
        if (!sample) return;
        Fact<Vec3> last = sampled.put(name, new Fact<>(pos, now));
        if (last != null) {
            model.observeMovement(name, last.value(), last.seenAt(), pos, now, p.isCrouching(), p.isSprinting());
        }
    }

    /** A player's team: the tab list's team prefix first, then the shared Teams rules (your team only). */
    private String teamOf(AbstractClientPlayer p) {
        if (mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(p.getUUID());
            if (info != null) {
                String team = teamFrom(info);
                if (team != null) return team;
            }
        }
        TeamIntel mine = model.yourTeam();
        if (mine != null && Teams.mate(p)) return mine.name;
        return null;
    }

    /** The team a tab-list entry belongs to by its tab prefix; any word of the prefix may name the team. */
    private String teamFrom(PlayerInfo info) {
        if (info == null || info.getTeam() == null) return null;
        String prefix = info.getTeam().getPlayerPrefix().getString();
        for (String word : prefix.split("\\s+")) {
            String w = IntelFeed.teamOf(word);
            TeamIntel t = w == null ? null : model.team(w);
            if (t != null) return t.name;
        }
        return null;
    }

    private static GearReader.Seen seen(AbstractClientPlayer p) {
        ItemStack helmet = p.getItemBySlot(EquipmentSlot.HEAD);
        ItemStack chest = p.getItemBySlot(EquipmentSlot.CHEST);
        ItemStack legs = p.getItemBySlot(EquipmentSlot.LEGS);
        ItemStack boots = p.getItemBySlot(EquipmentSlot.FEET);
        ItemStack main = p.getMainHandItem();
        ItemStack off = p.getOffhandItem();
        Map<String, Integer> armour = new HashMap<>();
        for (ItemStack piece : new ItemStack[]{helmet, chest, legs, boots}) {
            for (Map.Entry<String, Integer> e : enchants(piece).entrySet()) {
                armour.merge(e.getKey(), e.getValue(), Math::max);
            }
        }
        return new GearReader.Seen(id(helmet), id(chest), id(legs), id(boots), id(main), id(off), enchants(main),
                armour, p.isInvisible());
    }

    private static String id(ItemStack s) {
        return s == null || s.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
    }

    private static Map<String, Integer> enchants(ItemStack s) {
        if (s == null || s.isEmpty() || s.getEnchantments().isEmpty()) return Map.of();
        ItemEnchantments en = s.getEnchantments();
        Map<String, Integer> out = new HashMap<>();
        for (Holder<Enchantment> h : en.keySet()) {
            String id = h.unwrapKey().map(k -> k.identifier().toString()).orElse("");
            if (!id.isEmpty()) out.put(id, en.getLevel(h));
        }
        return out;
    }

    // =====================================================================================================
    // Beds
    // =====================================================================================================

    private void startBedScan() {
        if (!scanQueue.isEmpty() || mc.player == null) return;
        int r = Math.max(1, scanRadius.intValue() / 16);
        int cx = mc.player.chunkPosition().x();
        int cz = mc.player.chunkPosition().z();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) scanQueue.add(new int[]{cx + dx, cz + dz});
        }
    }

    /** Scans chunks and rescans beds for at most a millisecond a tick, so the search never shows as a stutter. */
    private void processScans(long now) {
        long start = System.nanoTime();
        while (System.nanoTime() - start < SCAN_BUDGET_NANOS) {
            if (!rescan.isEmpty()) {
                Iterator<BlockPos> it = rescan.iterator();
                BlockPos foot = it.next();
                it.remove();
                BlockState state = mc.level.getBlockState(foot);
                if (state.getBlock() instanceof BedBlock bed && state.getValue(BedBlock.PART) == BedPart.FOOT) {
                    measureBed(foot, state, bed, now);
                } else {
                    beds.remove(foot);
                }
                continue;
            }
            int[] c = scanQueue.poll();
            if (c == null) return;
            LevelChunk chunk = mc.level.getChunkSource().getChunk(c[0], c[1], ChunkStatus.FULL, false);
            if (chunk != null) scanChunk(chunk, now);
        }
    }

    private void scanChunk(LevelChunk chunk, long now) {
        double radius = scanRadius.intValue() + 16;
        double px = mc.player.getX(), pz = mc.player.getZ();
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
                        BlockState state = section.getBlockState(x, y, z);
                        if (!(state.getBlock() instanceof BedBlock bed)
                                || state.getValue(BedBlock.PART) != BedPart.FOOT) {
                            continue;
                        }
                        int wx = baseX + x, wy = baseY + y, wz = baseZ + z;
                        if (Math.abs(wx - px) > radius || Math.abs(wz - pz) > radius) continue;
                        measureBed(new BlockPos(wx, wy, wz), state, bed, now);
                    }
                }
            }
        }
    }

    private void measureBed(BlockPos foot, BlockState state, BedBlock bed, long now) {
        Direction facing = state.getValue(BedBlock.FACING);
        BlockPos head = foot.relative(facing);
        DyeColor colour = bed.getColor();
        List<String> teamNames = new ArrayList<>();
        for (TeamIntel t : model.teams()) teamNames.add(t.name);
        String team = IntelFeed.bedTeam("minecraft:" + colour.getName() + "_bed", teamNames);
        if (team == null) return; // a colour no team is named after stays unassigned
        if (!beds.contains(foot)) beds.add(foot);
        BedDefence.Layers layers = BedDefence.measure(foot, head, (x, y, z) -> blockId(x, y, z),
                defenceDepth.intValue());
        model.seeBed(team, foot, layers, now);
        TeamIntel t = model.team(team);
        model.seeBreakTime(team, BedPath.ticks(foot, head, breakCost(t != null && t.yours), COVER_RANGE), now);
    }

    /** What each block costs to mine: with the best tool in your hotbar, or for your own bed with iron tools. */
    private BedPath.Cost breakCost(boolean own) {
        List<ItemStack> tools = new ArrayList<>();
        if (own) {
            for (Item i : List.of(Items.IRON_PICKAXE, Items.IRON_AXE, Items.IRON_SHOVEL, Items.SHEARS)) {
                tools.add(new ItemStack(i));
            }
        } else {
            for (int i = 0; i < 9; i++) tools.add(mc.player.getInventory().getItem(i));
        }
        Map<BlockState, Integer> known = new HashMap<>();
        return (x, y, z) -> {
            BlockPos pos = new BlockPos(x, y, z);
            BlockState s = mc.level.getBlockState(pos);
            if (s.isAir() || s.getBlock() instanceof BedBlock || s.getCollisionShape(mc.level, pos).isEmpty()) return 0;
            return known.computeIfAbsent(s, k -> {
                int least = BreakTime.NEVER;
                for (ItemStack tool : tools) least = Math.min(least, BreakTime.plainTicks(tool, k, pos));
                return least;
            });
        };
    }

    private String blockId(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (mc.level.isOutsideBuildHeight(pos)) return BedDefence.AIR;
        BlockState s = mc.level.getBlockState(pos);
        return s.isAir() ? BedDefence.AIR : BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    private void onBlockChanged(BlockPos pos) {
        for (BlockPos foot : beds) {
            if (Math.abs(pos.getX() - foot.getX()) <= RESCAN_RANGE && Math.abs(pos.getY() - foot.getY()) <= RESCAN_RANGE
                    && Math.abs(pos.getZ() - foot.getZ()) <= RESCAN_RANGE) {
                rescan.add(foot);
            }
        }
    }

    // =====================================================================================================
    // Generator holograms
    // =====================================================================================================

    /** Armour-stand holograms near you: each generator stand takes the stands stacked under it as its lines. */
    private void readHolograms(long now) {
        List<ArmorStand> stands = mc.level.getEntitiesOfClass(ArmorStand.class, mc.player.getBoundingBox().inflate(48),
                a -> !a.isRemoved() && a.getCustomName() != null);
        for (ArmorStand top : stands) {
            List<String> lines = new ArrayList<>();
            lines.add(name(top));
            boolean highest = true; // or each lower line of a hologram would count as another generator
            for (ArmorStand other : stands) {
                if (other == top || Math.abs(other.getX() - top.getX()) >= 0.6
                        || Math.abs(other.getZ() - top.getZ()) >= 0.6) continue;
                double below = top.getY() - other.getY();
                if (below > 0 && below <= 3.5) lines.add(name(other));
                if (below < 0 && below >= -3.5) highest = false;
            }
            if (!highest) continue;
            BedwarsTexts.Hologram h = BedwarsTexts.hologram(lines);
            if (h != null) model.seeGenerator(h, top.blockPosition(), now);
        }
    }

    private static String name(ArmorStand a) {
        Component n = a.getCustomName();
        return n == null ? "" : n.getString();
    }
}
