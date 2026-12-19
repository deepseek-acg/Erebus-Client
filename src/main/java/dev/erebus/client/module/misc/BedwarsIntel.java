package dev.erebus.client.module.misc;

import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.teams.Teams;
import dev.erebus.client.module.misc.bedwars.BedDefence;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts;
import dev.erebus.client.module.misc.bedwars.GearReader;
import dev.erebus.client.module.misc.bedwars.IntelFeed;
import dev.erebus.client.module.misc.bedwars.IntelModel;
import dev.erebus.client.module.misc.bedwars.PlayerIntel;
import dev.erebus.client.module.misc.bedwars.TeamIntel;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.BlockChanges;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Scoreboard;

/**
 * Gathers what the client alone sees of a BedWars1058 match and keeps it in an {@link IntelModel} for the sheet: the
 * sidebar's team and next-event lines, chat events, the players in view with their gear, the beds found in loaded
 * chunks with their defence layers, and the generator holograms. Nothing comes from the server beyond the normal
 * client packets, and nothing is guessed: a line or a colour the client doesn't recognise is skipped. A world change
 * resets the model so a past match never shows. The sheet screen is opened with its own key.
 */
public final class BedwarsIntel extends Module {
    private static final int SIDEBAR_EVERY = 20;
    private static final int PLAYERS_EVERY = 10;
    private static final int TAB_EVERY = 40;
    private static final int HOLOGRAMS_EVERY = 40;
    private static final int BED_SCAN_EVERY = 100;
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
    /** Chunks left to look through for beds in the current pass, as {chunkX, chunkZ}. */
    private final Deque<int[]> scanQueue = new ArrayDeque<>();
    /** Feet of the beds found, rescanned when a block near them changes. */
    private final List<BlockPos> beds = new ArrayList<>();
    private final Set<BlockPos> rescan = new LinkedHashSet<>();

    public BedwarsIntel() {
        super("Bedwars Intel", "Gathers what the client sees of a BedWars1058 match (sidebar, chat, players, beds, "
                + "generators) and shows it as a live sheet with each team's threat and suggested moves.",
                Category.MISC);
        instance = this;
        group("Scan");
        scanRadius = add(new NumberSetting("Scan radius", "How far around you beds and players are looked for, in "
                + "blocks.", 128, 32, 256, 16).unit(" blocks"));
        defenceDepth = add(new NumberSetting("Defence depth", "How many block layers around a bed are measured.",
                4, 1, 8, 1).unit(" layers"));
        forgetAfter = add(new NumberSetting("Forget after", "Drop facts not seen for this many minutes; 0 never "
                + "forgets.", 0, 0, 60, 1).unit(" min"));
        // the listener lives as long as the client; it only acts while the module is on
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && isEnabled() && model != null) onChat(message.getString());
        });
        BlockChanges.listen((pos, before, after) -> {
            if (isEnabled()) onBlockChanged(pos);
        });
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
    }

    @Override
    protected void onDisable() {
        model = null;
        scanQueue.clear();
        beds.clear();
        rescan.clear();
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || model == null) return;
        long now = System.currentTimeMillis();
        if (level != mc.level) { // a new world or server is a new match: nothing from the old one may show
            level = mc.level;
            model.reset();
            scanQueue.clear();
            beds.clear();
            rescan.clear();
        }
        ticks++;
        if (ticks % SIDEBAR_EVERY == 0) readSidebar(now);
        if (ticks % TAB_EVERY == 0) readTabList(now);
        if (ticks % PLAYERS_EVERY == 0) readPlayers(now);
        if (ticks % HOLOGRAMS_EVERY == 0) readHolograms(now);
        if (ticks % BED_SCAN_EVERY == 0) startBedScan();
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
            for (PlayerInfo info : mc.getConnection().getListedOnlinePlayers()) {
                names.add(info.getProfile().name());
            }
        }
        String self = mc.player == null ? null : mc.player.getGameProfile().name();
        if (self != null && !self.isEmpty()) names.add(self);
        BedwarsTexts.Event e = BedwarsTexts.chat(BedwarsTexts.selfLine(line, self), names);
        if (e != null) model.apply(e, System.currentTimeMillis());
    }

    private void readSidebar(long now) {
        Scoreboard sb = mc.level.getScoreboard();
        Objective sidebar = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (sidebar == null) return;
        List<PlayerScoreEntry> entries = new ArrayList<>(sb.listPlayerScores(sidebar));
        entries.sort(Comparator.comparingInt(PlayerScoreEntry::value).reversed());
        for (PlayerScoreEntry entry : entries) {
            String line = entry.ownerName().getString();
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
        String name = p.getName().getString();
        PlayerIntel old = model.player(name);
        Vec3 prevPos = old == null || old.pos == null ? null : old.pos.value();
        long prevAt = old == null || old.pos == null ? 0 : old.pos.seenAt();
        GearReader.Gear previous = old == null || old.gear == null ? null : old.gear.value();
        GearReader.Seen worn = seen(p);
        GearReader.Gear gear = GearReader.read(worn, previous);
        Vec3 pos = p.position();
        model.seePlayer(name, teamName == null ? teamOf(p) : teamName, worn, gear, pos, p.getYRot(),
                p.getHealth(), now);
        if (prevPos != null) {
            model.observeMovement(name, prevPos, prevAt, pos, now, p.isCrouching(), p.isSprinting());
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
        int cx = mc.player.chunkPosition().x;
        int cz = mc.player.chunkPosition().z;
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
            for (ArmorStand under : stands) {
                if (under == top) continue;
                if (Math.abs(under.getX() - top.getX()) < 0.6 && Math.abs(under.getZ() - top.getZ()) < 0.6
                        && under.getY() < top.getY() && top.getY() - under.getY() <= 3.5) {
                    lines.add(name(under));
                }
            }
            BedwarsTexts.Hologram h = BedwarsTexts.hologram(lines);
            if (h != null) model.seeGenerator(h, top.blockPosition(), now);
        }
    }

    private static String name(ArmorStand a) {
        Component n = a.getCustomName();
        return n == null ? "" : n.getString();
    }
}
