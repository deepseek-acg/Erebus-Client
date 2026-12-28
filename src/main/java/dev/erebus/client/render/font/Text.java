package dev.erebus.client.render.font;

import dev.erebus.client.Erebus;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Text drawing for the whole client. Uses Erebus Sans when the theme's font option is on (and the font loaded),
 * otherwise Minecraft's font. Both share the same 9-unit line box, so layouts work with either.
 */
public final class Text {
    private Text() {
    }

    public static boolean custom() {
        return Erebus.theme().customFont && ErebusFont.available();
    }

    private static Font mcFont() {
        return Minecraft.getInstance().font;
    }

    public static int width(String s) {
        return width(s, false);
    }

    /** Measured widths, so the same labels and wrapped lines aren't re-measured every frame. */
    private static final int WIDTH_CACHE_LIMIT = 4096;
    private static final java.util.Map<String, Integer> WIDTHS = lru();
    private static final java.util.Map<String, Integer> BOLD_WIDTHS = lru();
    /** What the cached widths were measured with: the font in use and vanilla's Unicode-font option. */
    private static boolean widthsForCustomFont;
    private static boolean widthsForUnicode;

    /** Least-recently-used first out, so text that changes every frame (coords, timers) doesn't push out the labels. */
    private static java.util.Map<String, Integer> lru() {
        return new java.util.LinkedHashMap<>(256, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(java.util.Map.Entry<String, Integer> eldest) {
                return size() > WIDTH_CACHE_LIMIT;
            }
        };
    }

    /** Forget measured widths, for when the font itself changes (a resource reload). */
    public static void clearWidths() {
        WIDTHS.clear();
        BOLD_WIDTHS.clear();
    }

    public static int width(String s, boolean bold) {
        if (s == null || s.isEmpty()) return 0;
        boolean custom = custom();
        boolean unicode = !custom && Minecraft.getInstance().options.forceUnicodeFont().get();
        if (custom != widthsForCustomFont || unicode != widthsForUnicode) {
            widthsForCustomFont = custom;
            widthsForUnicode = unicode;
            clearWidths();
        }
        java.util.Map<String, Integer> cache = bold ? BOLD_WIDTHS : WIDTHS;
        Integer cached = cache.get(s);
        if (cached != null) return cached;
        int w = custom
                ? (int) Math.ceil(ErebusFont.width(s, bold))
                : bold ? mcFont().width(Component.literal(s).withStyle(ChatFormatting.BOLD)) : mcFont().width(s);
        cache.put(s, w);
        return w;
    }

    /** Draws text with the line box's top-left at (x, y); returns the width drawn. */
    public static int draw(GuiGraphicsExtractor g, String s, int x, int y, int color, boolean bold, boolean shadow) {
        if (s == null || s.isEmpty()) return 0;
        if (custom()) {
            ErebusFont.draw(g, s, x, y, color, bold, shadow);
            return width(s, bold); // the same rounding as width(), so drawn and measured runs add up alike
        }
        if (bold) {
            Component c = Component.literal(s).withStyle(ChatFormatting.BOLD);
            g.text(mcFont(), c, x, y, color, shadow);
            return mcFont().width(c);
        }
        g.text(mcFont(), s, x, y, color, shadow);
        return mcFont().width(s);
    }

    /** Draws an icon glyph whose box is {@code size} GUI units tall, with its top-left at (x, y). */
    public static void icon(GuiGraphicsExtractor g, Icon icon, float x, float y, float size, int color) {
        if (!ErebusFont.available()) return;
        // icons are drawn 0..700 units above the baseline; size the em so that box is `size` tall
        float em = size / 0.7f;
        ErebusFont.draw(g, icon.glyph, x, y + size - ErebusFont.BASELINE * em / ErebusFont.SIZE, color, false, false, em);
    }

    public static float iconWidth(float size) {
        return size / 0.7f * 0.76f;
    }

    public static String ellipsize(String s, int maxWidth, boolean bold) {
        if (width(s, bold) <= maxWidth) return s;
        String dots = "…";
        int dw = width(dots, bold);
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (width(s.substring(0, mid), bold) + dw <= maxWidth) lo = mid;
            else hi = mid - 1;
        }
        return s.substring(0, lo).stripTrailing() + dots;
    }

    /** Word-wraps text to lines no wider than {@code maxWidth}. */
    public static List<String> wrap(String s, int maxWidth) {
        List<String> lines = new ArrayList<>();
        int space = width(" ", false);
        for (String paragraph : s.split("\n", -1)) {
            StringBuilder line = new StringBuilder();
            int lineWidth = 0;
            for (String word : paragraph.split(" ")) {
                int wordWidth = width(word, false);
                if (line.length() > 0 && lineWidth + space + wordWidth > maxWidth) {
                    lines.add(line.toString());
                    line.setLength(0);
                    line.append(word);
                    lineWidth = wordWidth;
                } else {
                    if (line.length() > 0) {
                        line.append(' ');
                        lineWidth += space;
                    }
                    line.append(word);
                    lineWidth += wordWidth;
                }
            }
            lines.add(line.toString());
        }
        return lines;
    }
}
