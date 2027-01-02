package dev.erebus.client.bot;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.module.combat.crystal.ExposureCache;
import dev.erebus.client.module.combat.crystal.FlightModel;
import dev.erebus.client.module.combat.crystal.Latency;
import dev.erebus.client.module.combat.crystal.Lift;
import dev.erebus.client.module.combat.crystal.PlaceRules;
import dev.erebus.client.module.combat.crystal.Protection;
import dev.erebus.client.module.combat.crystal.TargetTrack;
import dev.erebus.client.module.combat.crystal.ThreatSearch;
import dev.erebus.client.module.combat.crystal.ThreatWorld;
import dev.erebus.client.module.combat.crystal.Threats;
import dev.erebus.client.util.Pops;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Takes a {@link Picture} each client tick. It only looks: no keys, no camera, no modules.
 *
 * <p>The two blast searches take turns, one a tick, so their cost is spread out and each number is at most a tick old.
 */
public final class PictureTaker {
    private static final EquipmentSlot[] ARMOR =
            {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private final Minecraft mc = Minecraft.getInstance();
    private final ThreatWorld world = new ThreatWorld();
    private final Latency latency = new Latency();
    private int tick;
    private @Nullable TargetTrack track;
    private Swings swings = new Swings();
    private Danger onMe = Danger.NONE, onThem = Danger.NONE;

    /** Forgets the opponent and everything about them: another fight starts. */
    public void reset() {
        tick = 0;
        latency.reset();
        lose();
    }

    private void lose() {
        track = null;
        swings = new Swings();
        onMe = onThem = Danger.NONE;
    }

    /**
     * Once a tick, in a world.
     *
     * @param foe the opponent, or null while out of sight
     */
    public Picture take(@Nullable Player foe) {
        LocalPlayer p = mc.player;
        tick++;
        int ping = ping(p);
        latency.seedPing(ping);
        if (foe == null || foe.isRemoved() || !foe.isAlive() || !p.isAlive()) {
            lose();
            return new Picture(tick, me(p, ping), null, onMe, onThem);
        }
        boolean met = track == null || track.entity() != foe;
        if (met) {
            lose(); // what was seen of somebody else says nothing about them
            track = new TargetTrack(foe);
        }
        track.update(tick, latency);
        swings.tick(tick, foe.isSwinging(), dev.erebus.client.util.Swings.ticks(foe), foe.getMainHandItem().getItem());
        // someone who just came into sight is looked at from both sides at once
        if (met || tick % 2 == 0) {
            onMe = search(foe, track.serverFeet(), p, p.position(), p.getDeltaMovement(), p.onGround(),
                    Protection.of(p, -1, false));
        }
        if (met || tick % 2 != 0) {
            onThem = search(p, p.position(), foe, track.serverFeet(), nextMove(track), track.onGround(),
                    track.protection());
        }
        return new Picture(tick, me(p, ping), them(foe), onMe, onThem);
    }

    /** What moves them next tick: the track has their last move, which drag and gravity still change in the air. */
    private static Vec3 nextMove(TargetTrack t) {
        Vec3 v = t.serverVelocity();
        return t.onGround() ? v : new Vec3(v.x * FlightModel.AIR_DRAG_H, (v.y - FlightModel.GRAVITY)
                * FlightModel.AIR_DRAG_Y, v.z * FlightModel.AIR_DRAG_H);
    }

    private Danger search(Player by, Vec3 from, Player on, Vec3 feet, Vec3 velocity, boolean onGround, Protection p) {
        Vec3 eye = from.add(0, by.getEyeHeight(), 0);
        AABB box = on.getBoundingBox().move(feet.subtract(on.position()));
        world.begin(by.level(), eye, on);
        Threats asIs = ThreatSearch.search(world, eye, feet, box, p, ExposureCache.RAY_BUDGET);
        Vec3 up = p.immune() ? null : Lift.soon(eye, box, feet, velocity, onGround, p.knockbackResistance(),
                PlaceRules.floor(by.level()), point -> world.sees(eye, point, null));
        if (up == null) return new Danger(asIs, Threats.NONE);
        return new Danger(asIs, ThreatSearch.search(world, eye, up, box.move(up.subtract(feet)), p,
                ExposureCache.RAY_BUDGET));
    }

    private Picture.Me me(LocalPlayer p, int ping) {
        return new Picture.Me(p.getHealth(), p.getAbsorptionAmount(), armorLeft(p), p.position(), p.getDeltaMovement(),
                p.onGround(), supplies(p), ping, InputLock.holderName(), mc.gui.screen() != null,
                p.getAttackStrengthScale(0));
    }

    private Picture.Them them(Player foe) {
        return new Picture.Them(foe.getHealth(), foe.getAbsorptionAmount(), armorLeft(foe), track.serverFeet(),
                track.serverVelocity(), track.onGround(), track.inHole(), track.protection().totem(), foe.isUsingItem(),
                Pops.count(foe), swings.charge(tick, foe.getAttributeValue(Attributes.ATTACK_SPEED)));
    }

    private int ping(LocalPlayer p) {
        PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(p.getUUID());
        return info == null ? 0 : info.getLatency();
    }

    private static float armorLeft(LivingEntity e) {
        float least = 1;
        for (EquipmentSlot slot : ARMOR) {
            ItemStack s = e.getItemBySlot(slot);
            if (s.isEmpty()) return 0;
            if (s.isDamageableItem()) least = Math.min(least, 1 - s.getDamageValue() / (float) s.getMaxDamage());
        }
        return least;
    }

    private static Supplies supplies(Player p) {
        Inventory inv = p.getInventory();
        List<Supplies.Stack> hotbar = new ArrayList<>(), rest = new ArrayList<>();
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            (i < Inventory.getSelectionSize() ? hotbar : rest).add(stack(inv.getItem(i)));
        }
        return Supplies.of(hotbar, rest, stack(p.getOffhandItem()));
    }

    private static Supplies.Stack stack(ItemStack s) {
        return new Supplies.Stack(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), s.getCount());
    }
}
