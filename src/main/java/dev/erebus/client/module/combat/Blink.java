package dev.erebus.client.module.combat;

import com.mojang.authlib.GameProfile;
import dev.erebus.client.input.InboundGate;
import dev.erebus.client.input.PacketGate;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.combat.blink.BlinkMath;
import dev.erebus.client.render.Visuals;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Chokes the packets you send to the server while enabled, so to everyone else you stand still and then jump to where
 * you are when it lets go. Based on Vape's Blink docs.
 *
 * <ul>
 *   <li><b>Direction</b>: Outgoing Only chokes what you send; you still see the world move. Bi-directional also holds
 *   what the server sends, through {@link InboundGate}, so the world around you freezes until Blink lets go and then
 *   catches up in order.</li>
 *   <li><b>Type</b>: All holds every play packet but keepalive replies (movement, actions, tick ends, slot changes,
 *   containers, chat and the latency replies anticheats use), so the server sees one lag spike. Movement Only holds
 *   only position packets; attacks, clicks and the rest still go out, from the position the server last saw. That is
 *   what anticheats look for, which is why Vape's docs put a warning on it.</li>
 *   <li><b>Breadcrumbs</b> draws the path from where you were when Blink started (or last sent) to where you are.</li>
 *   <li><b>Spawn Fake</b> puts a copy of you, visible only to you, where the server still thinks you are.</li>
 *   <li><b>Auto Send</b> lets everything go once <b>Send Threshold</b> outgoing packets are waiting, then keeps
 *   blinking from there.</li>
 * </ul>
 *
 * <p>Everything held goes out in order when Blink is turned off. A server teleport, respawn, world change or
 * disconnect drops the held packets (the gate does that, so nothing about the old place goes out after a teleport);
 * Blink then starts again from where you are. Leaving the world turns Blink off. Keepalive replies are never held, so
 * a long blink cannot time the connection out, but the server may still set you back once it receives a long path at
 * once.
 *
 * <p>Hidden until the terminal command <code>unlock</code>, like the other packet modules.
 */
public final class Blink extends Module {
    /** How far ahead each tick's hold refresh reaches; a client that stalls longer lets go on its own. */
    private static final long HOLD_REFRESH_NANOS = 2_000_000_000L;
    /** Most breadcrumb points kept; older ones are dropped from the start of the path. */
    private static final int MAX_CRUMBS = 2400;
    /** Entity id of the fake; negative so it can never collide with a server id. */
    private static final int FAKE_ID = -0x0B11C;

    private final ModeSetting direction;
    private final ModeSetting type;
    private final BoolSetting breadcrumbs;
    private final ColorSetting crumbColor;
    private final BoolSetting spawnFake;
    private final BoolSetting autoSend;
    private final NumberSetting sendThreshold;

    private final List<Vec3> crumbs = new ArrayList<>();
    private RemotePlayer fake;
    private long gateGeneration;

    public Blink() {
        super("Blink", "Chokes the packets you send to the server while enabled, so you look like you are teleporting "
                + "around. Everything held goes out in order when you turn it off.", Category.COMBAT);
        hide();
        group("General");
        direction = add(new ModeSetting("Direction", "Outgoing Only: only choke outgoing packets; you see your "
                + "opponents move, they do not see you. Bi-directional: also hold incoming packets; you see no server "
                + "updates around you until Blink lets go.", "Outgoing Only", "Outgoing Only", "Bi-directional"));
        type = add(new ModeSetting("Type", "All: choke every packet (movement, actions, chat, latency replies; "
                + "keepalives still pass). Movement Only: choke only movement. Attacks and clicks then go out from "
                + "your old position, which anticheats flag.", "All", "All", "Movement Only"));
        group("Visuals");
        breadcrumbs = add(new BoolSetting("Breadcrumbs", "Draw the path from where you were when Blink started to "
                + "where you are now.", true));
        crumbColor = add(new ColorSetting("Breadcrumb color", "Color of the breadcrumb trail.", 0xFFB388FF)
                .visibleWhen(breadcrumbs::get));
        spawnFake = add(new BoolSetting("Spawn Fake", "Show a copy of yourself, visible only to you, where you were "
                + "when Blink started.", true));
        group("Auto Send");
        autoSend = add(new BoolSetting("Auto Send", "Let every held packet go once Send Threshold packets are "
                + "waiting, then keep blinking.", false));
        sendThreshold = add(new NumberSetting("Send Threshold", "How many outgoing packets must be waiting before "
                + "Auto Send lets them go.", 60, 2, 1000, 1).unit(" packets").visibleWhen(autoSend::get));
    }

    @Override
    protected void onEnable() {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) {
            setEnabled(false);
            return;
        }
        startSegment();
        refreshHolds();
    }

    @Override
    protected void onDisable() {
        // Outgoing first: the server gets your path before the client applies what it said meanwhile.
        PacketGate.release(this);
        InboundGate.release(this);
        removeFake();
        crumbs.clear();
    }

    @Override
    public String suffix() {
        int out = PacketGate.pending();
        if (!bidirectional()) return String.format(Locale.ROOT, "%d", out);
        return String.format(Locale.ROOT, "%d / %d", out, InboundGate.pending());
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) {
            setEnabled(false);
            return;
        }
        if (PacketGate.resetGeneration() != gateGeneration) {
            // The gate dropped the held packets (teleport, respawn, world change): blink on from here.
            startSegment();
        }
        if (autoSend.get() && BlinkMath.shouldSend(PacketGate.pending(), sendThreshold.get())) {
            PacketGate.release(this);
            InboundGate.release(this);
            startSegment();
        }
        refreshHolds();
        // A world change can leave the fake in the old level; put it back in the current one.
        if (spawnFake.get() && (fake == null || fake.level() != mc.level || fake.isRemoved())) {
            spawnFake(crumbs.isEmpty() ? mc.player.position() : crumbs.get(0));
        } else if (!spawnFake.get()) {
            removeFake();
        }
        if (breadcrumbs.get()) {
            Vec3 at = mc.player.position();
            if (crumbs.isEmpty() || crumbs.get(crumbs.size() - 1).distanceToSqr(at) > 1e-4) crumbs.add(at);
            while (crumbs.size() > MAX_CRUMBS) crumbs.remove(1);
        }
    }

    @Override
    public void onRenderWorld(WorldRender ctx) {
        if (!breadcrumbs.get() || crumbs.isEmpty() || mc.player == null) return;
        int color = crumbColor.get();
        Vec3 start = crumbs.get(0);
        // The spot the server still has you at.
        AABB box = mc.player.getDimensions(mc.player.getPose()).makeBoundingBox(start);
        Gizmos.cuboid(box, GizmoStyle.stroke(Visuals.fade(color, 0.8f), 1.5f));
        Vec3 prev = start;
        for (int i = 1; i < crumbs.size(); i++) {
            Vec3 p = crumbs.get(i);
            Gizmos.line(prev.add(0, 0.05, 0), p.add(0, 0.05, 0), color, 2f);
            prev = p;
        }
        Gizmos.line(prev.add(0, 0.05, 0), mc.player.position().add(0, 0.05, 0), color, 2f);
    }

    private boolean bidirectional() {
        return direction.is("Bi-directional");
    }

    /** Holds outgoing (and in Bi-directional, incoming) packets for another refresh period. */
    private void refreshHolds() {
        PacketGate.Scope scope = type.is("Movement Only") ? PacketGate.Scope.MOVEMENT : PacketGate.Scope.ALL;
        PacketGate.hold(this, HOLD_REFRESH_NANOS, false, scope);
        if (bidirectional()) {
            InboundGate.hold(this, System.nanoTime() + HOLD_REFRESH_NANOS);
        } else if (InboundGate.holding(this)) {
            InboundGate.release(this);
        }
        gateGeneration = PacketGate.resetGeneration();
    }

    /** Starts a new blink segment at the current position: new trail, fake moved here. */
    private void startSegment() {
        crumbs.clear();
        if (mc.player == null) return;
        crumbs.add(mc.player.position());
        removeFake();
        if (spawnFake.get()) spawnFake(mc.player.position());
    }

    private void spawnFake(Vec3 at) {
        removeFake();
        if (mc.player == null || mc.level == null) return;
        GameProfile profile = new GameProfile(UUID.randomUUID(), mc.player.getGameProfile().name());
        PlayerSkin skin = mc.player.getSkin();
        RemotePlayer copy = new RemotePlayer(mc.level, profile) {
            @Override
            public PlayerSkin getSkin() {
                return skin;
            }
        };
        copy.setId(FAKE_ID);
        copy.snapTo(at.x, at.y, at.z, mc.player.getYRot(), mc.player.getXRot());
        copy.setYHeadRot(mc.player.getYHeadRot());
        copy.yBodyRot = mc.player.yBodyRot;
        copy.setPose(mc.player.getPose());
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            copy.setItemSlot(slot, mc.player.getItemBySlot(slot).copy());
        }
        mc.level.addEntity(copy);
        fake = copy;
    }

    private void removeFake() {
        if (fake == null) return;
        if (mc.level != null && fake.level() == mc.level && !fake.isRemoved()) {
            mc.level.removeEntity(fake.getId(), Entity.RemovalReason.DISCARDED);
        }
        fake = null;
    }
}
