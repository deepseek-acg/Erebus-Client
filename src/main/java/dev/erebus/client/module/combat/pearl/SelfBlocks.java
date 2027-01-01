package dev.erebus.client.module.combat.pearl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** The blocks around your own player, as {@link SelfMotion} asks about them. */
public final class SelfBlocks {
    private SelfBlocks() {
    }

    /**
     * The game's own block collision for your box. The box is taken now, and moved along with wherever the
     * prediction asks from.
     */
    public static SelfMotion.Collide of(LocalPlayer p) {
        AABB box = p.getBoundingBox();
        double px = p.getX(), py = p.getY(), pz = p.getZ();
        return (x, y, z, dx, dy, dz) -> {
            Vec3 m = Entity.collideBoundingBox(p, new Vec3(dx, dy, dz), box.move(x - px, y - py, z - pz),
                    Minecraft.getInstance().level, List.of());
            return new double[]{m.x, m.y, m.z};
        };
    }
}
