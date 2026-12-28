package dev.erebus.client.module.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.render.brand.ErebusLogo;
import dev.erebus.client.render.brand.LogoBitmap;
import dev.erebus.client.render.brand.LogoGeometry.Poly;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.theme.LegacyTheme;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Colors;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * Gives you an Erebus cape in the colors of the theme you picked, with the Erebus logo on it, on your back and on
 * your elytra. It is drawn by your own game only: the cape is swapped into the skin your game renders for you, so
 * nothing is sent and other players see your skin as it is.
 */
public final class Cape extends Module {
    // not Erebus.id: building the module mustn't set up the whole client, which a unit test has no game for
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(Erebus.MOD_ID, "cape");
    private static final ClientAsset.Texture ASSET = new ClientAsset.ResourceTexture(TEXTURE, TEXTURE);
    /**
     * Texture pixels per cape pixel. A cape texture is laid out 64 by 32, with the cape's faces 10 by 16 at (1, 1)
     * and (12, 1) and the elytra's from x 22; the game samples it by fractions, so a texture 16 times as fine keeps
     * the same layout with room for the logo's 45° cuts.
     */
    private static final int S = 16, W = 64 * S, H = 32 * S;
    /** Width of the sigil and of the wordmark across a face, in cape pixels (a face is 10 wide). */
    private static final float MARK_WIDTH = 7.2f, WORD_WIDTH = 8f;
    /** The line around each face, and the gap between the sigil and the wordmark, in cape pixels. */
    private static final float BORDER = 0.375f, GAP = 1.3f;
    /** Samples per pixel side when filling the logo. */
    private static final int SAMPLES = 4;

    private static Cape instance;

    private final BoolSetting overOwn;
    private NativeImage image;
    private TextureResources texture;
    /** The colors the texture was last painted with, so it is painted again only when the theme changes. */
    private long paintedFor = Long.MIN_VALUE;

    public Cape() {
        super("Cape", "Gives you an Erebus cape in your theme's colors. Only you see it.", Category.RENDER);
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
        int word = opaque(theme.text());
        long key = ((long) top << 32 ^ bottom) * 31 + ((long) base << 32 ^ word);
        if (texture != null && key == paintedFor) return true;
        if (mc.getTextureManager() == null) return false;
        if (image == null) {
            image = new NativeImage(W, H, true);
            texture = TextureResources.from2dImage(() -> "erebus cape", image);
            mc.getTextureManager().registerProvider(TEXTURE, new ExternalTextureProvider(texture));
        }
        for (int y = 0; y < H; y++) {
            // top to bottom of the cape's faces, which the elytra's wings and the cape's edges follow too
            int row = Colors.lerp(top, bottom, Math.min(1f, Math.max(0f, (y - S) / (15f * S))));
            for (int x = 0; x < W; x++) image.setPixel(x, y, row);
        }
        for (int face : new int[]{1, 12}) paintFace(face * S, S, top, bottom, base, word);
        image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture.texture());
        paintedFor = key;
        return true;
    }

    /**
     * One face of the cape: the theme's background inside a thin line of the accent, and the logo on it as the
     * client draws it: the sigil in the accent's gradient with its lighter ember, and the wordmark under it.
     */
    private void paintFace(int fx, int fy, int top, int bottom, int base, int word) {
        int fw = 10 * S, fh = 16 * S, border = Math.round(BORDER * S);
        for (int y = border; y < fh - border; y++) {
            for (int x = border; x < fw - border; x++) image.setPixel(fx + x, fy + y, base);
        }
        Poly[] body = LogoBitmap.markBody(), ember = LogoBitmap.ember(), letters = LogoBitmap.wordmark();
        float[] mb = LogoBitmap.bounds(body), wb = LogoBitmap.bounds(letters);
        float ms = MARK_WIDTH * S / (mb[2] - mb[0]), ws = WORD_WIDTH * S / (wb[2] - wb[0]);
        float markH = (mb[3] - mb[1]) * ms, wordH = (wb[3] - wb[1]) * ws;
        // the pair a little above the middle, where the cape hangs flattest
        float markTop = (fh - (markH + GAP * S + wordH)) * 0.42f, wordTop = markTop + markH + GAP * S;
        float mx = (fw - MARK_WIDTH * S) * 0.5f - mb[0] * ms, my = markTop - mb[1] * ms;
        blend(fx, fy, LogoBitmap.coverage(body, fw, fh, mx, my, ms, SAMPLES), top, bottom, markTop, markH);
        int spark = ErebusLogo.emberColor(top, bottom);
        blend(fx, fy, LogoBitmap.coverage(ember, fw, fh, mx, my, ms, SAMPLES), spark, spark, markTop, markH);
        float wx = (fw - WORD_WIDTH * S) * 0.5f - wb[0] * ws, wy = wordTop - wb[1] * ws;
        blend(fx, fy, LogoBitmap.coverage(letters, fw, fh, wx, wy, ws, SAMPLES), word, word, wordTop, wordH);
    }

    /** Lays a color over a face by coverage, shaded from {@code from} at {@code y0} to {@code to} below it. */
    private void blend(int fx, int fy, float[] coverage, int from, int to, float y0, float height) {
        int fw = 10 * S;
        for (int i = 0; i < coverage.length; i++) {
            float c = coverage[i];
            if (c <= 0f) continue;
            int x = fx + i % fw, y = fy + i / fw;
            int color = Colors.lerp(from, to, (i / fw - y0) / height);
            image.setPixel(x, y, Colors.lerp(image.getPixel(x, y), color, c));
        }
    }

    private static int opaque(int argb) {
        return Colors.withAlpha(argb, 0xFF);
    }
}
