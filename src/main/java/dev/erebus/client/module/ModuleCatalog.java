package dev.erebus.client.module;

import dev.erebus.client.render.font.Icon;

import java.util.HashMap;
import java.util.Map;

/**
 * How the menus tell modules apart: every module's own symbol, and the group a Combat module is listed under. Kept in
 * one place so it is easy to see that no two modules look alike; a test checks that none is missing.
 */
public final class ModuleCatalog {
    private record Look(Icon icon, ModuleGroup group) {
    }

    private static final Map<String, Look> LOOKS = new HashMap<>();
    /** The group the entries below it go in, while the table is being filled. */
    private static ModuleGroup filling;

    static {
        fill(ModuleGroup.CLICKS);
        put("Aim Assist", Icon.AIM);
        put("Silent Aura", Icon.AURA);
        put("Trigger Bot", Icon.HIT_MARKER);
        put("Auto Clicker", Icon.MOUSE);
        put("Auto Clicker (1.8)", Icon.MOUSE); // the other side's Auto Clicker: the two are never listed together
        put("Hit Select", Icon.HOURGLASS);
        put("Auto P-Crit", Icon.CRIT);

        fill(ModuleGroup.KNOCKBACK);
        put("W Tap", Icon.KEY_W);
        put("Sprint Reset", Icon.RESET);
        put("Velocity", Icon.PUSHBACK);

        fill(ModuleGroup.CRYSTALS);
        put("Crystal Aura", Icon.CRYSTAL);
        put("Auto Hit Crystal", Icon.CRYSTAL_HIT);
        put("Anchor Aura", Icon.ANCHOR);
        put("Safe Anchor", Icon.ANCHOR_SAFE);
        put("CPvP Tweaks", Icon.WRENCH);

        fill(ModuleGroup.WEAPONS);
        put("Auto Mace", Icon.MACE);
        put("Auto Stun Slam", Icon.SLAM);
        put("Shield Nuker", Icon.SHIELD_NUKE);
        put("Shield Breaker", Icon.SHIELD_SPLIT);
        put("Attribute Swap", Icon.SWAP);
        put("Spear Swap", Icon.SPEAR);
        put("Wind Jump", Icon.WIND);

        fill(ModuleGroup.DEFENSE);
        put("Auto Totem", Icon.TOTEM);
        put("Anti D-Tap", Icon.DOUBLE_TAP);
        put("Auto Shield", Icon.SHIELD);
        put("Anti Crystal", Icon.CRYSTAL_OFF);
        put("Anti Fireball", Icon.FIREBALL);
        put("Auto Block", Icon.SWORDS);

        fill(ModuleGroup.HEALING);
        put("Auto Pot", Icon.POTION);
        put("Auto Heal", Icon.HEART);
        put("Auto Pearl", Icon.PEARL);
        put("Pearl Catch", Icon.CATCH);
        put("Auto Rod", Icon.ROD);
        put("Auto Web", Icon.WEB_TRAP);
        put("Auto Lava", Icon.LAVA);

        fill(ModuleGroup.PACKETS);
        put("Block Hit", Icon.SWORD);
        put("Hit Flick", Icon.FLICK);
        put("Backtrack", Icon.REWIND);
        put("FakeLag", Icon.SIGNAL);
        put("KnockbackDelay", Icon.SNOWFLAKE);
        put("Blink", Icon.GHOST);

        fill(null); // the other categories are short enough to read whole
        // Blatant: the open-cheat section
        put("HardLock", Icon.LOCK);
        put("Flight", Icon.FLIGHT);
        put("NoFall", Icon.NO_FALL);
        put("Speed", Icon.SPEED);
        put("HighJump", Icon.HIGH_JUMP);
        put("Auto MLG", Icon.BUCKET);
        put("Block Clutch", Icon.BLOCK_CATCH);
        put("Anti Void", Icon.VOID);
        put("Anti Web", Icon.WEB);
        put("Scaffold", Icon.STAIRS);
        put("Auto Sprint", Icon.BOLT);
        put("Elytra Fly", Icon.WINGS);

        put("Fast Place", Icon.PLACE);
        put("Auto Mend", Icon.ANVIL);
        put("Auto Tool", Icon.PICKAXE);
        put("Inventory Manager", Icon.GRID);
        put("Auto Burrow", Icon.BURROW);
        put("Auto Drain", Icon.DROP);
        put("Anti Fire", Icon.FIRE_OUT);

        put("Player ESP", Icon.PLAYER_BOX);
        put("Bed ESP", Icon.BED);
        put("X-Ray", Icon.ORE);
        put("Trajectories", Icon.ARC_PATH);
        put("Logout Spots", Icon.EXIT);
        put("Freecam", Icon.CAMERA);
        put("Fullbright", Icon.SUN);
        put("Cape", Icon.FLAG);

        put("Map", Icon.MAP);
        put("Seed Cracker", Icon.SEED);

        put("Storage ESP", Icon.CHEST);
        put("Player Blocks", Icon.BRICKS);
        put("Old Chunks", Icon.CHUNKS);
        put("Light Finder", Icon.BULB);
        put("Activity Radar", Icon.PULSE);

        put("Bedwars Intel", Icon.SHEET);
        put("Greyscale", Icon.CONTRAST);
    }

    private ModuleCatalog() {
    }

    private static void fill(ModuleGroup group) {
        filling = group;
    }

    private static void put(String module, Icon icon) {
        LOOKS.put(module, new Look(icon, filling));
    }

    /** The module's symbol, or null for a name the catalog doesn't have. */
    public static Icon icon(String module) {
        Look look = LOOKS.get(module);
        return look == null ? null : look.icon;
    }

    /** The group it is listed under, or null for none. */
    public static ModuleGroup group(String module) {
        Look look = LOOKS.get(module);
        return look == null ? null : look.group;
    }
}
