package dev.erebus.client.module.render;

import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.render.trajectory.ProjectilePath;
import dev.erebus.client.render.Visuals;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FluidState;

import java.util.Arrays;
import java.util.List;

/**
 * Draws where the projectile in your hand will fly, following your view every frame. Bows (the arc grows as the
 * string is drawn), crossbows loaded with arrows, tridents being charged, ender pearls, snowballs, eggs, splash and
 * lingering potions, experience bottles and wind charges are covered. The flight is simulated tick by tick with the
 * game's gravity, drag (including water) and the thrower's own movement, and it stops at the first block or mob in
 * the way.
 */
public final class Trajectory extends Module {
    /**
     * A projectile ready (or, dimmed, previewed) in the player's hands. {@code carries} is whether the thrower's own
     * movement is added to the launch: everything thrown through {@code Projectile.shootFromRotation}, not a crossbow.
     */
    private record Shot(ProjectilePath.Kind kind, double speed, float pitchOffset, boolean preview, String label,
                        boolean carries) {
        Shot(ProjectilePath.Kind kind, double speed, float pitchOffset, boolean preview, String label) {
            this(kind, speed, pitchOffset, preview, label, true);
        }
    }

    /** How far around an entity's box a projectile can still hit it (its largest margin). */
    private static final double ENTITY_MAX_MARGIN = 0.3;
    private static final int RING_SEGMENTS = 24;
    /** A full draw's arrow speed: power times 3 (MC BowItem.java:41). */
    private static final double BOW_SPEED = 3;
    /** A release below this power shoots nothing (MC BowItem.java:36). */
    private static final double BOW_MIN_POWER = 0.1;
    /** MC CrossbowItem.java:43 (ARROW_POWER). */
    private static final double CROSSBOW_SPEED = 3.15;
    /** MC TridentItem.java:81. */
    private static final double TRIDENT_SPEED = 2.5;
    /** A trident let go sooner than this many ticks into the charge isn't thrown (MC TridentItem.java:65). */
    private static final int TRIDENT_MIN_TICKS = 10;

    private final ColorSetting color;
    private final NumberSetting width;
    private final NumberSetting length;
    private final BoolSetting throughWalls;
    private final BoolSetting impactMarker;
    private final BoolSetting entityHits;
    private final BoolSetting preview;

    public Trajectory() {
        super("Trajectory", "Draws where the projectile in your hand will fly, following your view: bows, crossbows "
                + "loaded with arrows, tridents, ender pearls, snowballs, eggs, potions, experience bottles and wind "
                + "charges. The arc follows the shot to the impact (or as far as Length allows), with a marker where it "
                + "lands.", Category.RENDER);
        group("Line");
        color = add(new ColorSetting("Color", 0xFF7CE7FF));
        width = add(new NumberSetting("Line width", "Thickness of the arc.", 2, 0.5, 5, 0.5));
        length = add(new NumberSetting("Length", "How many ticks of flight to draw (20 ticks = one second).", 100, 20, 200, 5)
                .unit(" ticks"));
        throughWalls = add(new BoolSetting("Through walls", "Draw the arc over blocks, so it stays visible anywhere.", true));
        group("Impact");
        impactMarker = add(new BoolSetting("Impact marker", "Mark where the projectile would land.", true));
        entityHits = add(new BoolSetting("Entity hits", "Stop the arc at the first player or mob in the way, where they "
                + "stand now, instead of at the block behind them.", true));
        group("When");
        preview = add(new BoolSetting("Preview before ready", "While a bow, crossbow or trident is held but not drawn, "
                + "loaded or thrown yet, show its full-strength arc, dimmed, so you can line the shot up early.", true));
    }

    @Override
    public void onRenderWorld(WorldRender ctx) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || p.isDeadOrDying()) return;
        // the detached camera is not where the throw would come from: the hand and its arc are hidden with it
        if (Freecam.active() != null) return;
        Shot shot = heldShot();
        if (shot == null) return;

        float partial = ctx.partialTick();
        Vec3 eye = p.getEyePosition(partial).add(0, -shot.kind().spawnDrop, 0);
        // the server adds the movement of our last move packet; the position change is that movement. A crossbow's
        // arrow doesn't get it (MC CrossbowItem.java:122 shoots along the view vector with Projectile.shoot)
        double mx = 0, my = 0, mz = 0;
        if (shot.carries()) {
            mx = p.getX() - p.xo;
            my = p.getY() - p.yo;
            mz = p.getZ() - p.zo;
        }
        double[] velocity = ProjectilePath.launch(p.getViewYRot(partial), p.getViewXRot(partial), shot.pitchOffset(),
                shot.speed(), mx, my, mz, p.onGround());
        ArcWorld world = new ArcWorld();
        ProjectilePath.Flight flight = ProjectilePath.fly(eye.x, eye.y, eye.z, velocity, length.intValue(),
                shot.kind(), world);

        double[] path = flight.path();
        Direction face = flight.landed() ? world.face : null;
        double[] atEntity = entityHit(flight);
        if (atEntity != null) {
            path = atEntity;
            face = null;
        }
        draw(path, shot.preview());
        if (impactMarker.get() && (flight.landed() || atEntity != null)) {
            marker(point(path, path.length / 3 - 1), face, shot.preview());
        }
    }

    @Override
    public String suffix() {
        Shot shot = heldShot();
        return shot == null ? null : shot.label();
    }

    // =====================================================================================================
    // What is in the hands
    // =====================================================================================================

    /**
     * The projectile a use click would throw, in the order the game uses: the item being used (a drawn bow or a
     * charged trident), then the main hand, then the off hand. A held launcher that isn't ready yet gets a dimmed
     * preview instead, so the shot can be lined up before drawing or loading it.
     */
    private Shot heldShot() {
        LocalPlayer p = mc.player;
        if (p == null) return null;
        ItemStack using = p.isUsingItem() ? p.getUseItem() : ItemStack.EMPTY;
        if (using.getItem() instanceof BowItem) {
            double power = BowItem.getPowerForTime(p.getTicksUsingItem());
            // the first ticks of a draw shoot nothing if let go: until they would, it is still the preview
            if (power < BOW_MIN_POWER) return preview.get() ? preview(using) : null;
            return new Shot(ProjectilePath.Kind.ARROW, power * BOW_SPEED, 0, false, "bow");
        }
        if (using.is(Items.TRIDENT)) {
            if (riptide(using)) return null;
            // a trident let go too early isn't thrown: dimmed until the charge is long enough
            boolean early = p.getTicksUsingItem() < TRIDENT_MIN_TICKS;
            if (early && !preview.get()) return null;
            return new Shot(ProjectilePath.Kind.TRIDENT, TRIDENT_SPEED, 0, early, "trident");
        }

        ItemStack main = p.getMainHandItem();
        ItemStack off = p.getOffhandItem();
        Shot shot = ready(main);
        if (shot == null && preview.get()) shot = preview(main);
        // a main-hand launcher takes the use click even when it isn't ready, so the off hand wouldn't be thrown
        if (shot == null && !launcher(main)) {
            shot = ready(off);
            if (shot == null && preview.get()) shot = preview(off);
        }
        return shot;
    }

    /** A hand's ready shot: a charged crossbow's arrow, or a throwable item. */
    private static Shot ready(ItemStack stack) {
        Shot crossbow = loadedCrossbow(stack);
        return crossbow != null ? crossbow : throwable(stack);
    }

    private static boolean launcher(ItemStack stack) {
        return stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem || stack.is(Items.TRIDENT);
    }

    /**
     * A charged crossbow's arrow: 3.15 blocks a tick, without the thrower's movement. A loaded firework flies itself,
     * so it has no arrow arc.
     */
    private static Shot loadedCrossbow(ItemStack stack) {
        if (!(stack.getItem() instanceof CrossbowItem) || !CrossbowItem.isCharged(stack) || rocketLoaded(stack)) return null;
        return new Shot(ProjectilePath.Kind.ARROW, CROSSBOW_SPEED, 0, false, "crossbow", false);
    }

    /** The dimmed full-strength arc of a launcher that isn't ready yet. */
    private Shot preview(ItemStack stack) {
        if (stack.getItem() instanceof BowItem) return new Shot(ProjectilePath.Kind.ARROW, BOW_SPEED, 0, true, "bow");
        if (stack.getItem() instanceof CrossbowItem) {
            return rocketLoaded(stack) ? null : new Shot(ProjectilePath.Kind.ARROW, CROSSBOW_SPEED, 0, true, "crossbow", false);
        }
        if (stack.is(Items.TRIDENT)) {
            return riptide(stack) ? null : new Shot(ProjectilePath.Kind.TRIDENT, TRIDENT_SPEED, 0, true, "trident");
        }
        return null;
    }

    /** A Riptide trident is used by the enchantment, not thrown: it has no throw arc. */
    private static boolean riptide(ItemStack stack) {
        if (!stack.is(Items.TRIDENT)) return false;
        ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (Holder<Enchantment> enchantment : enchantments.keySet()) {
            if (enchantment.is(Enchantments.RIPTIDE)) return true;
        }
        return false;
    }

    /**
     * A thrown item's shot, or null for anything else: the power and pitch offset each item's {@code use} passes to
     * {@code Projectile.spawnProjectileFromRotation} (MC EnderpearlItem, SnowballItem, EggItem: 1.5; ThrowablePotionItem:
     * 0.5 at -20°; ExperienceBottleItem: 0.7 at -20°; WindChargeItem: 1.5).
     */
    private static Shot throwable(ItemStack stack) {
        if (stack.is(Items.ENDER_PEARL)) return new Shot(ProjectilePath.Kind.THROWABLE, 1.5, 0, false, "pearl");
        if (stack.is(Items.SNOWBALL)) return new Shot(ProjectilePath.Kind.THROWABLE, 1.5, 0, false, "snowball");
        if (stack.is(Items.EGG)) return new Shot(ProjectilePath.Kind.THROWABLE, 1.5, 0, false, "egg");
        if (stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION)) {
            return new Shot(ProjectilePath.Kind.POTION, 0.5, -20, false, "potion");
        }
        if (stack.is(Items.EXPERIENCE_BOTTLE)) return new Shot(ProjectilePath.Kind.EXPERIENCE_BOTTLE, 0.7, -20, false, "bottle");
        if (stack.is(Items.WIND_CHARGE)) return new Shot(ProjectilePath.Kind.WIND_CHARGE, 1.5, 0, false, "wind charge");
        return null;
    }

    private static boolean rocketLoaded(ItemStack stack) {
        ChargedProjectiles charged = stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
        return charged.contains(Items.FIREWORK_ROCKET);
    }

    // =====================================================================================================
    // The world the flight asks
    // =====================================================================================================

    private final class ArcWorld implements ProjectilePath.World {
        /** The face of the block the flight hit last, or null. */
        private Direction face;

        @Override
        public double hit(double fx, double fy, double fz, double tx, double ty, double tz) {
            Vec3 from = new Vec3(fx, fy, fz);
            Vec3 to = new Vec3(tx, ty, tz);
            BlockHitResult hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, mc.player));
            if (hit.getType() == HitResult.Type.MISS) return -1;
            face = hit.getDirection();
            Vec3 move = to.subtract(from);
            double length = move.lengthSqr();
            if (length < 1e-12) return 0;
            return Math.max(0, Math.min(1, hit.getLocation().subtract(from).dot(move) / length));
        }

        @Override
        public boolean water(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
            // MC Entity.updateFluidHeightAndDoFluidPushing: any water block in the box whose surface reaches its bottom
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int bx = Mth.floor(minX); bx < Mth.ceil(maxX); bx++) {
                for (int by = Mth.floor(minY); by < Mth.ceil(maxY); by++) {
                    for (int bz = Mth.floor(minZ); bz < Mth.ceil(maxZ); bz++) {
                        pos.set(bx, by, bz);
                        FluidState fluid = mc.level.getFluidState(pos);
                        if (fluid.is(FluidTags.WATER) && by + fluid.getHeight(mc.level, pos) >= minY) return true;
                    }
                }
            }
            return false;
        }
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    private void draw(double[] path, boolean preview) {
        int points = path.length / 3;
        if (points < 2) return;
        int base = color.get();
        float alpha = preview ? 0.55f : 1f;
        float w = width.floatValue();
        boolean top = throughWalls.get();
        for (int i = 1; i < points; i++) {
            float t = (i - 1f) / (points - 1);
            int c = Visuals.fade(base, alpha * (1 - 0.62f * t));
            var line = Gizmos.line(point(path, i - 1), point(path, i), c, w);
            if (top) line.setAlwaysOnTop();
        }
    }

    /** The impact: a point on the block's face with a ring around it, or a small cross on an entity. */
    private void marker(Vec3 at, Direction face, boolean preview) {
        int base = color.get();
        float alpha = preview ? 0.6f : 1f;
        boolean top = throughWalls.get();
        var dot = Gizmos.point(at, Visuals.fade(base, alpha), 8f);
        if (top) dot.setAlwaysOnTop();
        if (face == null) {
            for (int axis = 0; axis < 3; axis++) {
                Vec3 arm = axis == 0 ? new Vec3(0.28, 0, 0) : axis == 1 ? new Vec3(0, 0.28, 0) : new Vec3(0, 0, 0.28);
                var line = Gizmos.line(at.subtract(arm), at.add(arm), Visuals.fade(base, alpha * 0.85f), 1.6f);
                if (top) line.setAlwaysOnTop();
            }
            return;
        }
        Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        Vec3 u, v;
        switch (face.getAxis()) {
            case Y -> {
                u = new Vec3(1, 0, 0);
                v = new Vec3(0, 0, 1);
            }
            case X -> {
                u = new Vec3(0, 1, 0);
                v = new Vec3(0, 0, 1);
            }
            default -> {
                u = new Vec3(1, 0, 0);
                v = new Vec3(0, 1, 0);
            }
        }
        Vec3 center = at.add(normal.scale(0.02));
        for (int i = 0; i < RING_SEGMENTS; i++) {
            double a0 = Math.PI * 2 * i / RING_SEGMENTS;
            double a1 = Math.PI * 2 * (i + 1) / RING_SEGMENTS;
            Vec3 p0 = center.add(u.scale(Math.cos(a0) * 0.22)).add(v.scale(Math.sin(a0) * 0.22));
            Vec3 p1 = center.add(u.scale(Math.cos(a1) * 0.22)).add(v.scale(Math.sin(a1) * 0.22));
            var line = Gizmos.line(p0, p1, Visuals.fade(base, alpha * 0.85f), 1.5f);
            if (top) line.setAlwaysOnTop();
        }
    }

    /**
     * The part of the path before the first entity it would hit, or null when none is in the way. The block-only
     * path is used to find the entities near it, so this costs one query rather than one a tick.
     */
    private double[] entityHit(ProjectilePath.Flight flight) {
        if (!entityHits.get()) return null;
        double[] path = flight.path();
        int points = path.length / 3;
        if (points < 2) return null;
        AABB area = null;
        for (int i = 0; i < path.length; i += 3) {
            Vec3 at = new Vec3(path[i], path[i + 1], path[i + 2]);
            AABB one = new AABB(at, at);
            area = area == null ? one : area.minmax(one);
        }
        List<Entity> entities = mc.level.getEntities(mc.player, area.inflate(ENTITY_MAX_MARGIN + 0.5),
                e -> e != mc.player && e.isAlive() && !e.isSpectator() && e.canBeHitByProjectile());
        if (entities.isEmpty()) return null;
        for (int i = 3; i < path.length; i += 3) {
            int tick = i / 3;
            double margin = Math.max(0, Math.min(ENTITY_MAX_MARGIN, (tick - 2) / 20.0));
            Vec3 from = point(path, tick - 1);
            Vec3 to = point(path, tick);
            Vec3 nearest = null;
            for (Entity e : entities) {
                var hit = e.getBoundingBox().inflate(margin).clip(from, to);
                if (hit.isPresent() && (nearest == null || hit.get().distanceToSqr(from) < nearest.distanceToSqr(from))) {
                    nearest = hit.get();
                }
            }
            if (nearest != null) {
                double[] cut = Arrays.copyOf(path, i + 3);
                cut[i] = nearest.x;
                cut[i + 1] = nearest.y;
                cut[i + 2] = nearest.z;
                return cut;
            }
        }
        return null;
    }

    private static Vec3 point(double[] path, int index) {
        return new Vec3(path[index * 3], path[index * 3 + 1], path[index * 3 + 2]);
    }
}
