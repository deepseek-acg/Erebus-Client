package dev.erebus.client.module.combat.teams;

import dev.erebus.client.ClientSettings;
import dev.erebus.client.Erebus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.equipment.trim.ArmorTrim;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The one teammate check every combat module uses for Ignore teammates (and for who Auto P-Crit and Auto Mace never
 * hit): the scoreboard team, a shared leather dye, or a matching trimmed set, as turned on under Teams on the
 * dashboard's Client page. The rules themselves are in {@link TeamMath}.
 */
public final class Teams {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET};

    private Teams() {
    }

    /** Whether this player is on your team. */
    public static boolean mate(Player p) {
        return reason(p) != TeamMath.Reason.NONE;
    }

    /** Why this player is on your team, or NONE. */
    public static TeamMath.Reason reason(Player p) {
        Player me = Minecraft.getInstance().player;
        if (me == null || p == null || p == me) return TeamMath.Reason.NONE;
        ClientSettings c = Erebus.client();
        boolean leather = c.teamLeather.get();
        boolean trims = c.teamTrims.get();
        return TeamMath.decide(c.teamScoreboard.get(), leather, trims, me.isAlliedTo(p),
                leather ? dyes(me) : Set.of(), leather ? dyes(p) : Set.of(),
                trims ? trimSet(me) : null, trims ? trimSet(p) : null);
    }

    /** The dye colors on the leather armor this player wears. Undyed leather is the default look, not a mark. */
    static Set<Integer> dyes(Player p) {
        Set<Integer> out = new HashSet<>(4);
        for (EquipmentSlot slot : ARMOR) {
            ItemStack s = p.getItemBySlot(slot);
            if (s.isEmpty() || !s.is(ItemTags.DYEABLE)) continue;
            DyedItemColor dye = s.get(DataComponents.DYED_COLOR);
            if (dye != null) out.add(dye.rgb() & 0xFFFFFF);
        }
        return out;
    }

    /** This player's full trimmed set key, or null (see {@link TeamMath#trimSet}). */
    static String trimSet(Player p) {
        List<String> slots = new ArrayList<>(4);
        for (EquipmentSlot slot : ARMOR) {
            ItemStack s = p.getItemBySlot(slot);
            ArmorTrim trim = s.isEmpty() ? null : s.get(DataComponents.TRIM);
            slots.add(trim == null ? null
                    : trim.pattern().getRegisteredName() + "/" + trim.material().getRegisteredName());
        }
        return TeamMath.trimSet(slots);
    }
}
