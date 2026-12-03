package dev.erebus.client.module.combat.crystal;
public record HurtWindow(int freeClickTick, float lastHurt) {
    public static final HurtWindow NONE = new HurtWindow(Integer.MIN_VALUE, 0f);
    public boolean freshAt(int clickTick) { return clickTick >= freeClickTick; }
    public float applied(float f, int clickTick) { throw new UnsupportedOperationException("stub"); }
}
