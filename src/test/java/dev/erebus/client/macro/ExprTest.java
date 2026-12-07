package dev.erebus.client.macro;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The macro expression language: precedence, functions, variables, and that nothing ever throws. */
class ExprTest {
    private final Map<String, Double> vars = new HashMap<>();
    private final Expr.Scope scope = new Expr.Scope() {
        public Double var(String name) {
            return vars.get(name);
        }

        public Double builtin(String name) {
            return name.equals("health") ? 15.0 : null;
        }

        public Double textFunction(String name, List<String> args) {
            return name.equals("on") && args.equals(List.of("Crystal Aura")) ? 1.0 : 0.0;
        }
    };

    private double eval(String s) {
        Expr e = Expr.of(s);
        assertNull(e.error, () -> s + ": " + e.error);
        return e.eval(scope);
    }

    @Test
    void arithmeticAndPrecedence() {
        assertEquals(14, eval("2 + 3 * 4"));
        assertEquals(20, eval("(2 + 3) * 4"));
        assertEquals(512, eval("2 ^ 3 ^ 2")); // right-associative
        assertEquals(-4, eval("-2 * 2"));
        assertEquals(1, eval("7 % 3"));
        assertEquals(2.5, eval("5 / 2"));
        assertEquals(0, eval("5 / 0")); // never infinity
        assertEquals(0, eval("5 % 0"));
        assertEquals(0, eval(""));
    }

    @Test
    void variablesAndBuiltins() {
        vars.put("hits", 3.0);
        assertEquals(4, eval("hits + 1"));
        assertEquals(4, eval("$hits + 1"));
        assertEquals(0, eval("missing"));
        assertEquals(16, eval("health + 1"));
        assertEquals(1, eval("on(\"Crystal Aura\")"));
    }

    @Test
    void functions() {
        assertEquals(1, eval("min(4, 1, 3)"));
        assertEquals(4, eval("max(4, 1, 3)"));
        assertEquals(3, eval("abs(-3)"));
        assertEquals(5, eval("clamp(9, 0, 5)"));
        assertEquals(2, eval("floor(2.7)"));
        assertEquals(3, eval("ceil(2.1)"));
        assertEquals(3, eval("sqrt(9)"));
        for (int i = 0; i < 200; i++) {
            double r = eval("rand(2, 5)");
            assertTrue(r >= 2 && r <= 5);
            double k = eval("randint(1, 3)");
            assertTrue(k == 1 || k == 2 || k == 3);
        }
    }

    @Test
    void gaussianHasItsMeanAndSpread() {
        int n = 20000;
        double sum = 0, sq = 0;
        for (int i = 0; i < n; i++) {
            double v = eval("gauss(10, 2)");
            sum += v;
            sq += v * v;
        }
        double mean = sum / n, sd = Math.sqrt(sq / n - mean * mean);
        assertEquals(10, mean, 0.1);
        assertEquals(2, sd, 0.1);
    }

    @Test
    void roundingIsHalfAwayFromZero() {
        assertEquals(3, eval("round(2.5)"));
        assertEquals(-3, eval("round(-2.5)"));
        assertEquals(2, eval("round(2.4)"));
    }

    @Test
    void unaryMinusBindsLooserThanPower() {
        assertEquals(-9, eval("-3 ^ 2"));
        assertEquals(0.25, eval("2 ^ -2"));
        assertEquals(4, eval("--2 ^ 2"));
        assertEquals(-4, eval("-2 * 2"));
        assertEquals(-1, eval("-7 % 3"));
    }

    @Test
    void errorsAreReportedNotThrown() {
        for (String bad : new String[]{"2 +", "(1 + 2", "nope(1)", "1 $", "on(\"a\", 2)", "\"x\""}) {
            Expr e = Expr.of(bad);
            assertNotNull(e.error, bad);
            assertEquals(0, e.eval(scope));
        }
    }
}
