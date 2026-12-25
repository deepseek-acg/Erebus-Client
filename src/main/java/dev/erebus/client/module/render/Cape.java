package dev.erebus.client.module.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.theme.LegacyTheme;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Colors;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * Gives you an Erebus cape in the colors of the theme you picked, on your back and on your elytra. It is drawn by your
 * own game only: the cape is swapped into the skin your game renders for you, so nothing is sent and other players see
 * your skin as it is.
 */
public final class Cape extends Module {
    // not Erebus.id: building the module mustn't set up the whole client, which a unit test has no game for
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(Erebus.MOD_ID, "cape");
    private static final ClientAsset.Texture ASSET = new ClientAsset.ResourceTexture(TEXTURE, TEXTURE);
    /** A cape texture is 64 by 32, with the cape's faces 10 by 16 at (1, 1) and (12, 1) and the elytra's from x 22. */
    private static final int W = 64, H = 32;
    /** The mark on the cape's faces, 5 by 7: an E. */
    private static final String[] MARK = {"#####", "#....", "#....", "####.", "#....", "#....", "#####"};

    private static Cape instance;

    private final BoolSetting overOwn;
    private NativeImage image;
    private DynamicTexture texture;
    /** The colors the texture was last painted with, so it is painted again only when the theme changes. */
    private long paintedFor = Long.MIN_VALUE;

    public Cape() {
        super("Cape", "Gives you an Erebus cape in your theme's colors. Only you see it.", Category.RENDER, true);
        overOwn = add(new BoolSetting("Over your own cape", "Show it in place of a Minecraft cape you already have.",
                true));
        instance = this;
    }

    /**
     * The skin to draw for a player: yours with the Erebus cape when the module is on, else null for the skin as it
     * is. Called whenever the game draws a player, so it only repaints when the theme's colors have changed.
     */
    public static PlayerSkin skinFor(AbstractClientPlayer player, PlayerSkin skin) {
        Cape c = instance;
        if (c == null || !c.isEnabled() || skin == null || player != mc.player) return null;
        if (skin.cape() != null && !c.overOwn.get()) return null;
        if (!c.paint()) return null;
        return new PlayerSkin(skin.body(), ASSET, skin.elytra(), skin.model(), skin.secure());
    }

    /** Paints the texture in the open side's theme. False when there is no texture to draw yet. */
    private boolean paint() {
        Theme theme = LegacyMode.active() ? LegacyTheme.get() : Erebus.theme();
        int top = opaque(theme.accent()), bottom = opaque(theme.accent2());
        int base = opaque(theme.get(dev.erebus.client.theme.ThemeColor.BACKGROUND));
        int mark = opaque(theme.text());
        long key = ((long) top << 32 ^ bottom) * 31 + ((long) base << 32 ^ mark);
        if (texture != null && key == paintedFor) return true;
        if (mc.getTextureManager() == null) return false;
        if (image == null) {
            image = new NativeImage(W, H, true);
            texture = new DynamicTexture(() -> "erebus cape", image);
            mc.getTextureManager().register(TEXTURE, texture);
        }
        for (int y = 0; y < H; y++) {
            // top to bottom of the cape's faces, which the elytra's wings follow too
            int row = Colors.lerp(top, bottom, Math.min(1f, Math.max(0f, (y - 1) / 15f)));
            for (int x = 0; x < W; x++) image.setPixel(x, y, row);
        }
        for (int face : new int[]{1, 12}) {
            for (int x = 0; x < 10; x++) {
                image.setPixel(face + x, 15, base); // a dark hem along the bottom
                image.setPixel(face + x, 16, base);
            }
            for (int y = 0; y < MARK.length; y++) {
                for (int x = 0; x < MARK[y].length(); x++) {
                    if (MARK[y].charAt(x) == '#') image.setPixel(face + 3 + x, 1 + 4 + y, mark);
                }
            }
        }
        texture.upload();
        paintedFor = key;
        return true;
    }

    private static int opaque(int argb) {
        return Colors.withAlpha(argb, 0xFF);
    }
}
