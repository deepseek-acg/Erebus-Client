package dev.erebus.client.gui.bedwars;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.module.misc.bedwars.GearReader;
import dev.erebus.client.module.misc.bedwars.ItemCatalog;
import dev.erebus.client.module.misc.bedwars.PlayerIntel;
import dev.erebus.client.module.misc.bedwars.TeamColors;
import dev.erebus.client.module.misc.bedwars.TeamIntel;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.util.Colors;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Shared look for the Bedwars Intel board: the board's dark command-table palette, small panels and gauges, and
 * item icons drawn from registry ids or from purchase and pickup labels. Team colours come from the teams
 * themselves; everything else is fixed so the board reads the same in every client theme.
 */
public final class IntelGraphics {
    public static final int PANEL = 0xF20C141F;
    public static final int INSET = 0xFF09111B;
    public static final int MAP_BG = 0xFF08111C;
    public static final int MAP_BG_2 = 0xFF0C1828;
    public static final int BORDER = 0x365E7A9E;
    public static final int BORDER_SOFT = 0x22FFFFFF;
    public static final int TEXT = 0xFFEAF2FA;
    public static final int MUTED = 0xFF8A9AB0;
    public static final int FAINT = 0xFF5E7088;
    public static final int ACCENT = 0xFF4FD8E8;
    public static final int ACCENT_2 = 0xFF6AA8FF;
    public static final int GOLD = 0xFFFFC857;
    public static final int DANGER = 0xFFFF5C6C;
    public static final int GOOD = 0xFF5FD38A;
    public static final int WARN = 0xFFF0C24B;
    public static final int TRACK = 0x24FFFFFF;
    public static final int DIAMOND = 0xFF62E4FF;
    public static final int EMERALD = 0xFF4BE08A;

    private static final Map<String, ItemStack> STACKS = new HashMap<>();

    private IntelGraphics() {
    }

    /** The palette colour with a new alpha. */
    public static int alpha(int color, int alpha) {
        return Colors.withAlpha(color, alpha);
    }

    /** An item stack by registry id, or empty when the id is missing or unknown. Cached by id. */
    public static ItemStack stack(String id) {
        if (id == null || id.isEmpty()) return ItemStack.EMPTY;
        ItemStack cached = STACKS.get(id);
        if (cached != null) return cached;
        // Keep the icon cache small: only a handful of items ever show, and a reset is cheaper than unbounded
        // growth if an unusual server sends many custom item names.
        if (STACKS.size() > 512) STACKS.clear();
        ItemStack made = ItemStack.EMPTY;
        try {
            Identifier key = Identifier.tryParse(id);
            if (key != null) {
                Item item = BuiltInRegistries.ITEM.getValue(key);
                if (item != null && item != Items.AIR) made = new ItemStack(item);
            }
        } catch (Throwable ignored) {
            made = ItemStack.EMPTY;
        }
        STACKS.put(id, made);
        return made;
    }

    /** An item icon from a readable label such as "Fire Charge" or "2 Emeralds", or empty when unknown. */
    public static ItemStack iconFor(String label) {
        return stack(ItemCatalog.iconId(label));
    }

    /** The chestplate icon for an armour tier, or empty for leather (which is not shown as a tier icon). */
    public static ItemStack armourIcon(int tier) {
        return stack(switch (tier) {
            case 1 -> "minecraft:chainmail_chestplate";
            case 2 -> "minecraft:iron_chestplate";
            case 3 -> "minecraft:diamond_chestplate";
            default -> "";
        });
    }

    public static ItemStack swordIcon(int tier) {
        return stack(switch (tier) {
            case 1 -> "minecraft:stone_sword";
            case 2 -> "minecraft:iron_sword";
            case 3 -> "minecraft:diamond_sword";
            default -> "";
        });
    }

    /** Draws a 16×16 item icon at (x, y), or nothing for an empty stack. */
    public static void item(Ui ui, ItemStack s, int x, int y) {
        if (s != null && !s.isEmpty()) ui.g.renderItem(s, x, y);
    }

    /** Draws an item icon scaled around its top-left corner. */
    public static void itemScaled(Ui ui, ItemStack s, float x, float y, float scale) {
        if (s == null || s.isEmpty()) return;
        ui.g.pose().pushMatrix();
        ui.g.pose().translate(x, y);
        ui.g.pose().scale(scale, scale);
        ui.g.renderItem(s, 0, 0);
        ui.g.pose().popMatrix();
    }

    /** A small panel with a hairline border. */
    public static void panel(Ui ui, int x, int y, int w, int h, int radius, int fill, int border) {
        Render2D.roundRect(ui.g, x, y, w, h, radius, fill);
        Render2D.roundRectBorder(ui.g, x, y, w, h, radius, border);
    }

    /** A thin rounded gauge: track plus fill clamped to 0..1. */
    public static void bar(Ui ui, int x, int y, int w, int h, double value, int color) {
        double v = Math.max(0, Math.min(1, value));
        int r = Math.max(1, h / 2);
        Render2D.roundRect(ui.g, x, y, w, h, r, TRACK);
        int fw = (int) Math.round(w * v);
        if (fw > 0) Render2D.roundRect(ui.g, x, y, Math.max(h, fw), h, r, color);
    }

    /** A team's colour, falling back to the colour table from its name. */
    public static int team(TeamIntel t) {
        if (t == null) return TeamColors.UNKNOWN;
        return t.color != 0 ? t.color : TeamColors.of(t.name);
    }

    /** The sword a player carries: their best seen tier, else any sword seen in their main hand, else "no sword". */
    public static String swordText(PlayerIntel p, GearReader.Gear g) {
        if (g != null && g.sword() > 0) return GearReader.swordName(g.sword());
        if (p != null && p.worn != null) {
            String main = p.worn.value().mainHand();
            if (!main.isEmpty()) {
                String name = GearReader.itemName(main);
                if (name.endsWith("Sword")) return name.toLowerCase(Locale.ROOT);
            }
        }
        return "no sword";
    }

    /** "Alive", "Respawning", "Dead", "Final kill", "In tab list" or "Unknown". */
    public static String lifeText(PlayerIntel p) {
        if (p.life == null) return p.listed != null ? "In tab list" : "Unknown";
        return switch (p.life.value()) {
            case ALIVE -> "Alive";
            case RESPAWNING -> "Respawning";
            case DEAD -> "Dead";
            case FINAL -> "Final kill";
        };
    }

    public static int lifeColor(PlayerIntel p) {
        if (p.life == null) return MUTED;
        return switch (p.life.value()) {
            case ALIVE -> GOOD;
            case RESPAWNING -> WARN;
            case DEAD -> MUTED;
            case FINAL -> DANGER;
        };
    }

    /** "now", "12s", "3m", "1h": a compact age for dense rows. */
    public static String ageShort(long seenAt, long now) {
        long sec = Math.max(0, (now - seenAt) / 1000);
        if (sec < 2) return "now";
        if (sec < 60) return sec + "s";
        long min = sec / 60;
        if (min < 60) return min + "m";
        return (min / 60) + "h";
    }

    /** "now" for a fresh fact, otherwise "12s ago"; avoids the "now ago" wording. */
    public static String ago(long seenAt, long now) {
        String age = ageShort(seenAt, now);
        return age.equals("now") ? age : age + " ago";
    }
}
