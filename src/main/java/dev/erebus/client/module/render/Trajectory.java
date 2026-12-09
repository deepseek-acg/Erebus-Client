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
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.WindCharge;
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
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Draws where the projectile in your hand will fly, following your view every frame. Bows (the arc grows as the
 * string is drawn), crossbows loaded with arrows (all three of a Multishot fan), tridents being charged, ender pearls,
 * snowballs, eggs, splash and lingering potions, experience bottles and wind charges are covered. The flight is
 * simulated tick by tick with the game's gravity, drag (including water) and the thrower's own movement, and it stops
 * at the first block or mob in the way. It can also draw other players' shots and where the projectiles already in the
 * air are heading.
 */
public final class Trajectory extends Module {
    /**
     * A projectile ready (or, dimmed, previewed) in a player's hands.
     *
     * @param fan     the multishot angle this arrow leaves at, 0 for a shot on the crosshair
     * @param carries whether the thrower's own movement is added to the launch: everything thrown through
     *                {@code Projectile.shootFromRotation}, not a crossbow
     */
    private record Shot(ProjectilePath.Kind kind, double speed, float pitchOffset, float fan, float alpha,
                        String label, boolean carries) {
        Shot(ProjectilePath.Kind kind, double speed, float pitchOffset, float fan, float alpha, String label) {
            this(kind, speed, pitchOffset, fan, alpha, label, true);
        }
    }

    /** The first thing a flight hits: the path cut at the hit, and the entity when it is one (null for a block). */
    private record Hit(double[] path, Entity entity) {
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
    /** How bright a preview of a shot that isn't ready yet is drawn. */
    private static final float PREVIEW_ALPHA = 0.55f;
    /** How far around you projectiles already in the air are looked for. */
    private static final double FLIGHT_SCAN = 192;

    private final ColorSetting color;
    private final NumberSetting width;
    private final NumberSetting length;
    private final BoolSetting throughWalls;
    private final BoolSetting impactMarker;
    private final BoolSetting entityHits;
    private final BoolSetting hitbox;
    private final BoolSetting preview;
    private final BoolSetting otherPlayers;
    private final BoolSetting flying;

    public Trajectory() {
        super("Trajectory", "Draws where the projectile in your hand will fly, following your view: bows, crossbows "
                + "loaded with arrows (a Multishot fan drawn arrow by arrow), tridents, ender pearls, snowballs, eggs, "
                + "potions, experience bottles and wind charges. The arc follows the shot to the impact (or as far as "
                + "Length allows), highlights the box it will hit, and can also show other players' shots and where "
                + "the projectiles already in the air are heading.", Category.RENDER);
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
        hitbox = add(new BoolSetting("Hitbox highlight", "Box whatever the shot would hit: the mob's own box, or the block "
                + "face it lands on.", true));
        group("When");
        preview = add(new BoolSetting("Preview before ready", "While a bow, crossbow or trident is held but not drawn, "
                + "loaded or thrown yet, show its full-strength arc, dimmed, so you can line the shot up early.", true));
        group("Others");
        otherPlayers = add(new BoolSetting("Other players", "Draw every other player's shot too, dimmed: what they hold "
                + "and where they aim.", true));
        flying = add(new BoolSetting("Projectiles in flight", "Draw where the arrows, pearls and other projectiles "
                + "already in the air will fly next, from their own speed.", true));
    }

    @Override
    public void onRenderWorld(WorldRender ctx) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || p.isDeadOrDying()) return;
        // the detached camera is not where the throw would come from: the hand and its arc are hidden with it
        if (Freecam.active() != null) return;

        float partial = ctx.partialTick();
        for (Shot shot : shotsInHands(p, preview.get())) {
            shoot(p, shot, partial, 1f);
        }
        if (otherPlayers.get()) {
            for (Player other : mc.level.players()) {
                if (other == p || other.isDeadOrDying()) continue;
                for (Shot shot : shotsInHands(other, false)) {
                    shoot(other, shot, partial, 0.7f);
                }
            }
        }
        if (flying.get()) inFlight(partial);
    }

    @Override
    public String suffix() {
        LocalPlayer p = mc.player;
        if (p == null) return null;
        List<Shot> shots = shotsInHands(p, preview.get());
        if (shots.isEmpty()) return null;
        String label = shots.get(0).label();
        return shots.size() > 1 ? label + " x" + shots.size() : label;
    }

    // =====================================================================================================
    // Flights to draw
    // =====================================================================================================

    /** One of a shooter's shots: its launch, its arc and where it lands. {@code dim} fades a shot that isn't yours. */
    private void shoot(Player shooter, Shot shot, float partial, float dim) {
        Vec3 eye = shooter.getEyePosition(partial).add(0, -shot.kind().spawnDrop, 0);
        // the server adds the movement of the shooter's last move packet; the position change is that movement. A
        // crossbow's arrow doesn't get it (MC CrossbowItem.java:122 shoots along the view vector with Projectile.shoot)
        double mx = 0, my = 0, mz = 0;
        if (shot.carries()) {
            mx = shooter.getX() - shooter.xo;
            my = shooter.getY() - shooter.yo;
            mz = shooter.getZ() - shooter.zo;
        }
        double[] velocity = ProjectilePath.launch(shooter.getViewYRot(partial), shooter.getViewXRot(partial),
                shot.pitchOffset(), shot.fan(), shot.speed(), mx, my, mz, shooter.onGround());
        flight(shot.kind(), eye, velocity, false, shooter, null, shot.alpha() * dim);
    }

    /** Every projectile still moving near you, flown on from where it is now with the speed it has now. */
    private void inFlight(float partial) {
        AABB area = new AABB(mc.player.blockPosition()).inflate(FLIGHT_SCAN);
        List<Entity> projectiles = mc.level.getEntities(mc.player, area, Trajectory::isProjectile);
        for (Entity e : projectiles) {
            if (!e.isAlive()) continue;
            Vec3 v = e.getDeltaMovement();
            if (v.lengthSqr() < 1e-6) continue; // stuck in the ground or spent
            Entity owner = e instanceof Projectile projectile ? projectile.getOwner() : null;
            flight(kindOf(e), e.getPosition(partial), new double[]{v.x, v.y, v.z}, e.isInWater(), owner, e, 0.9f);
        }
    }

    /** Flies a shot, draws it and marks and highlights what it hits. */
    private void flight(ProjectilePath.Kind kind, Vec3 from, double[] velocity, boolean wet, Entity owner,
                        Entity self, float alpha) {
        ArcWorld world = new ArcWorld();
        ProjectilePath.Flight sim = ProjectilePath.fly(from.x, from.y, from.z, velocity, length.intValue(), kind, wet,
                world);
        Direction face = sim.landed() ? world.face : null;
        Hit hit = entityHit(sim, owner, self);
        double[] path = hit != null ? hit.path() : sim.path();
        if (hit != null) face = null;
        draw(path, alpha);
        if (impactMarker.get() && (hit != null || sim.landed())) {
            marker(point(path, path.length / 3 - 1), face, alpha);
        }
        if (hitbox.get() && (hit != null || sim.landed())) {
            highlight(hit, face, point(path, path.length / 3 - 1), alpha);
        }
    }

    private static boolean isProjectile(Entity e) {
        return e instanceof AbstractArrow || e instanceof ThrowableProjectile || e instanceof WindCharge;
    }

    private static ProjectilePath.Kind kindOf(Entity e) {
        if (e instanceof ThrownTrident) return ProjectilePath.Kind.TRIDENT;
        if (e instanceof AbstractArrow) return ProjectilePath.Kind.ARROW;
        if (e instanceof WindCharge) return ProjectilePath.Kind.WIND_CHARGE;
        if (e instanceof AbstractThrownPotion) return ProjectilePath.Kind.POTION;
        if (e instanceof ThrownExperienceBottle) return ProjectilePath.Kind.EXPERIENCE_BOTTLE;
        return ProjectilePath.Kind.THROWABLE;
    }

    // =====================================================================================================
    // What is in the hands
    // =====================================================================================================

    /**
     * The projectiles a use click would throw, in the order the game uses: the item being used (a drawn bow or a
     * charged trident), then the main hand, then the off hand. A crossbow with Multishot has one arrow per shot it
     * holds, each at its own angle. A held launcher that isn't ready yet gets a dimmed preview instead, when
     * {@code previews} is on, so the shot can be lined up before drawing or loading it.
     */
    private List<Shot> shotsInHands(Player p, boolean previews) {
        ItemStack using = p.isUsingItem() ? p.getUseItem() : ItemStack.EMPTY;
        if (using.getItem() instanceof BowItem) {
            double power = BowItem.getPowerForTime(p.getTicksUsingItem());
            // the first ticks of a draw shoot nothing if let go: until they would, it is still the preview
            if (power < BOW_MIN_POWER) return previews ? previewShots(using) : List.of();
            return List.of(new Shot(ProjectilePath.Kind.ARROW, power * BOW_SPEED, 0, 0, 1f, "bow"));
        }
        if (using.is(Items.TRIDENT)) {
            if (riptide(using)) return List.of();
            // a trident let go too early isn't thrown: dimmed until the charge is long enough
            if (p.getTicksUsingItem() < TRIDENT_MIN_TICKS) return previews ? previewShots(using) : List.of();
            return List.of(new Shot(ProjectilePath.Kind.TRIDENT, TRIDENT_SPEED, 0, 0, 1f, "trident"));
        }

        ItemStack main = p.getMainHandItem();
        List<Shot> shots = handShots(main, previews);
        // a main-hand launcher takes the use click even when it isn't ready, so the off hand wouldn't be thrown
        if (shots.isEmpty() && !launcher(main)) shots = handShots(p.getOffhandItem(), previews);
        return shots;
    }

    /** A hand's ready shots (a charged crossbow's arrows, or a throwable), or its dimmed preview when allowed. */
    private static List<Shot> handShots(ItemStack stack, boolean previews) {
        List<Shot> shots = loadedCrossbow(stack);
        if (!shots.isEmpty()) return shots;
        Shot thrown = throwable(stack);
        if (thrown != null) return List.of(thrown);
        return previews ? previewShots(stack) : List.of();
    }

    private static boolean launcher(ItemStack stack) {
        return stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem || stack.is(Items.TRIDENT);
    }

    /**
     * A charged crossbow's arrows: 3.15 blocks a tick without the thrower's movement, fanned 10° apart when it has
     * Multishot.
     */
    private static List<Shot> loadedCrossbow(ItemStack stack) {
        if (!(stack.getItem() instanceof CrossbowItem) || !CrossbowItem.isCharged(stack) || rocketLoaded(stack)) {
            return List.of();
        }
        ChargedProjectiles charged = stack.getOrDefault(DataComponents.CHARGED_PROJECTILES,
                ChargedProjectiles.EMPTY);
        return fan(charged.getItems().size(), 1f);
    }

    /** The dimmed full-strength arcs of a launcher that isn't ready yet. */
    private static List<Shot> previewShots(ItemStack stack) {
        if (stack.getItem() instanceof BowItem) {
            return List.of(new Shot(ProjectilePath.Kind.ARROW, BOW_SPEED, 0, 0, PREVIEW_ALPHA, "bow"));
        }
        if (stack.getItem() instanceof CrossbowItem) {
            if (rocketLoaded(stack)) return List.of();
            // an unloaded crossbow has no charged arrows to count: Multishot adds two per level
            return fan(1 + 2 * multishot(stack), PREVIEW_ALPHA);
        }
        if (stack.is(Items.TRIDENT)) {
            return riptide(stack) ? List.of()
                    : List.of(new Shot(ProjectilePath.Kind.TRIDENT, TRIDENT_SPEED, 0, 0, PREVIEW_ALPHA, "trident"));
        }
        return List.of();
    }

    /** A crossbow's arrows at their Multishot angles. */
    private static List<Shot> fan(int count, float alpha) {
        float[] angles = ProjectilePath.fanAngles(count);
        List<Shot> shots = new ArrayList<>(angles.length);
        for (float angle : angles) {
            shots.add(new Shot(ProjectilePath.Kind.ARROW, CROSSBOW_SPEED, 0, angle, alpha, "crossbow", false));
        }
        return shots;
    }

    /** How many Multishot levels a stack carries (0 without it). */
    private static int multishot(ItemStack stack) {
        ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (Holder<Enchantment> enchantment : enchantments.keySet()) {
            if (enchantment.is(Enchantments.MULTISHOT)) return enchantments.getLevel(enchantment);
        }
        return 0;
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

    /** A thrown item's shot, or null for anything else. Potions and bottles throw 20° below the view. */
    private static Shot throwable(ItemStack stack) {
        if (stack.is(Items.ENDER_PEARL)) return new Shot(ProjectilePath.Kind.THROWABLE, 1.5, 0, 0, 1f, "pearl");
        if (stack.is(Items.SNOWBALL)) return new Shot(ProjectilePath.Kind.THROWABLE, 1.5, 0, 0, 1f, "snowball");
        if (stack.is(Items.EGG)) return new Shot(ProjectilePath.Kind.THROWABLE, 1.5, 0, 0, 1f, "egg");
        if (stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION)) {
            return new Shot(ProjectilePath.Kind.POTION, 0.5, -20, 0, 1f, "potion");
        }
        if (stack.is(Items.EXPERIENCE_BOTTLE)) {
            return new Shot(ProjectilePath.Kind.EXPERIENCE_BOTTLE, 0.7, -20, 0, 1f, "bottle");
        }
        if (stack.is(Items.WIND_CHARGE)) return new Shot(ProjectilePath.Kind.WIND_CHARGE, 1.5, 0, 0, 1f, "wind charge");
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

    private void draw(double[] path, float alpha) {
        int points = path.length / 3;
        if (points < 2) return;
        int base = color.get();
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
    private void marker(Vec3 at, Direction face, float alpha) {
        int base = color.get();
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

    /** A box around the mob the shot would hit, or around the block it lands on. */
    private void highlight(Hit hit, Direction face, Vec3 at, float alpha) {
        int base = color.get();
        AABB box;
        if (hit != null) {
            box = hit.entity().getBoundingBox().inflate(0.03);
        } else if (face != null) {
            Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
            box = new AABB(BlockPos.containing(at.subtract(normal.scale(0.05))));
        } else {
            return;
        }
        int fill = Visuals.alpha(base, Math.round(0x38 * alpha));
        var cuboid = Gizmos.cuboid(box, GizmoStyle.strokeAndFill(base, 1.6f, fill));
        if (throughWalls.get()) cuboid.setAlwaysOnTop();
    }

    /**
     * The part of the path before the first entity it would hit, or null when none is in the way. The block-only
     * path is used to find the entities near it, so this costs one query rather than one a tick.
     */
    private Hit entityHit(ProjectilePath.Flight flight, Entity owner, Entity self) {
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
                e -> e != mc.player && e != owner && e != self && e.isAlive() && !e.isSpectator()
                        && e.canBeHitByProjectile());
        if (entities.isEmpty()) return null;
        for (int i = 3; i < path.length; i += 3) {
            int tick = i / 3;
            double margin = Math.max(0, Math.min(ENTITY_MAX_MARGIN, (tick - 2) / 20.0));
            Vec3 from = point(path, tick - 1);
            Vec3 to = point(path, tick);
            Vec3 nearest = null;
            Entity hitBy = null;
            for (Entity e : entities) {
                var hit = e.getBoundingBox().inflate(margin).clip(from, to);
                if (hit.isPresent() && (nearest == null || hit.get().distanceToSqr(from) < nearest.distanceToSqr(from))) {
                    nearest = hit.get();
                    hitBy = e;
                }
            }
            if (nearest != null) {
                double[] cut = Arrays.copyOf(path, i + 3);
                cut[i] = nearest.x;
                cut[i + 1] = nearest.y;
                cut[i + 2] = nearest.z;
                return new Hit(cut, hitBy);
            }
        }
        return null;
    }

    private static Vec3 point(double[] path, int index) {
        return new Vec3(path[index * 3], path[index * 3 + 1], path[index * 3 + 2]);
    }
}
