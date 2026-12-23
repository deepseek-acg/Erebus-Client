package dev.erebus.client.module.misc;

import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import net.minecraft.resources.Identifier;

/**
 * Turns the whole picture black and white: the world, the HUD and every menu. It is one pass over the finished frame
 * ({@link dev.erebus.client.mixin.GreyscaleMixin}) with the game's own shaders, weighted the way the eye sees
 * brightness, so nothing else has to know about it. Only what you see changes.
 */
public final class Greyscale extends Module {
    /** The effect: {@code assets/erebus/post_effect/greyscale.json}. */
    public static final Identifier EFFECT = Identifier.fromNamespaceAndPath("erebus", "greyscale");

    private static Greyscale instance;

    public Greyscale() {
        super("Greyscale", "Makes your whole screen black and white. It's just for looks.", Category.MISC);
        instance = this;
    }

    /** Whether the finished frame is drained of colour. */
    public static boolean on() {
        return instance != null && instance.isEnabled();
    }
}
