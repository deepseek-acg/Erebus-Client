package dev.erebus.client.hud.elements;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.hud.HudStyle;
import dev.erebus.client.hud.TextHudElement;
import dev.erebus.client.input.PlayerKeys;
import dev.erebus.client.theme.Theme;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

import java.util.List;

/**
 * For playing on a phone: whether what you press arrives. For each control it shows if the game was sent the press, if
 * the system says it is held, and what modules go by. It is a HUD element and not a page of the menu because launchers
 * show other buttons in a menu than in the game.
 */
public final class InputTestElement extends TextHudElement {
    public static final String ID = "input_test";

    public InputTestElement() {
        super(ID, "Input test", "For phones: shows for each control whether the game gets your press, whether the "
                + "system says it is held, and what modules go by.", HAnchor.CENTER, VAnchor.TOP, 0, 24, true);
    }

    /** Always on a panel: it has to be read while playing. */
    @Override
    protected void draw(Ui ui, int x, int y, boolean preview) {
        if (!background.get()) HudStyle.panel(ui, x - 3, y - 3, width + 6, height + 6);
        super.draw(ui, x, y, preview);
    }

    @Override
    protected void buildLines(Ui ui, List<Line> out, boolean preview) {
        var o = ui.mc.options;
        if (o == null || ui.mc.player == null && !preview) return;
        control(ui, out, "Attack", o.keyAttack);
        control(ui, out, "Use", o.keyUse);
        control(ui, out, "Jump", o.keyJump);
        control(ui, out, "Sneak", o.keyShift);
        control(ui, out, "Sprint", o.keySprint);
        control(ui, out, "Forward", o.keyUp);
        out.add(new Line().add("Held buttons: ", ui.theme.dim()).add(PlayerKeys.source(true), ui.theme.text()));
        out.add(new Line().add("Held keys: ", ui.theme.dim()).add(PlayerKeys.source(false), ui.theme.text()));
    }

    private static void control(Ui ui, List<Line> out, String name, KeyMapping mapping) {
        InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(mapping);
        Line line = new Line().add(name + ": ", ui.theme.dim());
        if (key.equals(InputConstants.UNKNOWN)) {
            out.add(line.add("no key", ui.theme.dim()));
            return;
        }
        boolean mouse = key.getType() == InputConstants.Type.MOUSE;
        boolean held = mouse ? PlayerKeys.mouseDown(key.getValue()) : PlayerKeys.keyDown(key.getValue());
        part(ui, line, "sent", PlayerKeys.sent(key));
        part(ui, line, "system", PlayerKeys.system(key));
        part(ui, line, "held", held);
        out.add(line);
    }

    private static void part(Ui ui, Line line, String what, boolean yes) {
        line.add(what + (yes ? " yes  " : " no  "), yes ? Theme.GOOD : ui.theme.dim());
    }
}
