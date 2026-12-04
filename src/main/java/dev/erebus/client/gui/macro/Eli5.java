package dev.erebus.client.gui.macro;

import dev.erebus.client.Erebus;
import dev.erebus.client.macro.Condition;
import dev.erebus.client.macro.Expr;
import dev.erebus.client.macro.Macro;
import dev.erebus.client.macro.Step;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.theme.ThemeColor;

/**
 * The words, colors and theme of the Macro Editor's ELI5 mode: the same macros told in plain words ("hit!", "wait 4
 * ticks", "if a player is close"), each kind of step in the color of its family, on a bright, light page. Only the
 * editor's look changes: the steps and conditions are the very ones the normal editor saves and runs.
 */
final class Eli5 {
    private Eli5() {
    }

    /** Whether the editor is in ELI5 mode. */
    static boolean on() {
        return Erebus.client().eli5.get();
    }

    // =====================================================================================================
    // Theme
    // =====================================================================================================

    private static Theme theme;

    /** A bright, light theme of its own, so the editor reads like a toy box whatever theme the client wears. */
    static Theme theme() {
        if (theme == null) {
            Theme t = new Theme();
            // a new Theme applies its preset, which also sets the client-wide animation switch: put the player's back
            dev.erebus.client.util.Anim.Animations.set(Erebus.theme().animations);
            t.set(ThemeColor.BACKGROUND, 0xFFF4F6FB);
            t.set(ThemeColor.HEADER, 0xFFFFFFFF);
            t.set(ThemeColor.BORDER, 0xFFD6DCEA);
            t.set(ThemeColor.TEXT, 0xFF2C3350);
            t.set(ThemeColor.TEXT_DIM, 0xFF737C99);
            t.set(ThemeColor.ACCENT, 0xFF7457F5);
            t.set(ThemeColor.ACCENT_2, 0xFFFF9233);
            t.set(ThemeColor.HUD_BACKGROUND, 0xCCFFFFFF);
            t.radius = 8;
            t.light = true;
            theme = t;
        }
        // follows the client's animation switch (the field only: Anim's global switch is the client theme's to set)
        theme.animations = Erebus.theme().animations;
        return theme;
    }

    /** The canvas the blocks sit on. */
    static final int CANVAS = 0xFFFBFCFF;

    // =====================================================================================================
    // Families: a color per kind of step, like crayons in a box
    // =====================================================================================================

    enum Family {
        ACTIONS("Do", 0xFF3D86F5, Icon.CROSSHAIR),
        CONTROL("Control", 0xFFFF9A2E, Icon.SLIDERS),
        NUMBERS("Math", 0xFFF0644A, Icon.PIN),
        MODULES("Mods", 0xFF8C68EE, Icon.CHECK),
        TALK("Talk", 0xFFDB5DB4, Icon.INFO);

        final String label;
        final int color;
        final Icon icon;

        Family(String label, int color, Icon icon) {
            this.label = label;
            this.color = color;
            this.icon = icon;
        }
    }

    /** The color of the "when" block on top of every script. */
    static final int WHEN = 0xFF22B573;

    static Family family(Step.Kind k) {
        return switch (k) {
            case ATTACK, USE, JUMP, SNEAK, RELEASE, SLOT -> Family.ACTIONS;
            case WAIT, WAIT_UNTIL, IF, LOOP, STOP -> Family.CONTROL;
            case SET -> Family.NUMBERS;
            case MODULE, SETTING, CALL -> Family.MODULES;
            case NOTIFY -> Family.TALK;
        };
    }

    static int color(Step.Kind k) {
        return family(k).color;
    }

    // =====================================================================================================
    // Words
    // =====================================================================================================

    /** A step kind's name in plain words, for pickers and the palette. */
    static String label(Step.Kind k) {
        return switch (k) {
            case ATTACK -> "Hit!";
            case USE -> "Use my item";
            case JUMP -> "Jump!";
            case SNEAK -> "Crouch / stand up";
            case RELEASE -> "Let go of keys";
            case SLOT -> "Hold hotbar slot";
            case WAIT -> "Wait a bit";
            case IF -> "If ... then";
            case LOOP -> "Repeat";
            case WAIT_UNTIL -> "Wait until";
            case SET -> "Set a number";
            case MODULE -> "Turn a module on/off";
            case SETTING -> "Change a module setting";
            case CALL -> "Do another macro";
            case NOTIFY -> "Say something";
            case STOP -> "Stop";
        };
    }

    static String hint(Step.Kind k) {
        return switch (k) {
            case ATTACK -> "Swings once, just like when you left-click.";
            case USE -> "Uses what's in your hand once, just like when you right-click.";
            case JUMP -> "Hops once, just like pressing the jump key.";
            case SNEAK -> "Crouches if you're standing, stands up if you're crouching.";
            case RELEASE -> "Lets go of crouch and jump if the macro was holding them.";
            case SLOT -> "Picks a slot in your hotbar, like pressing its number key.";
            case WAIT -> "Waits a little before the next block. 20 ticks is one second.";
            case IF -> "Only does the blocks inside when the test is true. Otherwise it skips them.";
            case LOOP -> "Does the blocks inside again and again: a number of times, or while a test is true.";
            case WAIT_UNTIL -> "Waits until the test is true, then carries on.";
            case SET -> "Remembers a number under a name, so other blocks can use it.";
            case MODULE -> "Switches one of Erebus's modules on or off.";
            case SETTING -> "Changes one of a module's settings to a new number.";
            case CALL -> "Does all the blocks of another macro, then comes back here.";
            case NOTIFY -> "Pops up a little message on your screen.";
            case STOP -> "Stops this macro right here.";
        };
    }

    /** A test's name in plain words. */
    static String label(Condition.Kind k) {
        return switch (k) {
            case AND -> "All of these are true";
            case OR -> "Any of these is true";
            case PLAYER_IN_REACH -> "A player is close";
            case PLAYER_UNDER_CROSSHAIR -> "I'm looking at a player";
            case MOB_IN_REACH -> "A mob is close";
            case HEALTH_BELOW -> "My health is low";
            case RANDOM -> "Lucky chance";
            case COMPARE -> "Compare two numbers";
            case MODULE_ON -> "A module is on";
        };
    }

    /** What starts the macro, as the end of a sentence that begins with "when". */
    static String trigger(Macro.Trigger t) {
        return switch (t) {
            case KEY -> "I press a key";
            case ATTACK -> "I hit something";
            case HURT -> "I get hurt";
            case POP -> "my totem pops";
            case ENEMY_POP -> "someone's totem pops";
            case JOIN -> "I join a world";
            case MODULE_ON -> "a module turns on";
            case MODULE_OFF -> "a module turns off";
            case INTERVAL -> "a timer ticks";
            case HEALTH_BELOW -> "my health gets low";
        };
    }

    static String triggerHint(Macro.Trigger t) {
        return switch (t) {
            case KEY -> "Pick a key below. Pressing it starts the macro.";
            case ATTACK -> "Starts every time you hit a player or a mob.";
            case HURT -> "Starts every time you take damage.";
            case POP -> "Starts when your totem of undying saves you.";
            case ENEMY_POP -> "Starts when a player near you uses up a totem.";
            case JOIN -> "Starts when you join a server or a world, or go through a portal.";
            case MODULE_ON -> "Starts when the module you pick switches on.";
            case MODULE_OFF -> "Starts when the module you pick switches off.";
            case INTERVAL -> "Starts again and again, every so many ticks. 20 ticks is one second.";
            case HEALTH_BELOW -> "Starts when your health falls under the number you pick.";
        };
    }

    // =====================================================================================================
    // Block text: words with values in white bubbles
    // =====================================================================================================

    /** One piece of a block's text: plain words, or a value drawn in a bubble. */
    record Part(String text, boolean bubble) {
        static Part w(String text) {
            return new Part(text, false);
        }

        static Part v(String text) {
            return new Part(text == null || text.isBlank() ? "?" : clip(text), true);
        }
    }

    /** The sentence on the "when" block. */
    static java.util.List<Part> when(Macro m) {
        java.util.List<Part> p = new java.util.ArrayList<>();
        p.add(Part.w("when"));
        switch (m.trigger) {
            case KEY -> {
                p.add(Part.w("I press"));
                p.add(Part.v(m.key >= 0 ? KeybindSetting.keyName(m.key) : "a key"));
            }
            case MODULE_ON, MODULE_OFF -> {
                p.add(Part.v(m.triggerText));
                p.add(Part.w(m.trigger == Macro.Trigger.MODULE_ON ? "turns on" : "turns off"));
            }
            case INTERVAL -> {
                p.add(Part.w("every"));
                p.add(Part.v(String.valueOf((int) m.triggerValue)));
                p.add(Part.w("ticks"));
            }
            case HEALTH_BELOW -> {
                p.add(Part.w("my health is under"));
                p.add(Part.v(String.valueOf((int) m.triggerValue)));
            }
            default -> p.add(Part.w(trigger(m.trigger)));
        }
        return p;
    }

    /** The sentence on a step's block. */
    static java.util.List<Part> parts(Step s) {
        java.util.List<Part> p = new java.util.ArrayList<>();
        switch (s.kind) {
            case ATTACK -> p.add(Part.w("hit!"));
            case USE -> p.add(Part.w("use my item"));
            case JUMP -> p.add(Part.w("jump!"));
            case SNEAK -> p.add(Part.w("crouch / stand up"));
            case RELEASE -> p.add(Part.w("let go of keys"));
            case SLOT -> {
                p.add(Part.w("hold slot"));
                p.add(Part.v(String.valueOf(s.slot)));
            }
            case WAIT -> {
                p.add(Part.w("wait"));
                if (s.expr != null && !s.expr.isBlank()) {
                    p.add(Part.v(s.expr));
                } else {
                    p.add(Part.v(String.valueOf(s.ticks)));
                    if (s.extra > 0) {
                        p.add(Part.w(s.gaussian ? "give or take" : "plus up to"));
                        p.add(Part.v(String.valueOf(s.extra)));
                    }
                }
                p.add(Part.w("ticks"));
            }
            case IF -> {
                p.add(Part.w("if"));
                p.add(test(s.when));
                p.add(Part.w("then"));
            }
            case LOOP -> {
                if (s.loopWhile) {
                    p.add(Part.w("repeat while"));
                    p.add(test(s.when));
                } else {
                    p.add(Part.w("repeat"));
                    p.add(Part.v(s.expr == null || s.expr.isBlank() ? "1" : s.expr));
                    p.add(Part.w("times"));
                }
            }
            case WAIT_UNTIL -> {
                p.add(Part.w("wait until"));
                p.add(test(s.when));
            }
            case SET -> {
                p.add(Part.w("set"));
                p.add(Part.v(s.var));
                p.add(Part.w("to"));
                p.add(Part.v(s.expr == null || s.expr.isBlank() ? "0" : s.expr));
            }
            case MODULE -> {
                p.add(Part.w(s.action == 2 ? "flip" : "turn"));
                p.add(Part.v(s.module));
                if (s.action != 2) p.add(Part.w(s.action == 0 ? "on" : "off"));
            }
            case SETTING -> {
                p.add(Part.w("set"));
                p.add(Part.v(s.module));
                p.add(Part.v(s.setting));
                p.add(Part.w("to"));
                p.add(Part.v(s.expr));
            }
            case CALL -> {
                p.add(Part.w("do macro"));
                p.add(Part.v(s.module));
            }
            case NOTIFY -> {
                p.add(Part.w("say"));
                p.add(Part.v(s.text));
            }
            case STOP -> p.add(Part.w("stop this macro"));
        }
        return p;
    }

    /** A test (an AND/OR group) as the words in its bubble: its one test, or how many of how many. */
    static Part test(Condition group) {
        if (group == null || group.children == null || group.children.isEmpty()) {
            return Part.v(group != null && group.kind == Condition.Kind.OR ? "never" : "always");
        }
        if (group.children.size() == 1) return Part.v(test1(group.children.get(0)));
        return Part.v((group.kind == Condition.Kind.OR ? "any of " : "all of ") + group.children.size() + " tests");
    }

    private static String test1(Condition c) {
        return switch (c.kind) {
            case AND, OR -> (c.kind == Condition.Kind.OR ? "any of " : "all of ") + c.children.size();
            case PLAYER_IN_REACH -> "player in " + Expr.format(c.snapped()) + " blocks";
            case PLAYER_UNDER_CROSSHAIR -> "looking at a player";
            case MOB_IN_REACH -> "mob in " + Expr.format(c.snapped()) + " blocks";
            case HEALTH_BELOW -> "health under " + Expr.format(c.snapped());
            case RANDOM -> Expr.format(c.snapped()) + "% lucky";
            case COMPARE -> c.left + " " + c.op + " " + c.right;
            case MODULE_ON -> (c.module == null || c.module.isBlank() ? "?" : c.module) + " is on";
        };
    }

    private static String clip(String s) {
        return s.length() > 18 ? s.substring(0, 17) + "…" : s;
    }
}
