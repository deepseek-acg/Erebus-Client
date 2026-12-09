package dev.erebus.client.hud.elements;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.HudStyle;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.Colors;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * Your speed over the last few seconds as a filled graph, with now, average and peak: how fast an elytra flight
 * really is, whether a highway is slowing you down, when the server rubber-bands you.
 */
public final class SpeedGraphElement extends HudElement {
    private static final int SAMPLES = 120;
    private static final int W = 140;
    private static final int H = 54;

    private final NumberSetting seconds = add(new NumberSetting("Length", "How many seconds the graph covers.", 8, 2, 30, 1).unit("s"));
    private final ModeSetting unit = add(ModeSetting.of("Unit", "Blocks/s", "Blocks/s", "km/h"));
    private final BoolSetting vertical = add(new BoolSetting("Include vertical", "Count up and down movement too (off: only "
            + "across the ground).", false));
    private final BoolSetting background = add(new BoolSetting("Background", true));

    private final float[] samples = new float[SAMPLES];
    private int head;
    private long lastSample;
    private Vec3 lastPos;

    public SpeedGraphElement() {
        super("speedgraph", "Speed graph", "Your speed over the last few seconds, with now, average and peak.", false,
                HAnchor.LEFT, VAnchor.BOTTOM, 4, 92);
    }

    @Override
    protected int[] measure(Ui ui, boolean preview) {
        if (ui.mc.player == null && !preview) return new int[]{0, 0};
        if (!background.get()) return new int[]{W - HudStyle.PAD * 2, H - HudStyle.PAD * 2};
        return new int[]{W, H};
    }

    private void sample(LocalPlayer p) {
        long now = System.nanoTime();
        long every = (long) (seconds.get() * 1e9 / SAMPLES);
        if (lastPos == null) {
            lastPos = p.position();
            lastSample = now;
            return;
        }
        if (now - lastSample < every) return;
        double dt = (now - lastSample) / 1e9;
        Vec3 pos = p.position();
        double dx = pos.x - lastPos.x, dy = vertical.get() ? pos.y - lastPos.y : 0, dz = pos.z - lastPos.z;
        float v = (float) (Math.sqrt(dx * dx + dy * dy + dz * dz) / dt);
        if (v > 400) v = 0; // a teleport, not a speed
        samples[head] = v;
        head = (head + 1) % SAMPLES;
        lastPos = pos;
        lastSample = now;
    }

    @Override
    protected void draw(Ui ui, int x, int y, boolean preview) {
        LocalPlayer p = ui.mc.player;
        if (p != null) sample(p);
        else if (preview) for (int i = 0; i < SAMPLES; i++) samples[i] = (float) (18 + 10 * Math.sin(i / 9.0) + 4 * Math.sin(i / 3.1));
        int pad = background.get() ? HudStyle.PAD : 0;
        if (background.get()) HudStyle.panel(ui, x, y, width, height);
        float peak = 0, sum = 0;
        for (float s : samples) {
            peak = Math.max(peak, s);
            sum += s;
        }
        float now = samples[(head - 1 + SAMPLES) % SAMPLES];
        float scale = Math.max(4.3f, peak * 1.1f); // at least walking speed tall

        // header, laid out from the right so the value and the unit never run into the label
        boolean kmh = unit.is("km/h");
        float f = kmh ? 3.6f : 1f;
        int left = x + pad, right = x + width - pad;
        HudStyle.label(ui, "Speed", left, y + pad + 1);
        String unitText = kmh ? "km/h" : "b/s";
        String value = String.format(Locale.ROOT, "%.1f", now * f);
        int uw = ui.width(unitText), vw = ui.widthBold(value);
        ui.text(unitText, right - uw, y + pad, ui.theme.dim());
        ui.textBold(value, right - uw - 3 - vw, y + pad, ui.theme.text());
        String stats = String.format(Locale.ROOT, "avg %.1f  max %.1f", sum / SAMPLES * f, peak * f);
        if (ui.width(stats) <= width - pad * 2) ui.text(stats, left, y + pad + 11, ui.theme.dim());

        int gx = left, gw = width - pad * 2;
        int gy = y + pad + 22, gh = height - (gy - y) - pad;
        ui.rect(gx, gy + gh, gw, 1, ui.theme.track());
        int accent = ui.theme.accent();
        for (int i = 0; i < gw; i++) {
            int idx = (head + (int) ((long) i * SAMPLES / gw)) % SAMPLES;
            float v = samples[idx];
            int h = Math.round(gh * Math.min(1f, v / scale));
            if (h <= 0) continue;
            int c = Colors.lerp(accent, ui.theme.accent2(), i / (float) Math.max(1, gw - 1));
            ui.rect(gx + i, gy + gh - h, 1, h, Colors.withAlpha(c, 0x40));
            ui.rect(gx + i, gy + gh - h, 1, 1, c);
        }
    }
}
