package dev.erebus.client.macro;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A small arithmetic language for macro values: numbers, user variables, the game values a macro can read, the
 * operators {@code + - * / % ^}, parentheses, and functions such as {@code gauss(mean, sd)}, {@code rand(a, b)},
 * {@code min}, {@code max} and {@code clamp}. {@code "4 + gauss(2, 1)"} is a wait of about six ticks;
 * {@code "hits + 1"} counts.
 *
 * <p>An expression is parsed once and cached. Evaluating it never throws: an unknown variable is 0, a division by zero
 * is 0, and anything that comes out not a number is 0, so a typo in a macro can't stop it, only give a 0. A text that
 * doesn't parse keeps its error message for the editor and evaluates to 0.
 */
public final class Expr {
    /** Values the expression reads: user variables, then the game values. */
    public interface Scope {
        /** A user variable's value, or null when there's no such variable. */
        Double var(String name);

        /** A built-in value ({@code health}, {@code distance}...), or null when the name isn't one. */
        Double builtin(String name);

        /** A function taking text, like {@code on("Crystal Aura")} or {@code setting("Crystal Aura", "Min damage")}. */
        Double textFunction(String name, List<String> args);
    }

    /** Longest expression text kept (a hand-edited file can't make parsing unbounded). */
    public static final int MAX_LENGTH = 160;
    /** Deepest nesting of parentheses and calls. */
    private static final int MAX_DEPTH = 24;
    private static final Map<String, Expr> CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Expr> e) {
            return size() > 256;
        }
    };

    private final Node root;
    /** Why the text didn't parse, or null. */
    public final String error;

    private Expr(Node root, String error) {
        this.root = root;
        this.error = error;
    }

    /** The parsed form of {@code text} (cached), never null. A blank text is 0. */
    public static Expr of(String text) {
        String t = text == null ? "" : text.trim();
        if (t.length() > MAX_LENGTH) t = t.substring(0, MAX_LENGTH);
        Expr cached = CACHE.get(t);
        if (cached != null) return cached;
        Expr e;
        if (t.isEmpty()) e = new Expr(new Num(0), null);
        else {
            try {
                Parser p = new Parser(t);
                Node n = p.expression(0);
                p.skip();
                if (p.at < t.length()) throw new IllegalArgumentException("Unexpected '" + t.charAt(p.at) + "'.");
                e = new Expr(n, null);
            } catch (IllegalArgumentException ex) {
                e = new Expr(new Num(0), ex.getMessage());
            }
        }
        CACHE.put(t, e);
        return e;
    }

    /** The value, or 0 when the text didn't parse or the result isn't a finite number. */
    public double eval(Scope scope) {
        double v;
        try {
            v = root.eval(scope);
        } catch (RuntimeException ex) {
            return 0;
        }
        return Double.isFinite(v) ? v : 0;
    }

    /** Whether {@code text} uses {@code gauss(}, {@code rand(} or another random function (the editor shows a dice icon). */
    public static boolean random(String text) {
        if (text == null) return false;
        String t = text.toLowerCase(Locale.ROOT);
        return t.contains("gauss(") || t.contains("rand(") || t.contains("randint(") || t.contains("chance(");
    }

    /** A number as the editor shows it: whole numbers without a point, others to two places. */
    public static String format(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return Long.toString((long) v);
        return String.format(Locale.ROOT, "%.2f", v);
    }

    /** The names of the functions, for the editor's help line. */
    public static final String FUNCTIONS = "gauss(mean, sd), rand(a, b), randint(a, b), chance(pct), min, max, abs, round, floor, "
            + "ceil, clamp(x, lo, hi), sqrt, on(\"Module\"), setting(\"Module\", \"Setting\")";

    // =====================================================================================================
    // The tree
    // =====================================================================================================

    private interface Node {
        double eval(Scope s);
    }

    private record Num(double v) implements Node {
        public double eval(Scope s) {
            return v;
        }
    }

    private record Ref(String name) implements Node {
        public double eval(Scope s) {
            Double v = s.var(name);
            if (v != null) return v;
            Double b = s.builtin(name);
            return b == null ? 0 : b;
        }
    }

    private record Neg(Node a) implements Node {
        public double eval(Scope s) {
            return -a.eval(s);
        }
    }

    private record Bin(char op, Node a, Node b) implements Node {
        public double eval(Scope s) {
            double x = a.eval(s), y = b.eval(s);
            return switch (op) {
                case '+' -> x + y;
                case '-' -> x - y;
                case '*' -> x * y;
                case '/' -> y == 0 ? 0 : x / y;
                case '%' -> y == 0 ? 0 : x % y;
                case '^' -> Math.pow(x, y);
                default -> 0;
            };
        }
    }

    private record Call(String name, List<Node> args, List<String> texts) implements Node {
        public double eval(Scope s) {
            if (texts != null) {
                Double v = s.textFunction(name, texts);
                return v == null ? 0 : v;
            }
            double[] a = new double[args.size()];
            for (int i = 0; i < a.length; i++) a[i] = args.get(i).eval(s);
            ThreadLocalRandom r = ThreadLocalRandom.current();
            return switch (name) {
                // the Gaussian primitive: mean + sd·N(0,1), the shape a human's timing scatters in
                case "gauss" -> arg(a, 0) + Math.abs(arg(a, 1)) * r.nextGaussian();
                case "rand" -> {
                    double lo = Math.min(arg(a, 0), arg(a, 1)), hi = Math.max(arg(a, 0), arg(a, 1));
                    yield hi > lo ? lo + r.nextDouble() * (hi - lo) : lo;
                }
                case "randint" -> {
                    long lo = Math.round(Math.min(arg(a, 0), arg(a, 1))), hi = Math.round(Math.max(arg(a, 0), arg(a, 1)));
                    yield lo + (hi > lo ? r.nextLong(hi - lo + 1) : 0);
                }
                case "chance" -> r.nextDouble() * 100 < arg(a, 0) ? 1 : 0;
                case "min" -> {
                    double m = a.length == 0 ? 0 : a[0];
                    for (double v : a) m = Math.min(m, v);
                    yield m;
                }
                case "max" -> {
                    double m = a.length == 0 ? 0 : a[0];
                    for (double v : a) m = Math.max(m, v);
                    yield m;
                }
                case "abs" -> Math.abs(arg(a, 0));
                case "round" -> {
                    double v = arg(a, 0);
                    // half away from zero: round(2.5) is 3 and round(-2.5) is -3, the way people read it
                    yield Math.copySign(Math.floor(Math.abs(v) + 0.5), v);
                }
                case "floor" -> Math.floor(arg(a, 0));
                case "ceil" -> Math.ceil(arg(a, 0));
                case "sqrt" -> Math.sqrt(Math.max(0, arg(a, 0)));
                case "clamp" -> Math.max(arg(a, 1), Math.min(arg(a, 2), arg(a, 0)));
                default -> 0;
            };
        }

        private static double arg(double[] a, int i) {
            return i < a.length ? a[i] : 0;
        }
    }

    // =====================================================================================================
    // Parsing (precedence climbing)
    // =====================================================================================================

    private static final class Parser {
        final String s;
        int at;
        int depth;

        Parser(String s) {
            this.s = s;
        }

        void skip() {
            while (at < s.length() && Character.isWhitespace(s.charAt(at))) at++;
        }

        static int precedence(char op) {
            return switch (op) {
                case '+', '-' -> 1;
                case '*', '/', '%' -> 2;
                case '^' -> 3;
                default -> -1;
            };
        }

        Node expression(int minPrec) {
            if (++depth > MAX_DEPTH) throw new IllegalArgumentException("Too many nested brackets.");
            Node left = unary();
            while (true) {
                skip();
                if (at >= s.length()) break;
                char op = s.charAt(at);
                int p = precedence(op);
                if (p < 0 || p < minPrec) break;
                at++;
                // ^ is right-associative: 2^3^2 is 2^9
                Node right = expression(op == '^' ? p : p + 1);
                left = new Bin(op, left, right);
            }
            depth--;
            return left;
        }

        Node unary() {
            skip();
            // unary minus binds looser than ^, as in maths: -3^2 is -(3^2), while 2^-3 still parses through expression()
            if (at < s.length() && s.charAt(at) == '-') {
                at++;
                return new Bin('-', new Num(0), expression(3));
            }
            if (at < s.length() && s.charAt(at) == '+') {
                at++;
                return expression(3);
            }
            return primary();
        }

        Node primary() {
            skip();
            if (at >= s.length()) throw new IllegalArgumentException("Missing value at the end.");
            char c = s.charAt(at);
            if (c == '(') {
                at++;
                Node n = expression(0);
                expect(')');
                return n;
            }
            if (Character.isDigit(c) || c == '.') {
                int start = at;
                while (at < s.length() && (Character.isDigit(s.charAt(at)) || s.charAt(at) == '.')) at++;
                try {
                    return new Num(Double.parseDouble(s.substring(start, at)));
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException("'" + s.substring(start, at) + "' is not a number.");
                }
            }
            if (Character.isLetter(c) || c == '_' || c == '$') {
                int start = at;
                if (c == '$') at++; // $name is the same variable as name, for readability
                while (at < s.length() && (Character.isLetterOrDigit(s.charAt(at)) || s.charAt(at) == '_')) at++;
                String name = s.substring(start, at).replace("$", "").toLowerCase(Locale.ROOT);
                if (name.isEmpty()) throw new IllegalArgumentException("Missing variable name after $.");
                skip();
                if (at < s.length() && s.charAt(at) == '(') {
                    at++;
                    return call(name);
                }
                return new Ref(name);
            }
            throw new IllegalArgumentException("Unexpected '" + c + "'.");
        }

        Node call(String name) {
            List<Node> args = new ArrayList<>();
            List<String> texts = null;
            skip();
            if (at < s.length() && s.charAt(at) == ')') {
                at++;
                return new Call(name, args, null);
            }
            while (true) {
                skip();
                if (at < s.length() && s.charAt(at) == '"') { // a text argument: on("Crystal Aura")
                    int end = s.indexOf('"', at + 1);
                    if (end < 0) throw new IllegalArgumentException("Missing closing quote.");
                    if (texts == null) texts = new ArrayList<>();
                    texts.add(s.substring(at + 1, end));
                    at = end + 1;
                } else {
                    if (texts != null) throw new IllegalArgumentException(name + "() only accepts text.");
                    args.add(expression(0));
                }
                if (args.size() + (texts == null ? 0 : texts.size()) > 8) throw new IllegalArgumentException("Too many arguments.");
                skip();
                if (at < s.length() && s.charAt(at) == ',') {
                    at++;
                    continue;
                }
                expect(')');
                break;
            }
            if (texts != null && !args.isEmpty()) throw new IllegalArgumentException(name + "() only accepts text.");
            if (texts == null && !KNOWN.contains(name)) throw new IllegalArgumentException("Unknown function " + name + "().");
            return new Call(name, args, texts);
        }

        void expect(char c) {
            skip();
            if (at >= s.length() || s.charAt(at) != c) throw new IllegalArgumentException("Missing '" + c + "'.");
            at++;
        }
    }

    private static final java.util.Set<String> KNOWN = java.util.Set.of("gauss", "rand", "randint", "chance", "min", "max",
            "abs", "round", "floor", "ceil", "sqrt", "clamp");
}
