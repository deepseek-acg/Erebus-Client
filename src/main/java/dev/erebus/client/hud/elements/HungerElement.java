package dev.erebus.client.hud.elements;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.HudStyle;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Colors;
import net.minecraft.client.player.LocalPlayer;

import java.util.Locale;

/**
 * Food and the saturation the game hides, as two labelled bars with their values, and a word when it matters (health
 * stops regenerating below 18 food, sprinting stops at 6).
 */
public final class HungerElement extends HudElement {
    private static final int W = 104;
    private static final int HINT_H = 11;

    private final BoolSetting hints = add(new BoolSetting("Hints", "Say when health stops regenerating or sprinting stops.",
            true));
    private final BoolSetting background = add(new BoolSetting("Background", true));
    private float shownSat = -1;

    public HungerElement() {
        super("hunger", "Hunger", "Food and the saturation the game hides, as labelled bars, and when health stops "
                + "regenerating or sprinting stops.", false, HAnchor.CENTER, VAnchor.BOTTOM, 98, 40);
    }

    private int naturalH() {
        return (background.get() ? HudStyle.PAD * 2 : 0) + HudStyle.STAT_H * 2 + HudStyle.STAT_GAP
                + (hints.get() ? HINT_H : 0);
    }

    @Override
    protected int[] measure(Ui ui, boolean preview) {
        if (ui.mc.player == null && !preview) return new int[]{0, 0};
        return new int[]{W + (background.get() ? HudStyle.PAD * 2 : 0), naturalH()};
    }

    @Override
    protected void draw(Ui ui, int x, int y, boolean preview) {
        LocalPlayer p = ui.mc.player;
        int food = p == null ? 17 : p.getFoodData().getFoodLevel();
        float sat = p == null ? 4.6f : p.getFoodData().getSaturationLevel();
        if (shownSat < 0) shownSat = sat;
        shownSat += (sat - shownSat) * Math.min(1f, ui.dt * 8f); // eases when you eat
        if (background.get()) HudStyle.panel(ui, x, y, width, height);
        int pad = background.get() ? HudStyle.PAD : 0;
        int bx = x + pad, by = y + pad, bw = width - pad * 2;
        HudStyle.stat(ui, bx, by, bw, "Food", food + " / 20", food / 20f, foodBarColor(food));
        HudStyle.stat(ui, bx, by + HudStyle.STAT_H + HudStyle.STAT_GAP, bw, "Saturation",
                String.format(Locale.ROOT, "%.1f", sat), shownSat / 20f, 0xFFFFD24A);
        if (!hints.get()) return;
        String hint = food <= 6 ? "can't sprint" : food < 18 ? "no regen" : sat <= 0 ? "eat soon" : null;
        if (hint == null) return;
        int c = food <= 6 ? Theme.BAD : food < 18 ? Theme.WARN : Colors.mulAlpha(ui.theme.dim(), 0.9f);
        int ty = by + HudStyle.STAT_H * 2 + HudStyle.STAT_GAP + 2;
        ui.textRight(hint, x + width - pad, ty, c);
    }

    /**
     * The food bar's colour: none (the theme gradient) at 18 and up, where food is healthy; yellow below 18, where
     * health stops regenerating; red at 6 and under, where you can't sprint.
     *
     * <p>{@code Integer}, and written as a method, because the same choice as one conditional expression is a trap:
     * {@code food <= 6 ? Theme.BAD : food < 18 ? Theme.WARN : null} mixes {@code int} with {@code null}, so Java types
     * the whole expression {@code int} and unboxes the {@code null} branch. A method returning {@code Integer} boxes the
     * constants and returns the null as null, which is what "no colour of its own" means.
     */
    private static Integer foodBarColor(int food) {
        if (food <= 6) return Theme.BAD;
        if (food < 18) return Theme.WARN;
        return null;
    }
}
