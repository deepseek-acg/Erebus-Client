package dev.erebus.client.gui;

import dev.erebus.client.Erebus;

/** Touch mode: menus for a finger instead of a mouse. */
public final class Touch {
    private static final boolean PHONE = phone(System.getProperty("os.version"), System.getenv().keySet());

    private Touch() {
    }

    public static boolean on() {
        return Erebus.client().touchMode.get();
    }

    /** {@code touch} in Touch mode, else {@code mouse}: for sizes. */
    public static int size(int mouse, int touch) {
        return on() ? touch : mouse;
    }

    /** What a right-click is called, to say it in a tip. */
    public static String rightClick() {
        return on() ? "hold" : "right-click";
    }

    /** Whether the game's pause screen gets Erebus's buttons: with Touch mode, and on a phone before it is found. */
    public static boolean pauseButtons() {
        return PHONE || on();
    }

    /**
     * Whether the game seems to run on a phone, going by what Android launchers for Java Edition set. Only used to
     * offer a way into the menu without a key, so a wrong guess does no harm.
     */
    static boolean phone(String osVersion, Iterable<String> env) {
        if (osVersion != null && osVersion.toLowerCase(java.util.Locale.ROOT).startsWith("android")) return true;
        for (String name : env) if (name.startsWith("POJAV") || name.equals("ANDROID_ROOT")) return true;
        return false;
    }
}
