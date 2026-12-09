package dev.erebus.client.hud.elements;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.HudStyle;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Colors;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * Your exact yaw and pitch on a labelled dial, and how far you are off the nearest axis or diagonal: for lining up on
 * a highway (it goes green when you're on it) or a long straight tunnel.
 */
public final class RotationElement extends HudElement {
    private static final String[] AXES = {"+Z (south)", "-X +Z", "-X (west)", "-X -Z", "-Z (north)", "+X -Z", "+X (east)", "+X +Z"};
    private static final int D = 30;
    private static final int ROW = 11;
    /** Width of the text column. Rows are laid out inside it from their measured widths, so nothing overflows. */
    private static final int TEXT = 104;

    private final BoolSetting dial = add(new BoolSetting("Dial", "Draw the heading dial and pitch gauge.", true));
    private final BoolSetting axis = add(new BoolSetting("Axis helper", "How far you are from the nearest axis or diagonal "
            + "(green within a tenth of a degree).", true));
    private final BoolSetting background = add(new BoolSetting("Background", true));

    public RotationElement() {
        super("rotation", "Rotation", "Exact yaw and pitch with a dial, and how far off the nearest axis or diagonal you are "
                + "(for highways).", false, HAnchor.LEFT, VAnchor.CENTER, 4, 0);
    }

    @Override
    protected int[] measure(Ui ui, boolean preview) {
        if (ui.mc.player == null && !preview) return new int[]{0, 0};
        int pad = background.get() ? HudStyle.PAD : 0;
        int dialW = dial.get() ? D + 13 : 0; // the dial, then its pitch gauge
        return new int[]{dialW + TEXT + pad * 2, Math.max(dial.get() ? D : 0, ROW * 4) + pad * 2};
    }

    @Override
    protected void draw(Ui ui, int x, int y, boolean preview) {
        LocalPlayer p = ui.mc.player;
        float yaw = p == null ? -91.3f : Mth.wrapDegrees(p.getYRot());
        float pitch = p == null ? 12.5f : p.getXRot();
        int pad = background.get() ? HudStyle.PAD : 0;
        if (background.get()) HudStyle.panel(ui, x, y, width, height);
        int tx = x + pad, ty = y + pad;
        if (dial.get()) {
            int cx = tx + D / 2, cy = ty + D / 2;
            Render2D.circle(ui.g, cx, cy, D / 2, ui.fade(ui.theme.track()));
            Render2D.circle(ui.g, cx, cy, D / 2 - 2, ui.fade(ui.theme.hudBackground()));
            float b = CompassElement.bearing(yaw);
            for (int i = 0; i < 4; i++) { // N E S W ticks
                double a = Math.toRadians(i * 90);
                int px = cx + (int) Math.round(Math.sin(a) * (D / 2f - 3)), py = cy - (int) Math.round(Math.cos(a) * (D / 2f - 3));
                ui.rect(px, py, 1, 1, i == 0 ? 0xFFFF5C6C : ui.theme.dim());
            }
            double a = Math.toRadians(b);
            for (int s = 0; s <= D / 2 - 4; s++) { // the needle
                int px = cx + (int) Math.round(Math.sin(a) * s), py = cy - (int) Math.round(Math.cos(a) * s);
                ui.rect(px, py, s > D / 2 - 7 ? 2 : 1, s > D / 2 - 7 ? 2 : 1, ui.theme.accent());
            }
            // pitch gauge: up at the top, down at the bottom
            int gx = tx + D + 4;
            ui.rect(gx, ty, 2, D, ui.theme.track());
            int my = ty + Math.round((pitch + 90f) / 180f * (D - 3));
            ui.rect(gx - 1, my, 4, 3, ui.theme.accent());
            tx += D + 13;
        }

        int cx = tx;
        cx += HudStyle.label(ui, "Yaw", cx, ty + 1) + 6;
        ui.textBold(String.format(Locale.ROOT, "%.1f°", yaw), cx, ty, ui.theme.text());

        int ry = ty + ROW;
        cx = tx;
        cx += HudStyle.label(ui, "Pitch", cx, ry + 1) + 6;
        ui.textBold(String.format(Locale.ROOT, "%.1f°", pitch), cx, ry, ui.theme.text());

        int ay = ty + ROW * 2;
        if (axis.get()) {
            float snapped = Math.round(yaw / 45f) * 45f;
            float off = Mth.wrapDegrees(yaw - snapped);
            int idx = Math.floorMod(Math.round(snapped / 45f), 8);
            boolean on = Math.abs(off) < 0.1f;
            int c = on ? Theme.GOOD : Math.abs(off) < 1f ? Theme.WARN : ui.theme.dim();
            ui.text(AXES[idx], tx, ay, ui.theme.text());
            if (!on && Math.abs(off) < 5f) { // which way to turn, if it fits beside the axis name
                String hint = off > 0 ? "‹ turn left" : "turn right ›";
                int hw = ui.width(hint);
                if (tx + ui.width(AXES[idx]) + 8 + hw <= x + width - pad) {
                    ui.textRight(hint, x + width - pad, ay, Colors.mulAlpha(c, 0.8f));
                }
            }
            String o = on ? "on axis" : String.format(Locale.ROOT, "%+.2f° off", off);
            ui.text(o, tx, ty + ROW * 3, c);
        } else {
            ui.text(String.format(Locale.ROOT, "Bearing %.1f°", CompassElement.bearing(yaw)), tx, ay, ui.theme.dim());
        }
    }
}
