package dev.erebus.client.module.combat.crystal;
public final class GhostTracker {
    public record Pending(int id, java.util.UUID uuid, net.minecraft.world.phys.Vec3 pos, net.minecraft.core.BlockPos base,
                          int removedTick, boolean restoredOnce) {}
    public void clear() {}
    public void removed(int id, java.util.UUID uuid, net.minecraft.world.phys.Vec3 pos, net.minecraft.core.BlockPos base, int tick) {}
    public int serverRemoved(int id, int now) { return -1; }
    public void spawnedOn(net.minecraft.core.BlockPos base) {}
    public void resolved(int id) {}
    public Pending pendingAt(net.minecraft.core.BlockPos base) { return null; }
    public java.util.List<Pending> expired(int now, int timeout) { return java.util.List.of(); }
    public void markRestored(int id) {}
    public void abandon(int id, int now) {}
    public java.util.List<net.minecraft.world.phys.AABB> phantoms(int now) { return java.util.List.of(); }
    public int strikes(int now, int window) { return 0; }
}
