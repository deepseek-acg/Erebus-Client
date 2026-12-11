package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.mixin.KeyMappingAccess;
import dev.erebus.client.mixin.MinecraftAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.crystal.WeaponMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Hits with your weapon at a spear's reach. When your attack click would miss someone just past your weapon's reach,
 * the hotbar is turned to a spear for the game's crosshair pick, then the weapon's number key goes down in the same
 * input step as the click, so the weapon hits whoever the spear's pick found.
 *
 * <p>Why that works ({@code Minecraft.tick}): every tick the game picks what the crosshair is on with the item in hand
 * ({@code LocalPlayer.raycastHitResult}: a spear picks at its own attack range, 4.5 blocks plus a small margin, longer
 * while you move forward, where anything else picks at 3), and only then handles the number keys and the attack click.
 * {@code Minecraft.startAttack} attacks whatever was picked, checking range only against the attack range of the item
 * in hand, which a sword, an axe or a mace doesn't have. The server allows a hit up to three blocks past the reach of the
 * item in hand ({@code ServerGamePacketListenerImpl.handleInteract}), 6 blocks for a sword, so the spear's pick is
 * well inside it.
 *
 * <p>What the server sees: the spear's slot (sent as the game's tick checks the held slot, after the pick), then the
 * weapon's slot and the attack, all in one tick's packets. It never runs a tick with the spear in hand, which is when it
 * would re-read the held item's attack damage and restart the attack charge ({@code LivingEntity.detectEquipmentUpdates},
 * {@code Player.tick}), so the hit has the weapon's damage, charge, crit and enchantments, and your client's charge bar is
 * untouched too.
 *
 * <p>Real input: the spear is picked the way the scroll wheel does it (the wheel sets the slot the moment it turns,
 * before the pick, where a number key would only be handled after it), the weapon by its number key, and the attack
 * click is your own (or a click module's). With Auto Mace on, its smashes get the same reach (With Auto Mace), for a
 * fall the plain reach wouldn't catch.
 */
public final class SpearSwap extends Module {
    private static SpearSwap instance;

    private final BoolSetting anyItem;
    private final BoolSetting playersOnly;
    private final BoolSetting withMace;

    /** Whether this module took the hands this tick; they are given back at the start of the next. */
    private boolean claimed;
    private int swaps;
    /** Why it isn't swapping right now (shown in the module list) or null. */
    private String why;

    public SpearSwap() {
        super("Spear Swap", "Hits with your weapon at a spear's reach: when your click would miss someone just past your "
                + "weapon's reach, the game's crosshair pick is made with a spear from your hotbar, and your weapon's number "
                + "key goes down in the same input step as the click. The hit keeps your weapon's damage, charge and "
                + "enchantments. Also gives Auto Mace's smashes the spear's reach.", Category.COMBAT);
        instance = this;
        group("Swap");
        anyItem = add(new BoolSetting("Any item", "Swap for a click with anything in hand. Off: only with a sword, an axe, "
                + "a mace or a trident.", false));
        playersOnly = add(new BoolSetting("Players only", "Only for a click on a player. Off: mobs too.", false));
        withMace = add(new BoolSetting("With Auto Mace", "Let Auto Mace's smash use the spear's reach the same way: the "
                + "spear for the pick, then the mace's key and the click. Only for a fall that would otherwise miss: when "
                + "the plain reach has them a tick or two later, the smash waits for it.", true));
    }

    @Override
    public String modernOnly() {
        return "The spear is a 1.21 item: a 1.8 server has no spear to pick with.";
    }

    @Override
    public String warning() {
        return "It relies on the game picking your target with the item in hand before it handles the hotbar keys: a server "
                + "that checks your reach strictly against the item you hit with may refuse these hits.";
    }

    @Override
    protected void onEnable() {
        swaps = 0;
        why = null;
        claimed = false;
    }

    @Override
    protected void onDisable() {
        if (claimed) InputLock.release(this);
        claimed = false;
    }

    @Override
    public String suffix() {
        if (why != null) return why;
        return swaps == 0 ? null : swaps + (swaps == 1 ? " swap" : " swaps");
    }

    @Override
    public void onPreTick() {
        if (claimed) {
            InputLock.release(this); // last tick's swap is long done: the weapon has been back in hand since its input step
            claimed = false;
        }
        if (mc.player == null || mc.level == null) return;
        int queued = ((KeyMappingAccess) mc.options.keyAttack).erebus$clickCount();
        if (queued == 0) return; // nothing to swap for until an attack click is waiting
        if (!free()) return;
        ItemStack held = mc.player.getMainHandItem();
        if (WeaponMath.spear(held)) {
            why = null; // a spear in hand already picks at its own reach
            return;
        }
        if (!anyItem.get() && !weapon(held)) {
            why = null;
            return;
        }
        int spear = spearSlot();
        if (spear < 0) {
            why = "no spear";
            return;
        }
        if (mc.player.raycastHitResult(1f, camera()) instanceof EntityHitResult) {
            why = null; // the click reaches someone with the weapon as it is
            return;
        }
        EntityHitResult far = pickWith(mc.player.getInventory().getItem(spear));
        if (far == null || !target(far.getEntity())) return;
        int weaponSlot = InputSim.selectedSlot();
        if (!InputSim.slotKeyBound(weaponSlot)) {
            why = "bind hotbar " + (weaponSlot + 1); // scrolled back to, it would be in hand before the pick
            return;
        }
        if (!InputLock.tryClaim(this)) {
            why = hands();
            return;
        }
        claimed = true;
        InputSim.scrollTo(spear); // in hand for this tick's pick
        InputSim.selectSlot(weaponSlot); // and the weapon back by its key, handled before the click
        swaps++;
        why = null;
    }

    /** Whether the hands, the screen and the attack are free for a swap right now. */
    private boolean free() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return blocked("menu open");
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) return blocked(null);
        if (Freecam.active() != null) return blocked("freecam");
        if (mc.player.hasInfiniteMaterials()) return blocked("creative"); // the number keys there can load a saved hotbar
        // the game drops the click in these cases (an item in use, the miss cooldown): the spear would then reach the
        // server on its own and stay in hand for a tick, which costs the weapon's charge
        if (mc.player.isUsingItem()) return blocked(null);
        if (((MinecraftAccess) mc).erebus$missTime() > 0) return blocked(null);
        if (InputLock.heldByOther(this)) return blocked(hands());
        return true;
    }

    /** Whether a click with this in hand is a hit worth a spear's reach: a sword, an axe, a mace, a trident. */
    private static boolean weapon(ItemStack s) {
        return s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(Items.MACE) || s.is(Items.TRIDENT);
    }

    /** Whether the spear's pick found someone to hit: alive, a player or (unless Players only) a mob, never a friend. */
    private boolean target(Entity e) {
        if (!(e instanceof LivingEntity le) || !le.isAlive() || le == mc.player) return false;
        if (le instanceof Player p) return !p.isSpectator() && !TriggerBot.spared(p);
        return !playersOnly.get();
    }

    private String hands() {
        String holder = InputLock.holderName();
        return holder == null ? "hands busy" : holder + " has the hands";
    }

    private boolean blocked(String reason) {
        why = reason;
        return false;
    }

    // =====================================================================================================
    // Shared with Auto Mace
    // =====================================================================================================

    /**
     * For Auto Mace: the hotbar slot of a spear its smash may be picked with, or -1 when Spear Swap is off, With Auto
     * Mace is off, a spear is already in hand (it picks at its own reach), the hotbar has none, or the player is in
     * creative (where a number key can load a saved hotbar, so the mace key can't follow the scroll).
     */
    public static int maceSpear() {
        SpearSwap s = instance;
        if (s == null || !s.isEnabled() || !s.withMace.get() || mc.player == null) return -1;
        if (mc.player.hasInfiniteMaterials() || WeaponMath.spear(mc.player.getMainHandItem())) return -1;
        if (((MinecraftAccess) mc).erebus$missTime() > 0) return -1;
        return spearSlot();
    }

    /**
     * For Attribute Swap: whether an attack click now is a hit with the weapon in hand, at its own reach or (by this
     * module's swap) at a spear's, on someone this module would hit. Attribute Swap then leaves the click alone rather
     * than turning it into a jab; a click that reaches nobody is still its lunge. False when this module is off.
     */
    public static boolean takesClick() {
        SpearSwap s = instance;
        if (s == null || !s.isEnabled() || mc.player == null || mc.level == null) return false;
        ItemStack held = mc.player.getMainHandItem();
        if (WeaponMath.spear(held) || (!s.anyItem.get() && !weapon(held))) return false;
        if (mc.player.raycastHitResult(1f, camera()) instanceof EntityHitResult near) return s.target(near.getEntity());
        int spear = spearSlot();
        if (spear < 0 || mc.player.hasInfiniteMaterials() || !InputSim.slotKeyBound(InputSim.selectedSlot())) return false;
        EntityHitResult far = pickWith(mc.player.getInventory().getItem(spear));
        return far != null && s.target(far.getEntity());
    }

    /** Counts a swap Auto Mace made for its smash, for the module list. */
    public static void noteSwap() {
        if (instance != null) instance.swaps++;
    }

    /** The first spear in the hotbar, or -1. Every spear has the same attack range, so any one picks as far. */
    public static int spearSlot() {
        if (mc.player == null) return -1;
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (s.has(DataComponents.ATTACK_RANGE)) return i;
        }
        return -1;
    }

    /**
     * The entity this tick's crosshair pick would find with {@code item} in hand, or null: what {@code
     * LocalPlayer.raycastHitResult} does for an item with an attack range ({@code AttackRange.getClosesetHit}, from the
     * camera, at the end of last tick's movement), so with that item scrolled to before the pick, the game finds the same
     * one. Null when its ray stops on a block first or finds nobody, where the game falls back to the plain pick.
     */
    public static EntityHitResult pickWith(ItemStack item) {
        AttackRange r = item.get(DataComponents.ATTACK_RANGE);
        if (r == null || mc.player == null) return null;
        HitResult h = r.getClosesetHit(camera(), 1f, EntitySelector.CAN_BE_PICKED);
        return h instanceof EntityHitResult e ? e : null;
    }

    /**
     * How far an item with this attack range picks right now: its reach for your game mode, its hitbox margin, and the
     * part of your movement along your look, which {@code ProjectileUtil.getHitEntitiesAlong} adds to the end of the ray.
     */
    public static double reach(AttackRange r) {
        Entity cam = camera();
        return r.effectiveMaxRange(cam) + r.hitboxMargin() + Math.max(0, cam.getKnownMovement().dot(cam.getHeadLookAngle()));
    }

    private static Entity camera() {
        return mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player;
    }
}
