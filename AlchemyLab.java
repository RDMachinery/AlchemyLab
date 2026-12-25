import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.function.*;

/**
 * ALCHEMY LAB
 *
 * Can there be organisation without any single thing copying itself?
 *
 * Tab one is an artificial chemistry after Walter Fontana and Leo Buss ("The
 * Arrival of the Fittest", 1994). Every molecule is a function, written in the
 * lambda calculus. Two molecules collide by applying the first to the second,
 * and whatever comes out is a new molecule. Nothing is rewarded.
 *
 * Tab two, The Shore, lays that soup out on a grid, where molecules meet only
 * their neighbours, and asks what becomes of it with and without stirring.
 *
 * Tab three holds Stuart Kauffman's random Boolean networks ("order for free"),
 * with instruments for measuring what that order costs, and a switch that makes
 * the very same network run backwards.
 *
 * Run it with:        java AlchemyLab.java          (Java 17 or later)
 * Check the science:  java AlchemyLab.java --selftest
 */
public class AlchemyLab {

    // =====================================================================
    //  1. MOLECULES: lambda-calculus terms
    // =====================================================================

    static final int VAR = 0, LAM = 1, APP = 2;

    /**
     * An immutable lambda term. Variables carry no names: a variable is a number
     * saying how many lambdas out its binder lies (de Bruijn's notation), so two
     * molecules that differ only in lettering are the same molecule.
     */
    static final class Term {
        final int kind, index;      // index is used by variables only
        final Term a, b;            // LAM: a is the body.  APP: a applied to b.
        final int size, free;       // free = 0 means no loose variables
        final int hash;

        private Term(int kind, int index, Term a, Term b, int size, int free, int hash) {
            this.kind = kind; this.index = index; this.a = a; this.b = b;
            this.size = size; this.free = free; this.hash = hash;
        }
        static Term var(int i) { return new Term(VAR, i, null, null, 1, i + 1, i * 31 + 7); }
        static Term lam(Term body) {
            return new Term(LAM, 0, body, null, body.size + 1, Math.max(0, body.free - 1), body.hash * 1000003 + 0x5bd1);
        }
        static Term app(Term f, Term x) {
            return new Term(APP, 0, f, x, f.size + x.size + 1, Math.max(f.free, x.free),
                    (f.hash * 92821) ^ (x.hash * 486187739 + 13));
        }
        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object o) { return o == this || (o instanceof Term t && same(this, t)); }
        private static boolean same(Term x, Term y) {
            if (x == y) return true;
            if (x.hash != y.hash || x.kind != y.kind || x.size != y.size) return false;
            if (x.kind == VAR) return x.index == y.index;
            return same(x.a, y.a) && (x.kind == LAM || same(x.b, y.b));
        }
        /** Number of lambdas at the front: the molecule's rung on its ladder. */
        int rung() { int n = 0; for (Term t = this; t.kind == LAM; t = t.a) n++; return n; }
        /** What is left when the front lambdas are removed: the molecule's family. */
        Term core() { Term t = this; while (t.kind == LAM) t = t.a; return t; }
        /** How many times a function uses the thing it is given. */
        int usesOfArgument() { return kind == LAM ? count(a, 0) : 0; }
        private static int count(Term t, int depth) {
            if (t.free <= depth) return 0;
            if (t.kind == VAR) return t.index == depth ? 1 : 0;
            return t.kind == LAM ? count(t.a, depth + 1) : count(t.a, depth) + count(t.b, depth);
        }
        @Override public String toString() { return print(this, 0); }
    }

    static String name(int i) { return (char) ('a' + i % 26) + (i >= 26 ? "" + i / 26 : ""); }

    /** Ordinary notation, with neighbouring lambdas run together: λabc.a */
    static String print(Term t, int depth) {
        if (t.kind == VAR) return name(depth - 1 - t.index);
        if (t.kind == LAM) {
            StringBuilder s = new StringBuilder("λ");
            while (t.kind == LAM) { s.append(name(depth++)); t = t.a; }
            return s.append('.').append(print(t, depth)).toString();
        }
        String f = print(t.a, depth), x = print(t.b, depth);
        return (t.a.kind == LAM ? "(" + f + ")" : f) + " " + (t.b.kind == VAR ? x : "(" + x + ")");
    }

    /** Reads what print() writes, so you can put molecules of your own in the soup. "\" works for λ. */
    static final class Parser {
        final String s; int p;
        Parser(String s) { this.s = s; }
        static Term read(String s) {
            Parser q = new Parser(s);
            Term t = q.expr(new ArrayList<>());
            q.space();
            if (q.p < s.length()) throw new IllegalArgumentException("I don't understand '" + s.charAt(q.p) + "' at position " + (q.p + 1) + ".");
            return t;
        }
        void space() { while (p < s.length() && Character.isWhitespace(s.charAt(p))) p++; }
        char peek() { space(); return p < s.length() ? s.charAt(p) : 0; }
        String ident() {
            int from = p++;
            while (p < s.length() && Character.isDigit(s.charAt(p))) p++;
            return s.substring(from, p);
        }
        Term expr(List<String> scope) {
            Term t = null;
            while (true) {
                char c = peek();
                Term x;
                if (c == 'λ' || c == '\\') {
                    p++;
                    int added = 0;
                    while (peek() >= 'a' && peek() <= 'z') { scope.add(ident()); added++; }
                    if (added == 0) throw new IllegalArgumentException("A λ needs at least one letter after it, as in λa.a");
                    if (peek() != '.') throw new IllegalArgumentException("Expected a dot after the letters of a λ, as in λa.a");
                    p++;
                    x = expr(scope);
                    for (int i = 0; i < added; i++) { scope.remove(scope.size() - 1); x = Term.lam(x); }
                } else if (c == '(') {
                    p++; x = expr(scope);
                    if (peek() != ')') throw new IllegalArgumentException("There is a bracket left open.");
                    p++;
                } else if (c >= 'a' && c <= 'z') {
                    String id = ident();
                    int at = scope.lastIndexOf(id);
                    if (at < 0) throw new IllegalArgumentException("'" + id + "' is loose: every letter needs a λ that introduces it.");
                    x = Term.var(scope.size() - 1 - at);
                } else if (t == null) throw new IllegalArgumentException("Something is missing. Try λa.a or λab.a");
                else return t;
                t = t == null ? x : Term.app(t, x);
            }
        }
    }

    // =====================================================================
    //  2. REACTIONS: reducing a collision to its simplest form
    // =====================================================================

    /** Some collisions never finish, or explode. These limits turn them into harmless bounces. */
    static final int MAX_STEPS = 500, MAX_WORKING = 4000, MAX_PRODUCT = 300;

    static final class TooMuch extends RuntimeException { TooMuch() { super(null, null, false, false); } }
    private static final TooMuch TOO_MUCH = new TooMuch();

    static final class Reducer {
        int steps;

        /** A applied to B, worked out until nothing is left to do. Null if it ran past a limit. */
        Term collide(Term a, Term b) { return normal(Term.app(a, b)); }

        Term normal(Term t) {
            steps = 0;
            try { Term r = full(t); return r.size > MAX_PRODUCT ? null : r; } catch (TooMuch e) { return null; }
        }
        private Term full(Term t) {
            t = head(t);
            return t.kind == VAR ? t : t.kind == LAM ? Term.lam(full(t.a)) : Term.app(stuck(t.a), full(t.b));
        }
        private Term stuck(Term t) { return t.kind == VAR ? t : Term.app(stuck(t.a), full(t.b)); }
        private Term head(Term t) {
            while (t.kind == APP) {
                Term f = head(t.a);
                if (f.kind != LAM) return f == t.a ? t : Term.app(f, t.b);
                if (++steps > MAX_STEPS) throw TOO_MUCH;
                t = substitute(f.a, 0, t.b);
                if (t.size > MAX_WORKING) throw TOO_MUCH;
            }
            return t;
        }
        private static Term substitute(Term t, int depth, Term x) {
            if (t.free <= depth) return t;                       // nothing in here refers outwards
            if (t.kind == VAR) return t.index == depth ? shift(x, 0, depth) : Term.var(t.index - 1);
            if (t.kind == LAM) return Term.lam(substitute(t.a, depth + 1, x));
            return Term.app(substitute(t.a, depth, x), substitute(t.b, depth, x));
        }
        private static Term shift(Term t, int cut, int by) {
            if (t.free <= cut || by == 0) return t;
            if (t.kind == VAR) return Term.var(t.index + by);
            if (t.kind == LAM) return Term.lam(shift(t.a, cut + 1, by));
            return Term.app(shift(t.a, cut, by), shift(t.b, cut, by));
        }
    }

    /** A random molecule, before it has been simplified. */
    static Term randomTerm(Random r, int depth, int scope) {
        if (scope > 0 && (depth <= 0 || r.nextDouble() < 0.35)) return Term.var(r.nextInt(scope));
        if (scope == 0 || r.nextDouble() < 0.5) return Term.lam(randomTerm(r, depth - 1, scope + 1));
        return Term.app(randomTerm(r, depth - 1, scope), randomTerm(r, depth - 1, scope));
    }

    // =====================================================================
    //  3. THE SOUP
    // =====================================================================

    static final class Species {
        final Term term, family; final int id, rung; int count; final long born;
        Species(Term t, int id, long born) { term = t; this.id = id; this.born = born; family = t.core(); rung = t.rung(); }
    }

    enum Outcome { NEW, KNOWN, COPY_BANNED, BOUNCE }

    /** One reading of the instruments, taken every thousand collisions. */
    record Reading(long time, int species, double novelty, double banned) {}

    static final class Soup {
        final int n; final Random rng; boolean banCopying;
        final Species[] slot; final long[] slotBorn;
        final Map<Term, Species> living = new HashMap<>();
        private final Map<Long, Object> known = new HashMap<>();   // reactions already worked out
        private static final Object NOTHING = new Object();
        final Reducer reducer = new Reducer();
        final List<Reading> history = new ArrayList<>();
        long time; private int nextId, winNew, winMade, winBanned, winAll; private int every = 1000;
        Term lastA, lastB, lastC; Outcome last;
        // knockout experiment
        final Set<Term> missing = new HashSet<>(); Term missingFamily; long knockedAt; int knockedKinds;
        String experiment = "";

        Soup(int n, long seed, boolean banCopying) {
            this.n = n; this.banCopying = banCopying; rng = new Random(seed);
            slot = new Species[n]; slotBorn = new long[n];
            Arrays.fill(slotBorn, -1_000_000);
            for (int i = 0; i < n; i++) place(i, randomMolecule());
        }
        Soup(int n, long seed, boolean banCopying, List<Term> recipe) {
            this.n = n; this.banCopying = banCopying; rng = new Random(seed);
            slot = new Species[n]; slotBorn = new long[n];
            Arrays.fill(slotBorn, -1_000_000);
            for (int i = 0; i < n; i++) place(i, recipe.get(i % recipe.size()));
        }
        Term randomMolecule() {
            while (true) {
                Term t = reducer.normal(randomTerm(rng, 8, 0));
                if (t != null && t.size <= 100) return t;
            }
        }
        /** Put a molecule in a slot, pushing out whatever was there. */
        Species place(int i, Term t) {
            Species s = living.get(t);
            if (s == null) living.put(t, s = new Species(t, nextId++, time));
            s.count++;
            Species old = slot[i];
            slot[i] = s;
            if (old != null && --old.count == 0) living.remove(old.term);
            return s;
        }
        /** The product of a collision, remembered so that it is only worked out once. Null = bounce. */
        Term react(Species a, Species b) {
            long key = ((long) a.id << 32) | b.id;
            Object o = known.get(key);
            if (o == null) {
                Term p = reducer.collide(a.term, b.term);
                if (known.size() > 250_000) known.clear();
                known.put(key, o = p == null ? NOTHING : p);
            }
            return o == NOTHING ? null : (Term) o;
        }
        static boolean isCopy(Term p, Species a, Species b) { return p.equals(a.term) || p.equals(b.term); }

        /**
         * One collision. Two molecules are picked at random; the product goes in
         * and a random molecule drops out. The two that collided are not used up.
         */
        void step() {
            Species a = slot[rng.nextInt(n)], b = slot[rng.nextInt(n)];
            Term p = react(a, b);
            time++; winAll++;
            lastA = a.term; lastB = b.term; lastC = p;
            if (p == null) last = Outcome.BOUNCE;
            else if (banCopying && isCopy(p, a, b)) { last = Outcome.COPY_BANNED; winBanned++; }
            else {
                boolean fresh = !living.containsKey(p);
                last = fresh ? Outcome.NEW : Outcome.KNOWN;
                winMade++; if (fresh) winNew++;
                int where = rng.nextInt(n);
                Species s = place(where, p);
                slotBorn[where] = time;
                if (knockedKinds > 0) watch(s);
            }
            if (winAll >= every) {
                history.add(new Reading(time, living.size(), winMade == 0 ? 0 : winNew / (double) winMade, winBanned / (double) winAll));
                winAll = winMade = winNew = winBanned = 0;
                if (history.size() >= 1200) {                    // thin out, keep the whole story
                    List<Reading> half = new ArrayList<>();
                    for (int i = 1; i < history.size(); i += 2) half.add(history.get(i));
                    history.clear(); history.addAll(half); every *= 2;
                }
            }
        }
        double novelty() {
            int from = Math.max(0, history.size() - 10); double sum = 0;
            for (int i = from; i < history.size(); i++) sum += history.get(i).novelty();
            return history.isEmpty() ? 1 : sum / (history.size() - from);
        }

        // --- experiments -------------------------------------------------

        void knockOut(Predicate<Species> which, Term family) {
            missing.clear(); missingFamily = family;
            List<Species> keep = new ArrayList<>();
            for (Species s : slot) if (which.test(s)) missing.add(s.term); else keep.add(s);
            if (missing.isEmpty()) return;
            if (keep.isEmpty()) { missing.clear(); experiment = "That is all there is in the soup, so there would be nothing left."; return; }
            List<Term> refill = new ArrayList<>(); for (Species s : keep) refill.add(s.term);
            int gone = 0;
            for (int i = 0; i < n; i++) if (which.test(slot[i])) { place(i, refill.get(rng.nextInt(refill.size()))); gone++; }
            knockedAt = time; knockedKinds = missing.size();
            experiment = "Removed " + gone + (gone == 1 ? " molecule" : " molecules")
                    + (family == null ? " of " + brief(missing.iterator().next(), 26) : " (" + knockedKinds + " kinds, one whole family)") + ". Waiting to see whether the soup rebuilds " + (family == null ? "it." : "them.");
        }
        private void watch(Species s) {
            if (missing.remove(s.term)) {
                long took = time - knockedAt;
                if (missing.isEmpty()) { experiment = knockedKinds == 1
                        ? "The soup rebuilt " + brief(s.term, 26) + " after " + String.format("%,d", took) + " collisions." + (banCopying ? " Nothing copied it." : "")
                        : "All " + knockedKinds + " kinds were rebuilt, the last after " + String.format("%,d", took) + " collisions."; knockedKinds = 0; }
                else experiment = (knockedKinds - missing.size()) + " of " + knockedKinds + " kinds rebuilt after " + String.format("%,d", took) + " collisions.";
            }
        }
        void addStrangers(int k) {
            for (int j = 0; j < k; j++) { int i = rng.nextInt(n); place(i, randomMolecule()); slotBorn[i] = time; }
            experiment = "Dropped in " + k + " random strangers.";
        }
        void add(Term t, int k) {
            for (int j = 0; j < k; j++) { int i = rng.nextInt(n); place(i, t); slotBorn[i] = time; }
            experiment = "Dropped in " + k + " of " + brief(t, 40) + ".";
        }
    }

    static String brief(Term t, int max) { String s = t.toString(); return s.length() <= max ? s : s.substring(0, max - 1) + "…"; }

    /** operator turns into product, with the share of all collisions in which that happens */
    record Flow(Species from, Species to, double weight) {}

    /**
     * Is there an organisation in the soup? Take the commonest kinds, work out every
     * collision between them, and repeatedly throw out any kind that none of the
     * others makes. Whatever survives makes itself, as a set.
     */
    static final class Organisation {
        final List<Species> looked; final Set<Species> core = new LinkedHashSet<>();
        final List<Flow> flows = new ArrayList<>();
        final double share;     // of all molecules, how many belong to the core
        final double closed;    // of the core's own reactions, how many stay within the core

        Organisation(Soup soup, int most) {
            List<Species> all = new ArrayList<>(soup.living.values());
            all.sort((x, y) -> y.count != x.count ? y.count - x.count : x.id - y.id);
            looked = new ArrayList<>(all.subList(0, Math.min(most, all.size())));
            int m = looked.size();
            Map<Term, Integer> at = new HashMap<>();
            for (int i = 0; i < m; i++) at.put(looked.get(i).term, i);
            int[][] made = new int[m][m];                        // -1 = nothing or banned, -2 = outside
            double[][] turn = new double[m][m];
            double nn = (double) soup.n * soup.n;
            for (int i = 0; i < m; i++) for (int j = 0; j < m; j++) {
                Species a = looked.get(i), b = looked.get(j);
                Term p = soup.react(a, b);
                if (p == null || soup.banCopying && Soup.isCopy(p, a, b)) { made[i][j] = -1; continue; }
                Integer k = at.get(p);
                made[i][j] = k == null ? -2 : k;
                if (k != null) turn[i][k] += a.count * (double) b.count / nn;
            }
            boolean[] in = new boolean[m]; Arrays.fill(in, true);
            for (boolean changed = true; changed; ) {
                changed = false;
                boolean[] produced = new boolean[m];
                for (int i = 0; i < m; i++) if (in[i]) for (int j = 0; j < m; j++) if (in[j] && made[i][j] >= 0) produced[made[i][j]] = true;
                for (int i = 0; i < m; i++) if (in[i] && !produced[i]) { in[i] = false; changed = true; }
            }
            double molecules = 0, inside = 0, total = 0;
            for (int i = 0; i < m; i++) if (in[i]) {
                core.add(looked.get(i)); molecules += looked.get(i).count;
                for (int j = 0; j < m; j++) if (in[j] && made[i][j] != -1) {
                    double w = looked.get(i).count * (double) looked.get(j).count;
                    total += w; if (made[i][j] >= 0 && in[made[i][j]]) inside += w;
                }
            }
            share = molecules / soup.n; closed = total == 0 ? 0 : inside / total;
            for (int i = 0; i < m; i++) for (int k = 0; k < m; k++) if (turn[i][k] > 0) flows.add(new Flow(looked.get(i), looked.get(k), turn[i][k]));
            flows.sort((x, y) -> Double.compare(y.weight(), x.weight()));
        }
    }

    /** What a molecule does, in words. */
    static String describe(Term t) {
        if (t.kind != LAM) return "";
        int uses = t.usesOfArgument();
        if (uses == 0) return "Swallows its partner without looking at it, and turns into " + brief(new Reducer().collide(t, Term.lam(Term.var(0))), 40) + ".";
        if (t.a.kind == VAR) return "Hands back whatever it meets, unchanged. The simplest copier there is.";
        if (t.core().kind == VAR) { int k = t.rung() - 1; return "Takes its partner and puts " + k + (k == 1 ? " λ" : " λs") + " in front of it."; }
        return "Uses its partner " + (uses == 1 ? "once" : uses == 2 ? "twice" : uses + " times") + ", so what comes out depends on whom it meets.";
    }

    // =====================================================================
    //  3b. THE SHORE: the same soup, laid out on a grid
    // =====================================================================

    /**
     * A hundred cells by a hundred, edges joined. A cell acts on one of its eight
     * neighbours and the product lands on one of the actor's neighbours. "Stirring"
     * is the chance that the partner, and separately the landing place, is picked
     * from anywhere on the grid instead. At 0 nothing travels; at 1 there is no
     * such thing as a neighbour, and we are back to the ordinary soup.
     */
    static final class Shore {
        static final int L = 100, N = L * L, BARE = -1;
        static final int[] DX = {-1, 0, 1, -1, 1, -1, 0, 1}, DY = {-1, -1, -1, 0, 0, 1, 1, 1};
        final int[] cell = new int[N];                             // index into terms, or BARE
        final List<Term> terms = new ArrayList<>(); private final Map<Term, Integer> ids = new HashMap<>();
        private final Map<Long, Integer> known = new HashMap<>(); final Reducer reducer = new Reducer(); final Random rng;
        double stirring; private long done;

        Shore(long seed) { rng = new Random(seed); }
        /** Scatter a settled soup over the grid at random. */
        Shore(Species[] soup, long seed) { this(seed); for (int i = 0; i < N; i++) cell[i] = id(soup[rng.nextInt(soup.length)].term); }

        int id(Term t) { Integer i = ids.get(t); if (i == null) { ids.put(t, i = terms.size()); terms.add(t); } return i; }
        private int react(int a, int b) {
            long k = (long) a << 32 | b; Integer p = known.get(k);
            if (p == null) {
                Term t = reducer.collide(terms.get(a), terms.get(b));
                if (known.size() > 400_000) known.clear();
                known.put(k, p = t == null ? -1 : id(t));
            }
            return p;
        }
        private int near(int i) {
            if (stirring > 0 && rng.nextDouble() < stirring) return rng.nextInt(N);
            int k = rng.nextInt(8);
            return (i / L + DY[k] + L) % L * L + (i % L + DX[k] + L) % L;
        }
        void step() {
            done++;
            int i = rng.nextInt(N), a = cell[i]; if (a == BARE) return;
            int b = cell[near(i)]; if (b == BARE) return;
            int p = react(a, b);
            if (p < 0 || p == a || p == b) return;                  // a bounce, or a copy, which is forbidden here
            cell[near(i)] = p;
        }
        /** One round is one attempted collision for every cell. */
        void rounds(int n) { for (long s = (long) n * N; s > 0; s--) step(); tidy(); }
        double round() { return done / (double) N; }
        /** Forget molecules that no longer exist, when there are too many to remember. */
        void tidy() {
            if (terms.size() < 150_000) return;
            List<Term> old = new ArrayList<>(terms); terms.clear(); ids.clear(); known.clear();
            for (int i = 0; i < N; i++) if (cell[i] != BARE) cell[i] = id(old.get(cell[i]));
        }
        Map<Term, Integer> families() { Map<Term, Integer> m = new HashMap<>(); for (int x : cell) if (x != BARE) m.merge(terms.get(x).core(), 1, Integer::sum); return m; }
        boolean[] whereIs(Term family) { boolean[] m = new boolean[N]; for (int i = 0; i < N; i++) m[i] = cell[i] != BARE && terms.get(cell[i]).core().equals(family); return m; }
        double share(Term family) { int a = 0, all = 0; boolean[] w = whereIs(family); for (int i = 0; i < N; i++) { if (cell[i] != BARE) all++; if (w[i]) a++; } return all == 0 ? 0 : a / (double) all; }
        /** How much likelier a member's neighbour is to be family than chance would have it. 1 = evenly scattered. */
        double gathering(Term family) {
            boolean[] m = whereIs(family); int n = 0; double s = 0; for (boolean b : m) if (b) n++;
            if (n == 0) return 0;
            for (int i = 0; i < N; i++) if (m[i]) for (int k = 0; k < 8; k++) if (m[(i / L + DY[k] + L) % L * L + (i % L + DX[k] + L) % L]) s++;
            return s / (8.0 * n) / (n / (double) N);
        }
        /** Replace a family, wherever "where" says, with molecules of the other families. */
        void remove(Term family, IntPredicate where) {
            boolean[] m = whereIs(family); List<Integer> others = new ArrayList<>();
            for (int i = 0; i < N; i++) if (!m[i] && cell[i] != BARE) others.add(cell[i]);
            if (!others.isEmpty()) for (int i = 0; i < N; i++) if (m[i] && where.test(i)) cell[i] = others.get(rng.nextInt(others.size()));
        }
        void cut(IntPredicate where) { for (int i = 0; i < N; i++) if (where.test(i)) cell[i] = BARE; }
        /** Can anything now on the grid make this family? */
        boolean canBeMade(Term family) {
            Set<Integer> kinds = new LinkedHashSet<>(); for (int x : cell) if (x != BARE && kinds.size() < 80) kinds.add(x);
            for (int a : kinds) for (int b : kinds) { int p = react(a, b); if (p >= 0 && p != a && p != b && terms.get(p).core().equals(family)) return true; }
            return false;
        }
    }

    /** How deeply functions are tucked inside one another, like Russian dolls. */
    static int nesting(Term t) { return t.kind == VAR ? 0 : t.kind == LAM ? 1 + nesting(t.core()) : Math.max(nesting(t.a), nesting(t.b)); }

    // =====================================================================
    //  4. KAUFFMAN'S NETWORKS
    // =====================================================================

    /** N genes, each switched on or off by K others through a rule picked at random. */
    static final class Network {
        final int n, k; final int[][] in; final long[] rule;
        Network(int n, int k, long seed) {
            this.n = n; this.k = Math.min(k, n);
            Random r = new Random(seed);
            in = new int[n][this.k]; rule = new long[n];
            for (int g = 0; g < n; g++) {
                List<Integer> all = new ArrayList<>(); for (int i = 0; i < n; i++) all.add(i);
                for (int j = 0; j < this.k; j++) in[g][j] = all.remove(r.nextInt(all.size()));
                rule[g] = r.nextLong();
            }
        }
        boolean[] next(boolean[] s) {
            boolean[] t = new boolean[n];
            for (int g = 0; g < n; g++) {
                int row = 0;
                for (int i : in[g]) row = row << 1 | (s[i] ? 1 : 0);
                t[g] = (rule[g] >>> row & 1) != 0;
            }
            return t;
        }
        /** The reversible version, with "before" and "now" laid end to end. */
        boolean[] nextPair(boolean[] pair) {
            boolean[] now = Arrays.copyOfRange(pair, n, 2 * n), t = Arrays.copyOf(now, 2 * n), f = next(now);
            for (int g = 0; g < n; g++) t[n + g] = f[g] ^ pair[g];
            return t;
        }
        int next(int s) {                                         // the same, for networks small enough to fit an int
            int t = 0;
            for (int g = 0; g < n; g++) {
                int row = 0;
                for (int i : in[g]) row = row << 1 | (s >>> i & 1);
                t |= (int) (rule[g] >>> row & 1) << g;
            }
            return t;
        }
        /** {steps before the loop, length of the loop}, or null if longer than the limit. */
        int[] settle(boolean[] start, int limit) { return settle(this::next, start, limit); }
        static int[] settle(UnaryOperator<boolean[]> rule, boolean[] start, int limit) {
            Map<String, Integer> seen = new HashMap<>();
            boolean[] s = start;
            for (int t = 0; t <= limit; t++) {
                Integer was = seen.putIfAbsent(key(s), t);
                if (was != null) return new int[]{was, t - was};
                s = rule.apply(s);
            }
            return null;
        }
    }

    static String key(boolean[] s) {
        char[] c = new char[(s.length + 15) / 16];
        for (int i = 0; i < s.length; i++) if (s[i]) c[i >> 4] |= (char) (1 << (i & 15));
        return new String(c);
    }
    static int pack(boolean[] s) { int v = 0; for (int i = 0; i < s.length; i++) if (s[i]) v |= 1 << i; return v; }
    static boolean[] unpack(int v, int n) { boolean[] s = new boolean[n]; for (int i = 0; i < n; i++) s[i] = (v >>> i & 1) != 0; return s; }
    static boolean[] randomState(int n, Random r) { boolean[] s = new boolean[n]; for (int i = 0; i < n; i++) s[i] = r.nextBoolean(); return s; }
    static boolean[] xor(boolean[] a, boolean[] b) { boolean[] c = new boolean[a.length]; for (int i = 0; i < c.length; i++) c[i] = a[i] ^ b[i]; return c; }

    static final int SMALL = 14;                                  // up to here we can look at every state there is

    /** The whole of a small network at once: every state, where it leads, and what is forgotten. */
    static final class Atlas {
        final Network net; final int states; final int[] next, basin; final boolean[] onLoop;
        final List<int[]> loops = new ArrayList<>(); final List<Integer> basinSize = new ArrayList<>();
        final int[] firstPast, nextPast;                         // linked lists of predecessors
        final double[] bits;                                     // bits still known about the start, step by step
        final double bitsAtEnd; final int orphans;

        Atlas(Network net) {
            this.net = net; states = 1 << net.n;
            next = new int[states]; basin = new int[states]; onLoop = new boolean[states];
            firstPast = new int[states]; nextPast = new int[states];
            Arrays.fill(basin, -1); Arrays.fill(firstPast, -1); Arrays.fill(nextPast, -1);
            for (int s = 0; s < states; s++) next[s] = net.next(s);
            for (int s = states - 1; s >= 0; s--) { nextPast[s] = firstPast[next[s]]; firstPast[next[s]] = s; }
            int[] mark = new int[states]; Arrays.fill(mark, -1);
            for (int s = 0; s < states; s++) {
                int x = s;
                while (basin[x] < 0 && mark[x] != s) { mark[x] = s; x = next[x]; }
                int b;
                if (basin[x] < 0) {                              // a loop nobody has seen yet
                    b = loops.size(); List<Integer> loop = new ArrayList<>();
                    int y = x; do { loop.add(y); onLoop[y] = true; y = next[y]; } while (y != x);
                    loops.add(loop.stream().mapToInt(i -> i).toArray()); basinSize.add(0);
                } else b = basin[x];
                x = s;
                while (basin[x] < 0) { basin[x] = b; basinSize.set(b, basinSize.get(b) + 1); x = next[x]; }
            }
            int none = 0; for (int s = 0; s < states; s++) if (firstPast[s] < 0) none++;
            orphans = none;
            // Start from every state, equally likely. How much of "which one was it?" survives each step?
            double[] kept = new double[41]; int[] where = new int[states];
            for (int s = 0; s < states; s++) where[s] = s;
            for (int t = 0; t < kept.length; t++) {
                kept[t] = entropy(where);
                for (int s = 0; s < states; s++) where[s] = next[where[s]];
            }
            bits = kept;
            for (int t = 0; t < states && !allOnLoops(where); t++) for (int s = 0; s < states; s++) where[s] = next[where[s]];
            bitsAtEnd = entropy(where);
        }
        private boolean allOnLoops(int[] w) { for (int x : w) if (!onLoop[x]) return false; return true; }
        private double entropy(int[] where) {
            int[] c = new int[states]; for (int x : where) c[x]++;
            double h = 0; for (int x : c) if (x > 0) { double p = x / (double) states; h -= p * Math.log(p) / Math.log(2); }
            return h;
        }
        List<Integer> pasts(int s) { List<Integer> l = new ArrayList<>(); for (int p = firstPast[s]; p >= 0; p = nextPast[p]) l.add(p); return l; }
    }

    /**
     * A network being run, forwards or back.
     *
     * Ordinary:    next = rule(now).                  Many pasts can lead to one present.
     * Reversible:  next = rule(now) XOR before.       Edward Fredkin's trick. The rule may forget as
     *              before = rule(now) XOR next.       much as it likes; the pair (before, now) never does.
     */
    static final class Run {
        final Network net; final boolean reversible; final Atlas atlas; final Random rng;
        final List<boolean[]> rows = new ArrayList<>(); final List<Integer> kindOf = new ArrayList<>(); // 0 forward, 1 on loop, 2 going back
        final List<boolean[]> twinRows = new ArrayList<>();       // the nudged copy, null when there isn't one
        boolean[] before, now, twin, twinBefore; final boolean[] startBefore, start;
        private final Map<String, Integer> seen = new HashMap<>();
        int t, loop = 0, lead = -1, backSteps; boolean backwards, halted;
        String message = "";

        Run(Network net, boolean reversible, Atlas atlas, long seed) {
            this.net = net; this.reversible = reversible; this.atlas = atlas; rng = new Random(seed);
            before = startBefore = randomState(net.n, rng); now = start = randomState(net.n, rng);
            push(0); seen.put(id(), 0);
        }
        private String id() { return reversible ? key(before) + "|" + key(now) : key(now); }
        private void push(int kind) {
            rows.add(now); kindOf.add(kind); twinRows.add(twin);
            if (rows.size() > 3000) { rows.subList(0, 1000).clear(); kindOf.subList(0, 1000).clear(); twinRows.subList(0, 1000).clear(); }
        }
        void step() {
            if (halted) return;
            if (backwards) { back(); return; }
            boolean[] f = net.next(now);
            if (reversible) { f = xor(f, before); before = now; }
            now = f; t++;
            if (twin != null) {
                boolean[] g = net.next(twin);
                if (reversible) { g = xor(g, twinBefore); twinBefore = twin; }
                twin = g;
            }
            if (loop == 0) {
                Integer was = seen.size() > 300_000 ? null : seen.putIfAbsent(id(), t);
                if (was != null) { loop = t - was; lead = was; seen.clear();
                    message = "It found a loop after " + String.format("%,d", lead) + (lead == 1 ? " step" : " steps") + ". From here it repeats every " + String.format("%,d", loop) + (loop == 1 ? " step: it stands still." : " steps, for ever."); }
            }
            push(loop > 0 ? 1 : 0);
        }
        void turnRound() {
            twin = null; halted = false;
            if (backwards) { backwards = false; message = "Running forwards again."; return; }
            if (!reversible && atlas == null) { message = "It can't. Each step is a many-to-one rule and nothing recorded which one it was. Choose " + SMALL + " genes or fewer and I can show you every possible past."; return; }
            backwards = true; backSteps = 0; loop = 0; lead = -1; seen.clear();
            message = reversible ? "Running back the way it came." : "Trying to go back.";
        }
        private void back() {
            if (reversible) {
                boolean[] f = xor(net.next(before), now);         // before = rule(now) XOR next
                now = before; before = f; backSteps++; t--; push(2);
                if (t == 0) { halted = true;
                    message = Arrays.equals(now, start) && Arrays.equals(before, startBefore)
                        ? "Back at the start after " + String.format("%,d", backSteps) + " steps, with every gene exactly as it was." : "Something is wrong: this is not where we began."; }
                return;
            }
            List<Integer> pasts = atlas.pasts(pack(now));
            if (pasts.isEmpty()) { halted = true;
                message = (backSteps == 0 ? "This state has no past at all: nothing leads to it."
                        : "Dead end after guessing " + backSteps + (backSteps == 1 ? " step" : " steps") + " back: nothing leads to this state.") + (Arrays.equals(now, start) ? " By luck, it is where we began." : backSteps > 0 ? " And it is not where we began." : "");
                return; }
            now = unpack(pasts.get(rng.nextInt(pasts.size())), net.n); backSteps++; t--; push(2);
            message = pasts.size() == 1 ? "One possible past. Took it." : pasts.size() + " possible pasts, and no way of telling which. Guessed one.";
            if (backSteps > 400) { halted = true; message = "Going round the loop backwards. Which branch it came in on is anyone's guess."; }
        }
        void nudge() {
            if (backwards) { message = "Turn it round to run forwards first."; return; }
            twin = now.clone(); twinBefore = before; int g = rng.nextInt(net.n); twin[g] = !twin[g];
            message = "Flipped gene " + (g + 1) + " in a second copy. Red marks where the two copies now differ.";
        }
        int damage() { if (twin == null) return 0; int d = 0; for (int i = 0; i < now.length; i++) if (now[i] != twin[i]) d++; return d; }
        /** Genes that never change once the loop is reached; -1 before that. */
        int frozen() {
            if (loop == 0 || loop > 2000) return -1;
            boolean[] s = now, moved = new boolean[net.n], b = before;
            for (int i = 0; i < loop; i++) {
                boolean[] x = net.next(s); if (reversible) { x = xor(x, b); b = s; }
                for (int g = 0; g < net.n; g++) if (x[g] != s[g]) moved[g] = true;
                s = x;
            }
            int f = 0; for (boolean m : moved) if (!m) f++; return f;
        }
    }

    // =====================================================================
    //  5. LOOK AND FEEL
    // =====================================================================

    static final Color INK = new Color(0x14161C), PANEL = new Color(0x1C1F28), EDGE = new Color(0x303644),
            TEXT = new Color(0xE9E4D6), SOFT = new Color(0xA7A89F), FAINT = new Color(0x5B606C),
            GOLD = new Color(0xE3B44C), TEAL = new Color(0x4FC1B0), RED = new Color(0xF06459);
    static final Color[] HUES = {new Color(0xE3B44C), new Color(0x5C9DF2), new Color(0x4FC1B0), new Color(0xE87BA4),
            new Color(0xA488F0), new Color(0xF08B4B), new Color(0x8CC665), new Color(0x63C6E8), new Color(0xD9685F), new Color(0xC2B8A3)};
    static final Font UI = new Font(Font.SANS_SERIF, Font.PLAIN, 13), SMALLF = UI.deriveFont(12f), BOLD = UI.deriveFont(Font.BOLD, 13f),
            HEAD = new Font(Font.SERIF, Font.BOLD, 17), CODE = new Font(Font.MONOSPACED, Font.PLAIN, 13);

    static Graphics2D smooth(Graphics g) {
        Graphics2D q = (Graphics2D) g;
        q.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        q.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        q.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return q;
    }
    static Color fade(Color c, double a) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.max(0, Math.min(255, a * 255))); }
    static Color mix(Color a, Color b, double t) {
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t), (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t), (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
    /** Draws text wrapped to a width; returns the y below the last line. */
    static int wrap(Graphics2D g, String s, int x, int y, int w) {
        FontMetrics f = g.getFontMetrics(); StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            if (line.length() > 0 && f.stringWidth(line + " " + word) > w) { g.drawString(line.toString(), x, y); y += f.getHeight() + 1; line.setLength(0); }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        g.drawString(line.toString(), x, y);
        return y + f.getHeight() + 1;
    }
    static String clip(FontMetrics f, String s, int w) {
        if (f.stringWidth(s) <= w) return s;
        while (s.length() > 1 && f.stringWidth(s + "…") > w) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    static class Btn extends JButton {
        boolean lit;
        Btn(String s, String tip, Runnable r) {
            super(s); setFont(UI); setFocusPainted(false); setContentAreaFilled(false); setBorderPainted(false); setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(6, 11, 6, 11)); setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(tip); if (r != null) addActionListener(e -> r.run());
        }
        void light(boolean on) { lit = on; repaint(); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0); boolean over = getModel().isRollover();
            Color base = lit ? GOLD : over ? new Color(0x3A4152) : new Color(0x2A2F3C);
            g.setColor(isEnabled() ? base : PANEL); g.fillRoundRect(0, 0, getWidth(), getHeight(), 9, 9);
            if (isFocusOwner()) { g.setColor(TEXT); g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 8, 8); }
            g.setColor(!isEnabled() ? FAINT : lit ? INK : TEXT); g.setFont(getFont());
            FontMetrics f = g.getFontMetrics();
            g.drawString(getText(), (getWidth() - f.stringWidth(getText())) / 2, (getHeight() + f.getAscent() - f.getDescent()) / 2);
        }
    }

    static class Slide extends JComponent {
        double v; final String label; final DoubleFunction<String> show; final DoubleConsumer changed;
        Slide(String label, double v, int width, DoubleFunction<String> show, DoubleConsumer changed) {
            this.label = label; this.v = v; this.show = show; this.changed = changed;
            setPreferredSize(new Dimension(width, 36)); setFocusable(true);
            MouseAdapter m = new MouseAdapter() {
                void at(MouseEvent e) { set((e.getX() - 6.0) / (getWidth() - 12)); }
                @Override public void mousePressed(MouseEvent e) { requestFocusInWindow(); at(e); }
                @Override public void mouseDragged(MouseEvent e) { at(e); }
            };
            addMouseListener(m); addMouseMotionListener(m);
            addKeyListener(new KeyAdapter() { @Override public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_LEFT) set(Slide.this.v - 0.02); if (e.getKeyCode() == KeyEvent.VK_RIGHT) set(Slide.this.v + 0.02); } });
        }
        void set(double x) { v = Math.max(0, Math.min(1, x)); changed.accept(v); repaint(); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0); g.setFont(SMALLF);
            g.setColor(SOFT); g.drawString(label, 6, 13);
            String s = show.apply(v); g.setColor(TEXT); g.drawString(s, getWidth() - 6 - g.getFontMetrics().stringWidth(s), 13);
            int y = 25, x = (int) (6 + v * (getWidth() - 12));
            g.setColor(EDGE); g.fillRoundRect(6, y - 2, getWidth() - 12, 4, 4, 4);
            g.setColor(GOLD); g.fillRoundRect(6, y - 2, x - 6, 4, 4, 4); g.fillOval(x - 6, y - 6, 12, 12);
        }
    }

    /** A titled panel that paints itself. */
    static abstract class Card extends JComponent {
        final String title;
        Card(String title) { this.title = title; }
        abstract void draw(Graphics2D g, int w, int h);
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0.create());
            g.setColor(PANEL); g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            if (title != null) { g.setFont(HEAD); g.setColor(TEXT); g.drawString(title, 14, 25); }
            draw(g, getWidth(), getHeight()); g.dispose();
        }
    }

    static JPanel bar(Component... c) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4)) {   // wraps onto a second row when the window is narrow
            @Override public Dimension getPreferredSize() {
                int room = getParent() == null || getParent().getWidth() == 0 ? 1400 : getParent().getWidth() - 24, x = 6, rows = 1;
                for (Component q : getComponents()) { int w = q.getPreferredSize().width + 6; if (x + w > room) { rows++; x = 6; } x += w; }
                return new Dimension(room, 4 + rows * 40);
            }
        };
        p.setOpaque(false);
        p.addComponentListener(new ComponentAdapter() { @Override public void componentResized(ComponentEvent e) { p.revalidate(); } });
        for (Component x : c) p.add(x); return p;
    }
    static void menu(Component at, String[] names, IntConsumer pick) {
        JPopupMenu m = new JPopupMenu(); m.setBackground(PANEL); m.setBorder(BorderFactory.createLineBorder(EDGE));
        for (int i = 0; i < names.length; i++) {
            int k = i; JMenuItem it = new JMenuItem(names[i]); it.setFont(UI); it.setOpaque(true); it.setBackground(PANEL); it.setForeground(TEXT);
            it.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 14)); it.addActionListener(e -> pick.accept(k)); m.add(it);
        }
        m.show(at, 0, at.getHeight() + 2);
    }

    /**
     * John Tromp's lambda diagrams. A bar is a λ. A line hanging from a bar is a
     * use of the thing that λ was given. A link joining two lines applies the
     * left one to the right one. The picture is the formula, nothing is lost.
     */
    static final class Portrait {
        final List<float[]> lines = new ArrayList<>(); final int w, h;
        Portrait(Term t) { w = width(t); int b = lay(t, 0, 0, new ArrayList<>()); lines.add(new float[]{0, b, 0, b + 1}); h = b + 1; }
        private static int width(Term t) { return t.kind == VAR ? 1 : t.kind == LAM ? width(t.a) : width(t.a) + width(t.b); }
        private int lay(Term t, int x, int y, List<Integer> bars) {
            if (t.kind == VAR) { lines.add(new float[]{x, bars.get(bars.size() - 1 - t.index), x, y}); return y; }
            if (t.kind == LAM) {
                lines.add(new float[]{x - 0.34f, y, x + width(t.a) - 1 + 0.34f, y}); bars.add(y);
                int b = lay(t.a, x, y + 1, bars); bars.remove(bars.size() - 1); return b;
            }
            int right = x + width(t.a), p = lay(t.a, x, y, bars), q = lay(t.b, right, y, bars), b = Math.max(p, q);
            lines.add(new float[]{x, p, x, b}); lines.add(new float[]{right, q, right, b}); lines.add(new float[]{x, b, right, b});
            return b + 1 + drop(x, b);
        }
        private int drop(int x, int b) { lines.add(new float[]{x, b, x, b + 1}); return 0; }
        void paint(Graphics2D g, double x, double y, double bw, double bh, Color c) {
            double u = Math.min(9, Math.min(bw / (w + 0.2), bh / (h + 0.2)));
            double ox = x + (bw - (w - 1) * u) / 2, oy = y + (bh - h * u) / 2;
            g.setColor(c); g.setStroke(new BasicStroke((float) Math.max(0.6, Math.min(2.4, u * 0.3)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (float[] l : lines) g.draw(new Line2D.Double(ox + l[0] * u, oy + l[1] * u, ox + l[2] * u, oy + l[3] * u));
            g.setStroke(new BasicStroke(1));
        }
    }

    // =====================================================================
    //  6. THE SOUP TAB
    // =====================================================================

    record Count(Species s, int count) {}

    static final String[] WORLDS = {
            "The ladder  (no copying; one family takes over)",
            "Three families, one root  (no copying)",
            "A closed circle of eight  (no copying; nothing new, ever again)",
            "The restless soup  (no copying; never settles)",
            "Choked  (no copying; goes silent)",
            "The copier wins  (copying allowed)",
            "Organisation anyway  (copying allowed)"};
    static final long[] WORLD_SEED = {1, 144, 23, 30, 3, 3, 1};
    static final boolean[] WORLD_BAN = {true, true, true, true, true, false, false};

    static final class SoupTab extends JPanel {
        Soup soup; final Object lock = new Object(); volatile boolean running; volatile double speed = 4000; long seed = 1; boolean ban = true;
        // copies for the painter, refreshed about 25 times a second
        Species[] slots; long[] born; List<Count> counts = List.of(); Organisation org; List<Reading> readings = List.of();
        long time; double novelty; Term a, b, c; Outcome outcome; String experiment = ""; boolean banned = true; long flashSpan = 1000;
        Species chosen; Term chosenTerm; final Map<Term, Integer> hue = new HashMap<>(); final Map<Term, Portrait> portraits = new HashMap<>();
        final Map<Term, Integer> familySize = new HashMap<>();
        final Btn play, copyBtn, outBtn, famBtn; final JComponent cards; final Kinds kinds; volatile boolean fresh = true;

        SoupTab() {
            setLayout(new BorderLayout(10, 6)); setOpaque(false); setBorder(BorderFactory.createEmptyBorder(6, 12, 12, 12));
            play = new Btn("Run", "Start or stop the collisions (space bar)", this::toggle);
            copyBtn = new Btn("Copying forbidden", "When lit, a collision that would merely copy one of its partners is thrown away. Starts a new soup.", null);
            copyBtn.addActionListener(e -> { ban = !ban; start(); }); copyBtn.light(true);
            Btn step = new Btn("One collision", "Do a single collision and look at it", () -> { if (running) toggle(); synchronized (lock) { soup.step(); } refresh(true); });
            Btn world = new Btn("Worlds ▾", "Soups worth seeing", null);
            world.addActionListener(e -> menu(world, WORLDS, this::world));
            Btn rnd = new Btn("New soup", "A thousand fresh random molecules", () -> { seed = System.nanoTime() % 1_000_000; start(); });
            outBtn = new Btn("Knock out this kind", "Remove every copy of the chosen molecule, and see whether the soup rebuilds it", () -> knock(false));
            famBtn = new Btn("Knock out its family", "Remove the whole family of the chosen molecule", () -> knock(true));
            Btn strange = new Btn("Add 100 strangers", "Replace 100 molecules with random new ones", () -> { synchronized (lock) { soup.addStrangers(100); } refresh(true); });
            Btn own = new Btn("Add your own…", "Write a molecule and drop fifty of it in", this::addOwn);
            Slide sp = new Slide("Speed", Math.log(4000) / Math.log(300000), 190, v -> String.format("%,d a second", Math.round(Math.pow(300000, v))), v -> speed = Math.pow(300000, v));
            add(bar(play, step, sp, world, rnd, copyBtn, outBtn, famBtn, strange, own), BorderLayout.NORTH);

            kinds = new Kinds();
            JPanel left = new JPanel(new BorderLayout(10, 10)); left.setOpaque(false); left.setPreferredSize(new Dimension(390, 400));
            left.add(new Dots(), BorderLayout.CENTER); left.add(new LastCollision(), BorderLayout.SOUTH);
            JPanel right = new JPanel(new BorderLayout(10, 10)); right.setOpaque(false); right.setPreferredSize(new Dimension(345, 400));
            right.add(kinds, BorderLayout.CENTER); right.add(new Detail(), BorderLayout.SOUTH);
            JPanel mid = new JPanel(new BorderLayout(10, 10)); mid.setOpaque(false);
            mid.add(new OrgMap(), BorderLayout.CENTER); mid.add(new Verdict(), BorderLayout.SOUTH);
            cards = new JPanel(new BorderLayout(10, 10)); cards.setOpaque(false);
            cards.add(left, BorderLayout.WEST); cards.add(mid, BorderLayout.CENTER); cards.add(right, BorderLayout.EAST);
            add(cards, BorderLayout.CENTER);
            soup = new Soup(1000, 1, true); refresh(true);
            Thread t = new Thread(null, this::work, "soup", 1L << 28); t.setDaemon(true); t.start();
        }
        void toggle() { running = !running; fresh = true; play.setText(running ? "Pause" : "Run"); play.light(running); }
        void world(int k) { seed = WORLD_SEED[k]; ban = WORLD_BAN[k]; start(); if (!running) toggle(); }
        void start() {
            synchronized (lock) { soup = new Soup(1000, seed, ban); hue.clear(); chosen = null; chosenTerm = null; org = null; }
            copyBtn.light(ban); copyBtn.setText(ban ? "Copying forbidden" : "Copying allowed"); refresh(true);
        }
        void knock(boolean family) {
            if (chosen == null) return;
            synchronized (lock) { Species s = chosen; soup.knockOut(family ? q -> q.family.equals(s.family) : q -> q.term.equals(s.term), family ? s.family : null); }
            refresh(true);
        }
        void addOwn() {
            String s = JOptionPane.showInputDialog(this, "Write a molecule. Use \\ or λ, for example  \\ab.a   or   \\a.a (\\b.b a)", "\\abc.a");
            if (s == null) return;
            try {
                Term t = new Reducer().normal(Parser.read(s.trim()));
                if (t == null) throw new IllegalArgumentException("That one never finishes working itself out, so it can't exist as a molecule.");
                synchronized (lock) { soup.add(t, 50); } refresh(true);
            } catch (IllegalArgumentException e) { JOptionPane.showMessageDialog(this, e.getMessage(), "Not quite a molecule", JOptionPane.PLAIN_MESSAGE); }
        }
        void work() {
            double owed = 0; long lastTick = System.nanoTime(), lastOrg = 0;
            while (true) {
                long now = System.nanoTime(); double dt = Math.min(0.1, (now - lastTick) / 1e9); lastTick = now;
                if (running) {
                    owed = Math.min(owed + dt * speed, speed * 0.2 + 1);
                    synchronized (lock) { long stop = System.nanoTime() + 12_000_000; while (owed >= 1 && System.nanoTime() < stop) { soup.step(); owed--; } }
                }
                if (now - lastOrg > 500_000_000L && (running || fresh)) {
                    fresh = false;
                    synchronized (lock) { org = new Organisation(soup, 100); } lastOrg = System.nanoTime();
                    SwingUtilities.invokeLater(() -> refresh(false));
                }
                try { Thread.sleep(6); } catch (InterruptedException e) { return; }
            }
        }
        /** Copy what the painter needs. Called on the event thread. */
        void refresh(boolean reanalyse) {
            synchronized (lock) {
                slots = soup.slot.clone(); born = soup.slotBorn.clone(); time = soup.time; banned = soup.banCopying;
                List<Count> l = new ArrayList<>(); for (Species s : soup.living.values()) l.add(new Count(s, s.count));
                l.sort((x, y) -> y.count() != x.count() ? y.count() - x.count() : x.s().id - y.s().id); counts = l;
                readings = new ArrayList<>(soup.history); novelty = soup.novelty();
                a = soup.lastA; b = soup.lastB; c = soup.lastC; outcome = soup.last; experiment = soup.experiment;
            }
            familySize.clear(); for (Count k : counts) familySize.merge(k.s().family, k.count(), Integer::sum);
            List<Term> big = new ArrayList<>(familySize.keySet());
            big.sort((x, y) -> !familySize.get(y).equals(familySize.get(x)) ? familySize.get(y) - familySize.get(x) : Integer.compare(x.hash, y.hash));
            hue.keySet().removeIf(t -> !familySize.containsKey(t));
            for (Term t : big.subList(0, Math.min(time == 0 ? 0 : 9, big.size()))) {      // the largest families keep a colour each
                if (hue.containsKey(t) || familySize.get(t) < 10) continue;
                if (hue.size() >= HUES.length) for (int i = big.size() - 1; i >= 9; i--) if (hue.remove(big.get(i)) != null) break;
                if (hue.size() < HUES.length) hue.put(t, firstFree());
            }
            if (chosenTerm != null) { chosen = null; for (Count k : counts) if (k.s().term.equals(chosenTerm)) chosen = k.s(); }
            if (chosenTerm == null && !counts.isEmpty()) { chosen = counts.get(0).s(); }
            outBtn.setEnabled(chosen != null); famBtn.setEnabled(chosen != null);
            flashSpan = (long) Math.max(1, speed * 0.25);
            if (portraits.size() > 3000) portraits.clear();
            if (reanalyse) fresh = true;
            kinds.arrange(); repaint();
        }
        int firstFree() { for (int i = 0; ; i++) if (!hue.containsValue(i)) return i; }
        Color colour(Species s) {
            Integer h = hue.get(s.family); if (h == null || h >= HUES.length) return new Color(0x777B86);
            return mix(HUES[h], new Color(0x2A2D36), Math.min(0.5, Math.max(0, (s.rung - 1) * 0.045)));
        }
        Color familyColour(Term f) { Integer h = hue.get(f); return h == null || h >= HUES.length ? new Color(0x777B86) : HUES[h]; }
        Portrait portrait(Term t) { return portraits.computeIfAbsent(t, Portrait::new); }
        void choose(Species s) { chosen = s; chosenTerm = s.term; repaint(); }

        /** Every molecule in the soup, one dot each. */
        final class Dots extends Card {
            int COLS = 40;
            Dots() { super("The soup"); addMouseListener(new MouseAdapter() { @Override public void mousePressed(MouseEvent e) {
                double u = unit(); int col = (int) ((e.getX() - 14) / u), row = (int) ((e.getY() - 52) / u), i = row * COLS + col;
                if (e.getY() > 52 && col >= 0 && col < COLS && i >= 0 && i < slots.length) choose(slots[i]); } }); }
            double unit() {                                        // as large as will fit
                double best = 0; for (int c = 20; c <= 50; c++) { double u = Math.min((getWidth() - 28) / (double) c, (getHeight() - 62) / Math.ceil(1000.0 / c)); if (u > best) { best = u; COLS = c; } }
                return best;
            }
            void draw(Graphics2D g, int w, int h) {
                g.setFont(SMALLF); g.setColor(SOFT); g.drawString(String.format("%,d collisions.  1,000 molecules of %,d %s.", time, counts.size(), counts.size() == 1 ? "kind" : "kinds"), 14, 43);
                double u = unit(), d = u * 0.76;
                for (int i = 0; i < slots.length; i++) {
                    double x = 14 + (i % COLS) * u, y = 52 + (i / COLS) * u;
                    Species s = slots[i]; g.setColor(colour(s)); g.fill(new Ellipse2D.Double(x, y, d, d));
                    if (time - born[i] < flashSpan && speed < 3000) { g.setColor(TEXT); g.draw(new Ellipse2D.Double(x - 1, y - 1, d + 2, d + 2)); }
                    else if (chosen != null && s.term.equals(chosen.term) && chosenTerm != null) { g.setColor(TEXT); g.draw(new Ellipse2D.Double(x - 0.5, y - 0.5, d + 1, d + 1)); }
                }
            }
        }

        final class LastCollision extends Card {
            LastCollision() { super("Last collision"); setPreferredSize(new Dimension(300, 190)); }
            void draw(Graphics2D g, int w, int h) {
                g.setFont(SMALLF);
                if (a == null) { g.setColor(SOFT); wrap(g, "Two molecules meet, the first acts on the second, and whatever that works out to is dropped into the soup. Press Run, or go one collision at a time.", 14, 50, w - 28); return; }
                int bw = (w - 28 - 50) / 3, top = 36, bh = 82;
                Term[] ts = {a, b, c}; String[] sign = {"acts on", "gives"};
                for (int i = 0; i < 3; i++) {
                    int x = 14 + i * (bw + 25);
                    g.setColor(INK); g.fillRoundRect(x, top, bw, bh, 8, 8);
                    if (ts[i] != null) {
                        portrait(ts[i]).paint(g, x + 6, top + 6, bw - 12, bh - 12, i == 2 && outcome == Outcome.COPY_BANNED ? FAINT : familyColour(ts[i].core()));
                        g.setFont(CODE.deriveFont(11f)); g.setColor(SOFT); g.drawString(clip(g.getFontMetrics(), ts[i].toString(), bw), x, top + bh + 14);
                    } else { g.setFont(HEAD); g.setColor(FAINT); g.drawString("?", x + bw / 2 - 4, top + bh / 2 + 5); }
                    if (i < 2) { g.setColor(SOFT); g.setFont(HEAD); g.drawString(i == 0 ? "+" : "→", x + bw + (i == 0 ? 7 : 4), top + bh / 2 + 5); }
                }
                g.setFont(SMALLF); g.setColor(TEXT);
                wrap(g, switch (outcome) {
                    case NEW -> "Something the soup did not contain.";
                    case KNOWN -> "The soup already knows how to make this one.";
                    case COPY_BANNED -> "That would only copy one of the pair, so it is thrown away.";
                    case BOUNCE -> "The sum never finishes, so they bounce apart.";
                }, 14, top + bh + 40, w - 28);
            }
        }

        /** Families across, rungs (number of front lambdas) up. Arrows: what each molecule turns into when it acts. */
        final class OrgMap extends Card {
            final Map<Species, double[]> at = new HashMap<>();
            OrgMap() { super("The map of who becomes whom"); addMouseListener(new MouseAdapter() { @Override public void mousePressed(MouseEvent e) {
                Species best = null; double d = 1e9; for (var q : at.entrySet()) { double[] p = q.getValue(); double k = Math.hypot(e.getX() - p[0], e.getY() - p[1]) - p[2]; if (k < d) { d = k; best = q.getKey(); } }
                if (best != null && d < 12) choose(best); } }); }
            void draw(Graphics2D g, int w, int h) {
                g.setFont(SMALLF); g.setColor(SOFT);
                g.drawString(clip(g.getFontMetrics(), "A column is a family, height counts λs, and arrows show what each turns into by acting.", w - 28), 14, 43);
                Organisation o = org; at.clear();
                if (o == null) return;
                List<Term> fams = new ArrayList<>(familySize.keySet());
                fams.sort((x, y) -> !familySize.get(y).equals(familySize.get(x)) ? familySize.get(y) - familySize.get(x) : Integer.compare(x.hash, y.hash));
                int cols = Math.min(fams.size(), Math.max(3, Math.min(9, (w - 60) / 62)));
                fams = fams.subList(0, cols);
                int shown = 0, maxRung = 5; for (Term f : fams) shown += familySize.get(f);
                Map<Term, Integer> live = new HashMap<>(); for (Count k : counts) live.put(k.s().term, k.count());
                for (Species s : o.looked) if (fams.contains(s.family) && live.containsKey(s.term)) maxRung = Math.max(maxRung, s.rung);
                double top = 78, bottom = h - 64, dy = (bottom - top) / Math.max(1, maxRung - 1), dx = (w - 60.0) / cols;
                g.setFont(SMALLF.deriveFont(11f));
                for (int r = 1; r <= maxRung; r++) { double y = bottom - (r - 1) * dy; g.setColor(EDGE); g.draw(new Line2D.Double(34, y, w - 14, y));
                    if (maxRung < 16 || r % 2 == 1) { g.setColor(FAINT); g.drawString(r + "λ", 12, (int) y + 4); } }
                for (Species s : o.looked) {
                    int f = fams.indexOf(s.family); Integer k = live.get(s.term); if (f < 0 || k == null) continue;
                    at.put(s, new double[]{46 + dx * (f + 0.5), bottom - (s.rung - 1) * dy, Math.min(dx * 0.42, Math.min(22, 2.5 + Math.sqrt(k) * 1.05))});
                }
                int drawn = 0; double most = o.flows.isEmpty() ? 1 : o.flows.get(0).weight();
                for (Flow q : o.flows) {
                    double[] p1 = at.get(q.from()), p2 = at.get(q.to()); if (p1 == null || p2 == null || q.from() == q.to()) continue;
                    if (++drawn > 90) break;
                    double s = Math.sqrt(q.weight() / most); if (s < 0.05) break;
                    boolean mine = chosenTerm != null && chosen != null && (q.from().term.equals(chosen.term) || q.to().term.equals(chosen.term));
                    g.setColor(mine ? TEXT : fade(colour(q.from()), 0.18 + 0.65 * s)); g.setStroke(new BasicStroke((float) (0.8 + 2.6 * s)));
                    arrow(g, p1, p2, dx);
                }
                g.setStroke(new BasicStroke(1));
                for (var q : at.entrySet()) {
                    double[] p = q.getValue(); Species s = q.getKey(); Ellipse2D e = new Ellipse2D.Double(p[0] - p[2], p[1] - p[2], 2 * p[2], 2 * p[2]);
                    boolean inCore = o.core.contains(s);
                    g.setColor(PANEL); g.fill(e); g.setColor(fade(colour(s), inCore ? 1 : 0.3)); g.fill(e);
                    if (!inCore) { g.setColor(colour(s)); g.draw(e); }
                    if (chosen != null && chosenTerm != null && s.term.equals(chosen.term)) { g.setColor(TEXT); g.setStroke(new BasicStroke(2)); g.draw(e); g.setStroke(new BasicStroke(1)); }
                }
                g.setFont(SMALLF.deriveFont(11f)); g.setColor(SOFT);
                for (int f = 0; f < cols; f++) { String s = Math.round(familySize.get(fams.get(f)) / 10.0) + "%"; int sw = g.getFontMetrics().stringWidth(s);
                    g.setColor(familyColour(fams.get(f))); g.drawString(s, (int) (46 + dx * (f + 0.5) - sw / 2.0), h - 26); }
                g.setColor(SOFT); g.drawString(clip(g.getFontMetrics(), "Solid: made by others in the set.  Faint: not made here."
                        + (familySize.size() > cols ? "  " + (familySize.size() - cols) + " smaller families not shown." : ""), w - 28), 14, h - 9);
            }
            void arrow(Graphics2D g, double[] a, double[] b, double dx) {
                double x1 = a[0], y1 = a[1], x2 = b[0], y2 = b[1], mx = (x1 + x2) / 2, my = (y1 + y2) / 2, len = Math.hypot(x2 - x1, y2 - y1);
                double bend = Math.abs(x1 - x2) < 1 ? (y2 > y1 ? -1 : 1) * Math.min(dx * 0.95, 10 + len * 0.45) : 0;
                double cx = mx + bend, cy = my - (bend == 0 ? len * 0.15 : 0);
                double t1 = Math.atan2(cy - y1, cx - x1), t2 = Math.atan2(cy - y2, cx - x2);
                double sx = x1 + Math.cos(t1) * a[2], sy = y1 + Math.sin(t1) * a[2], ex = x2 + Math.cos(t2) * (b[2] + 2), ey = y2 + Math.sin(t2) * (b[2] + 2);
                g.draw(new QuadCurve2D.Double(sx, sy, cx, cy, ex, ey));
                Path2D p = new Path2D.Double(); p.moveTo(ex, ey); p.lineTo(ex + Math.cos(t2 + 0.45) * 7, ey + Math.sin(t2 + 0.45) * 7); p.lineTo(ex + Math.cos(t2 - 0.45) * 7, ey + Math.sin(t2 - 0.45) * 7); p.closePath(); g.fill(p);
            }
        }

        String[] verdict() {
            int top = counts.isEmpty() ? 0 : counts.get(0).count(); Organisation o = org;
            if (time == 0) return new String[]{"Not yet stirred", "A thousand random functions. Nobody designed any of them, and nothing says what a good one is."};
            if (o == null) return new String[]{"Stirring", ""};
            if (top > 900 && !banned) return new String[]{"A copier has taken over", "One molecule reproduces itself and has crowded out everything else. Life of a sort, but a dull one. Try forbidding copying."};
            if (counts.size() <= 3 && o.core.isEmpty()) return new String[]{"Silent", "Almost everything here can only copy, and copying is forbidden, so no collision makes anything. A dead end."};
            if (novelty < 0.012 && o.share > 0.97) return new String[]{"Organised", o.core.size() + " kinds of molecule, each one made by collisions among the others." + (banned ? " Not one of them copies itself, yet the set as a whole persists." : " Copying is allowed here, but no single copier has won.")};
            if (novelty < 0.012) return new String[]{"Settled", String.format("Little new is being made. %.0f%% of the soup belongs to a set that makes itself.", o.share * 100)};
            if (o.share > 0.8) return new String[]{"Coming together", String.format("%.0f%% of the soup already belongs to a set that makes itself, though strangers still turn up.", o.share * 100)};
            return new String[]{"Boiling", String.format("%.0f%% of what gets made is new to the soup. No lasting organisation yet.", novelty * 100)};
        }

        final class Verdict extends Card {
            Verdict() { super(null); setPreferredSize(new Dimension(400, 190)); }
            void draw(Graphics2D g, int w, int h) {
                String[] v = verdict(); int tw = Math.min(330, w * 45 / 100);
                g.setFont(HEAD.deriveFont(21f)); g.setColor(GOLD); g.drawString(v[0], 14, 30);
                g.setFont(UI); g.setColor(TEXT); int y = wrap(g, v[1], 14, 54, tw - 14);
                if (!experiment.isEmpty()) { g.setColor(TEAL); wrap(g, experiment, 14, Math.max(y + 6, 122), tw - 14); }
                chart(g, tw + 20, 14, w - tw - 34, h / 2 - 20, w < 520 ? "Kinds" : "Kinds of molecule in the soup", GOLD, false);
                chart(g, tw + 20, h / 2 + 10, w - tw - 34, h / 2 - 20, w < 520 ? "New products" : "Products that were new to the soup", TEAL, true);
            }
            void chart(Graphics2D g, int x, int y, int w, int h, String name, Color c, boolean nov) {
                double max = nov ? 0.05 : 10; for (Reading r : readings) max = Math.max(max, nov ? r.novelty() : r.species());
                g.setFont(SMALLF.deriveFont(11f)); g.setColor(SOFT); g.drawString(name, x, y + 9);
                String now = readings.isEmpty() ? "" : nov ? String.format("%.1f%%", novelty * 100) : "" + counts.size(); g.setColor(c); g.drawString(now, x + w - g.getFontMetrics().stringWidth(now), y + 9);
                int t = y + 16, b = y + h; g.setColor(EDGE); g.drawLine(x, b, x + w, b);
                if (readings.size() < 2) return;
                Path2D p = new Path2D.Double(); long span = readings.get(readings.size() - 1).time();
                for (int i = 0; i < readings.size(); i++) { Reading r = readings.get(i); double px = x + w * r.time() / (double) span, py = b - (b - t) * (nov ? r.novelty() : r.species()) / max; if (i == 0) p.moveTo(px, py); else p.lineTo(px, py); }
                g.setColor(c); g.setStroke(new BasicStroke(1.6f)); g.draw(p); g.setStroke(new BasicStroke(1));
            }
        }

        /** The kinds of molecule present, commonest first. */
        final class Kinds extends JPanel {
            static final int ROW = 46; final JComponent list; final JScrollPane scroll;
            Kinds() {
                super(new BorderLayout()); setOpaque(false);
                list = new JComponent() {
                    @Override protected void paintComponent(Graphics g0) {
                        Graphics2D g = smooth(g0); Rectangle r = g.getClipBounds(); int w = getWidth();
                        for (int i = Math.max(0, r.y / ROW); i < Math.min(counts.size(), (r.y + r.height) / ROW + 1); i++) {
                            Count k = counts.get(i); int y = i * ROW; boolean me = chosen != null && k.s().term.equals(chosen.term);
                            if (me) { g.setColor(new Color(0x2A2F3C)); g.fillRoundRect(4, y + 1, w - 8, ROW - 2, 8, 8); }
                            portrait(k.s().term).paint(g, 10, y + 4, 62, ROW - 8, colour(k.s()));
                            g.setFont(CODE); g.setColor(TEXT); g.drawString(clip(g.getFontMetrics(), k.s().term.toString(), w - 140), 82, y + 21);
                            g.setColor(colour(k.s())); g.fillRoundRect(82, y + 29, Math.max(2, (int) ((w - 140) * k.count() / (double) Math.max(1, counts.get(0).count()))), 4, 4, 4);
                            g.setFont(SMALLF); g.setColor(SOFT); String n = "" + k.count(); g.drawString(n, w - 14 - g.getFontMetrics().stringWidth(n), y + 22);
                        }
                    }
                };
                list.addMouseListener(new MouseAdapter() { @Override public void mousePressed(MouseEvent e) { int i = e.getY() / ROW; if (i < counts.size()) choose(counts.get(i).s()); } });
                scroll = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
                scroll.setBorder(null); scroll.setOpaque(false); scroll.getViewport().setOpaque(false); scroll.getVerticalScrollBar().setUnitIncrement(ROW);
                darkBar(scroll);
                JPanel p = new JPanel(new BorderLayout()) { @Override protected void paintComponent(Graphics g0) { Graphics2D g = smooth(g0); g.setColor(PANEL); g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12); g.setFont(HEAD); g.setColor(TEXT); g.drawString("Who is here", 14, 25); } };
                p.setOpaque(false); p.setBorder(BorderFactory.createEmptyBorder(36, 0, 8, 0)); p.add(scroll); add(p);
            }
            void arrange() { Dimension d = new Dimension(100, counts.size() * ROW); if (!d.equals(list.getPreferredSize())) { list.setPreferredSize(d); list.revalidate(); } }
        }

        final class Detail extends Card {
            Detail() { super("The chosen molecule"); setPreferredSize(new Dimension(300, 260)); }
            void draw(Graphics2D g, int w, int h) {
                Species s = chosen; g.setFont(UI);
                if (s == null) { g.setColor(SOFT); wrap(g, chosenTerm == null ? "Click a molecule." : brief(chosenTerm, 60) + " is no longer in the soup.", 14, 50, w - 28); return; }
                g.setColor(INK); g.fillRoundRect(14, 38, 108, 92, 8, 8);
                portrait(s.term).paint(g, 20, 44, 96, 80, colour(s));
                g.setColor(TEXT); g.setFont(CODE); int y = chars(g, s.term.toString(), 134, 52, w - 146, 5);
                int count = 0; for (Count k : counts) if (k.s().term.equals(s.term)) count = k.count();
                g.setFont(SMALLF); g.setColor(SOFT); g.drawString(count + " in the soup", 134, Math.max(y + 4, 126));
                g.setFont(UI); g.setColor(TEXT); y = wrap(g, describe(s.term), 14, 153, w - 28);
                Organisation o = org; if (o == null) return;
                double all = 0; Flow best = null; for (Flow f : o.flows) if (f.to().term.equals(s.term)) { all += f.weight(); if (best == null || f.weight() > best.weight()) best = f; }
                g.setColor(SOFT); g.setFont(SMALLF);
                if (best == null) wrap(g, "Nothing now in the soup makes it.", 14, y + 4, w - 28);
                else wrap(g, String.format("Mostly made by %s (%.0f%% of the time).", brief(best.from().term, 24), 100 * best.weight() / all), 14, y + 4, w - 28);
            }
            int chars(Graphics2D g, String s, int x, int y, int w, int lines) {
                FontMetrics f = g.getFontMetrics(); int per = Math.max(4, w / f.charWidth('a'));
                for (int i = 0; i < lines && !s.isEmpty(); i++) { boolean cut = i == lines - 1 && s.length() > per; g.drawString(cut ? s.substring(0, per - 1) + "…" : s.substring(0, Math.min(per, s.length())), x, y); s = s.length() > per ? s.substring(per) : ""; y += f.getHeight(); }
                return y;
            }
        }
    }

    static void darkBar(JScrollPane s) {
        s.getVerticalScrollBar().setPreferredSize(new Dimension(9, 0)); s.getVerticalScrollBar().setOpaque(false);
        s.getVerticalScrollBar().setUI(new javax.swing.plaf.basic.BasicScrollBarUI() {
            private JButton none() { JButton b = new JButton(); b.setPreferredSize(new Dimension(0, 0)); return b; }
            @Override protected JButton createDecreaseButton(int o) { return none(); }
            @Override protected JButton createIncreaseButton(int o) { return none(); }
            @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) {}
            @Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) { g.setColor(new Color(0x4A5162)); smooth(g).fillRoundRect(r.x + 1, r.y, 6, r.height, 6, 6); }
        });
    }

    // =====================================================================
    //  7. THE KAUFFMAN TAB
    // =====================================================================

    static final String[] NETS = {
            "Kauffman's own: 100 genes, 2 wires each  (order for free)",
            "Too many wires: 100 genes, 5 wires each  (chaos)",
            "One wire each  (almost frozen)",
            "Small enough to see everything: 12 genes, 2 wires",
            "The same 12 genes, made reversible",
            "Kauffman's 100, made reversible"};

    static final class NetTab extends JPanel {
        Network net; Run run; Atlas atlas; int n = 100, k = 2; long seed = 5, startSeed = 1; boolean reversible, running; double owed, rate = 12;
        final Btn play, back, rev; final Slide genes, wires; final Portfolio right; int frozen = -1;
        List<Integer> lengths; int distinct, overruns; double[] spread; SwingWorker<?, ?> survey;

        NetTab() {
            setLayout(new BorderLayout(10, 6)); setOpaque(false); setBorder(BorderFactory.createEmptyBorder(6, 12, 12, 12));
            play = new Btn("Run", "Start or stop (space bar)", this::toggle);
            back = new Btn("Run it backwards", "Try to go back the way it came", this::turn);
            rev = new Btn("Reversible", "Combine each step with the state before last, so that nothing is ever forgotten", () -> { reversible = !reversible; fresh(); look(); });
            Btn world = new Btn("Networks ▾", "Networks worth seeing", null); world.addActionListener(e -> menu(world, NETS, this::preset));
            Btn wiring = new Btn("New network", "Rewire at random", () -> { seed = System.nanoTime() % 1_000_000; rebuild(); });
            Btn begin = new Btn("New start", "Same network, different starting state", () -> { startSeed++; fresh(); });
            Btn nudge = new Btn("Nudge a gene", "Flip one gene in a second copy and watch whether the difference spreads", () -> { run.nudge(); if (!running) toggle(); repaint(); });
            Slide sp = new Slide("Speed", 0.5, 130, v -> Math.round(Math.pow(150, v)) + " a second", v -> rate = Math.pow(150, v));
            genes = new Slide("Genes", (100 - 6) / 94.0, 120, v -> "" + n, v -> { int m = 6 + (int) Math.round(v * 94); if (m != n) { n = m; rebuild(); } });
            wires = new Slide("Wires into each", 0.2, 130, v -> "" + k, v -> { int m = 1 + (int) Math.round(v * 5); if (m != k) { k = m; rebuild(); } });
            add(bar(play, sp, world, genes, wires, wiring, begin, nudge, back, rev), BorderLayout.NORTH);
            JPanel mid = new JPanel(new GridLayout(1, 3, 10, 0)); mid.setOpaque(false);
            mid.add(new Ring()); mid.add(new Strip()); mid.add(right = new Portfolio()); add(mid, BorderLayout.CENTER);
            rebuild();
        }
        void toggle() { running = !running; play.setText(running ? "Pause" : "Run"); play.light(running); }
        void turn() { run.turnRound(); back.setText(run.backwards ? "Run it forwards" : "Run it backwards"); if (run.backwards && !running) toggle(); repaint(); }
        void preset(int p) {
            int[][] v = {{100, 2, 5, 0}, {100, 5, 1, 0}, {100, 1, 3, 0}, {12, 2, 10, 0}, {12, 2, 10, 1}, {100, 2, 5, 1}};
            n = v[p][0]; k = v[p][1]; seed = v[p][2]; reversible = v[p][3] == 1; startSeed = 1;
            genes.v = (n - 6) / 94.0; wires.v = (k - 1) / 5.0; rebuild(); if (!running) toggle();
        }
        void rebuild() {
            net = new Network(n, k, seed); atlas = n <= SMALL ? new Atlas(net) : null; lengths = null; fresh();
            look();
        }
        /** For networks too big to map: try 200 random starts, and nudge 200 of them. */
        void look() {
            lengths = null; spread = null; if (survey != null) survey.cancel(true);
            if (atlas != null) return;
            Network mine = net; boolean both = reversible; UnaryOperator<boolean[]> rule = both ? mine::nextPair : mine::next; int size = both ? 2 * mine.n : mine.n;
            survey = new SwingWorker<Object, Object>() {
                final List<Integer> l = new ArrayList<>(); final Set<String> loops = new HashSet<>(); int over; final double[] d = new double[41];
                @Override protected Object doInBackground() {
                    Random r = new Random(99);
                    for (int i = 0; i < 200; i++) {
                        boolean[] a = randomState(size, r), b = a.clone(); int g = size - 1 - r.nextInt(mine.n); b[g] = !b[g];
                        for (int t = 0; t < d.length; t++) { int x = 0; for (int j = size - mine.n; j < size; j++) if (a[j] != b[j]) x++; d[t] += x / 200.0; a = rule.apply(a); b = rule.apply(b); }
                    }
                    for (int i = 0; i < 200 && !isCancelled(); i++) {
                        boolean[] s = randomState(size, r); int[] q = Network.settle(rule, s, 3000);
                        if (q == null) { over++; continue; }
                        l.add(q[1]); for (int t = 0; t < q[0]; t++) s = rule.apply(s);
                        String low = key(s); for (int t = 0; t < q[1]; t++) { s = rule.apply(s); String x = key(s); if (x.compareTo(low) < 0) low = x; }
                        loops.add(low);
                    }
                    return null;
                }
                @Override protected void done() { if (!isCancelled() && mine == net && both == reversible) { lengths = l; distinct = loops.size(); overruns = over; spread = d; NetTab.this.repaint(); } }
            };
            survey.execute();
        }
        void fresh() { run = new Run(net, reversible, atlas, startSeed); frozen = -1; back.setText("Run it backwards"); rev.light(reversible); right.stale = true; repaint(); }
        void tick(double dt) {
            if (!running) return;
            owed = Math.min(owed + dt * rate, 40);
            boolean moved = false; while (owed >= 1) { run.step(); owed--; moved = true; }
            if (moved) { if (run.loop > 0 && frozen < 0) frozen = run.frozen(); repaint(); }
        }

        final class Ring extends Card {
            Ring() { super("The network now"); }
            void draw(Graphics2D g, int w, int h) {
                g.setFont(SMALLF); g.setColor(SOFT); g.drawString(n + " genes, " + net.k + (net.k == 1 ? " wire" : " wires") + " into each. Bright means on.", 14, 43);
                double cx = w / 2.0, room = h - 190, r = Math.min(w / 2.0 - 26, room / 2), cy = 60 + r;
                double[][] p = new double[n][]; for (int i = 0; i < n; i++) { double a = 2 * Math.PI * i / n - Math.PI / 2; p[i] = new double[]{cx + r * Math.cos(a), cy + r * Math.sin(a)}; }
                double dim = Math.min(1, 220.0 / (n * net.k));
                for (int i = 0; i < n; i++) for (int j : net.in[i]) {
                    boolean on = run.now[j]; if (i == j) continue; g.setColor(on ? fade(GOLD, 0.45 * dim + 0.1) : fade(SOFT, 0.1 * dim + 0.04));
                    g.draw(new QuadCurve2D.Double(p[j][0], p[j][1], cx + (p[j][0] + p[i][0] - 2 * cx) * 0.2, cy + (p[j][1] + p[i][1] - 2 * cy) * 0.2, p[i][0], p[i][1]));
                }
                double d = Math.max(3, Math.min(9, Math.PI * r / n * 0.8));
                for (int i = 0; i < n; i++) {
                    Ellipse2D e = new Ellipse2D.Double(p[i][0] - d, p[i][1] - d, 2 * d, 2 * d); g.setColor(run.now[i] ? GOLD : new Color(0x3A4050)); g.fill(e);
                    if (run.twin != null && run.twin[i] != run.now[i]) { g.setColor(RED); g.setStroke(new BasicStroke(2)); g.draw(e); g.setStroke(new BasicStroke(1)); }
                }
                int y = (int) Math.min(h - 78, cy + r + 44); g.setFont(UI); g.setColor(TEXT);
                String s = run.message.isEmpty() ? (reversible ? "Each step now also depends on the state before last." : "Starting from a random state.") : run.message;
                y = wrap(g, s, 14, y, w - 28); g.setColor(SOFT);
                if (run.twin != null) wrap(g, run.damage() == 0 ? "The nudge healed: the two copies agree again." : "The copies differ in " + run.damage() + " of " + n + " genes.", 14, y + 3, w - 28);
                else if (frozen >= 0 && !run.backwards) wrap(g, frozen + " of " + n + " genes have stopped changing altogether.", 14, y + 3, w - 28);
            }
        }

        final class Strip extends Card {
            Strip() { super("Its history"); }
            void draw(Graphics2D g, int w, int h) {
                g.setFont(SMALLF); g.setColor(SOFT); g.drawString("One row per step, newest at the bottom. One column per gene.", 14, 43);
                int top = 54, cell = Math.max(3, Math.min(8, (w - 28) / n)), rows = (h - top - 34) / cell, have = run.rows.size();
                double cw = (w - 28.0) / n;
                for (int i = 0; i < Math.min(rows, have); i++) {
                    int at = have <= rows ? i : have - rows + i; boolean[] s = run.rows.get(at), t = run.twinRows.get(at); int kind = run.kindOf.get(at);
                    Color on = kind == 2 ? TEAL : kind == 1 ? GOLD : new Color(0xD8D3C5);
                    for (int j = 0; j < n; j++) {
                        boolean diff = t != null && t[j] != s[j]; if (!s[j] && !diff) continue;
                        g.setColor(diff ? RED : on); g.fill(new Rectangle2D.Double(14 + j * cw, top + i * cell, Math.max(1, cw - 0.4), cell - (cell > 4 ? 0.6 : 0)));
                    }
                }
                int x = 14; g.setFont(SMALLF.deriveFont(11f));
                Object[][] key = {{new Color(0xD8D3C5), reversible ? "running" : "settling"}, {GOLD, "in a loop"}, {TEAL, "going back"}, {RED, "nudged copy differs"}};
                for (Object[] q : key) { g.setColor((Color) q[0]); g.fillRect(x, h - 19, 9, 9); g.setColor(SOFT); g.drawString((String) q[1], x + 13, h - 10); x += 25 + g.getFontMetrics().stringWidth((String) q[1]); }
            }
        }

        /** For small networks: the basin the network is in, and the price of its order. For large ones: a survey. */
        final class Portfolio extends JPanel {
            boolean stale = true; BufferedImage image; float[] px, py; int drawnBasin = -1, iw, ih; double scale = 1;
            Portfolio() { super(new GridLayout(2, 1, 0, 10)); setOpaque(false); add(new Basin()); add(new Price()); }

            final class Basin extends Card {
                Basin() { super(null); }
                void draw(Graphics2D g, int w, int h) {
                    g.setFont(HEAD); g.setColor(TEXT); g.drawString(atlas == null ? "If you nudge one gene" : "Where every state leads", 14, 25);
                    g.setFont(SMALLF); g.setColor(SOFT);
                    if (atlas == null) { ripple(g, w, h); return; }
                    if (reversible) {
                        wrap(g, "Every state now has exactly one past, so there are no branches to draw. The network can only go round, like this:", 14, 46, w - 28);
                        double r = Math.min(w, h - 90) * 0.32, cx = w / 2.0, cy = 80 + (h - 80) / 2.0, a = run.t * 0.12 - Math.PI / 2; g.setColor(TEAL); g.setStroke(new BasicStroke(1.5f));
                        g.draw(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r)); g.fill(new Ellipse2D.Double(cx + r * Math.cos(a) - 5, cy + r * Math.sin(a) - 5, 10, 10)); return;
                    }
                    int s = pack(run.now), b = atlas.basin[s];
                    double tx = g.getTransform().getScaleX();
                    if (stale || image == null || b != drawnBasin || iw != w || ih != h || tx != scale) { scale = tx; render(b, w, h); }
                    g.drawImage(image, 0, 0, w, h, null);
                    g.drawString(String.format("%,d of %,d states drain into this loop of %d. Loops in all: %d.", atlas.basinSize.get(b), atlas.states, atlas.loops.get(b).length, atlas.loops.size()), 14, 43);
                    g.setColor(RED); g.fill(new Ellipse2D.Double(px[s] - 5, py[s] - 5, 10, 10)); g.setColor(TEXT); g.draw(new Ellipse2D.Double(px[s] - 5, py[s] - 5, 10, 10));
                }
                void ripple(Graphics2D g, int w, int h) {
                    if (spread == null) { g.drawString("Trying it…", 14, 46); return; }
                    double end = spread[40], max = 4; for (double v : spread) max = Math.max(max, v * 1.1);
                    int y = wrap(g, String.format("Forty steps later, %.1f genes out of %d differ on average. ", end, n) + (end < 1 ? "The network shrugs it off." : end < 0.12 * n ? "The change stays small." : "One small change spreads through much of the network."), 14, 46, w - 28);
                    int x = 44, t = y + 6, b = h - 30, cw = w - x - 18; g.setFont(SMALLF.deriveFont(11f));
                    for (int q = 0; q <= 2; q++) { int gy = b - (b - t) * q / 2; g.setColor(EDGE); g.drawLine(x, gy, x + cw, gy); g.setColor(SOFT); g.drawString(String.format(max < 10 ? "%.1f" : "%.0f", max * q / 2), 14, gy + 4); }
                    for (int i = 0; i <= 40; i += 10) { String s = i == 40 ? "40 steps" : "" + i; int sw = g.getFontMetrics().stringWidth(s); g.drawString(s, Math.min(w - 14 - sw, x + cw * i / 40 - sw / 2), b + 15); }
                    Path2D p = new Path2D.Double(); for (int i = 0; i <= 40; i++) { double px = x + cw * i / 40.0, py = b - (b - t) * spread[i] / max; if (i == 0) p.moveTo(px, py); else p.lineTo(px, py); }
                    g.setColor(RED); g.setStroke(new BasicStroke(2.2f)); g.draw(p); g.setStroke(new BasicStroke(1));
                }
                void render(int b, int w, int h) {
                    stale = false; drawnBasin = b; iw = w; ih = h; int m = atlas.states; px = new float[m]; py = new float[m];
                    image = new BufferedImage(Math.max(1, (int) (w * scale)), Math.max(1, (int) (h * scale)), BufferedImage.TYPE_INT_ARGB); Graphics2D g = smooth(image.createGraphics()); g.scale(scale, scale);
                    int[] loop = atlas.loops.get(b); double[] leaves = new double[m]; int deep = 0; double total = 0;
                    for (int s : loop) { deep = Math.max(deep, weigh(s, leaves)); total += leaves[s]; }
                    double cx = w / 2.0, cy = 50 + (h - 58) / 2.0, R = Math.min(w / 2.0, (h - 58) / 2.0) - 6, r0 = loop.length == 1 ? 0 : R * Math.min(0.45, 0.1 + 0.025 * loop.length), a = -Math.PI / 2;
                    for (int s : loop) { double span = 2 * Math.PI * leaves[s] / total; place(g, s, a, span, r0, (R - r0) / Math.max(1, deep), cx, cy, leaves); a += span; }
                    g.setStroke(new BasicStroke(2.2f)); g.setColor(GOLD);
                    for (int i = 0; i < loop.length; i++) { int s = loop[i], t = loop[(i + 1) % loop.length]; g.draw(new Line2D.Float(px[s], py[s], px[t], py[t])); g.fill(new Ellipse2D.Float(px[s] - 3.5f, py[s] - 3.5f, 7, 7)); }
                    g.dispose();
                }
                int weigh(int s, double[] leaves) { int d = 0; double sum = 0; for (int p : atlas.pasts(s)) if (!atlas.onLoop[p]) { d = Math.max(d, 1 + weigh(p, leaves)); sum += leaves[p]; } leaves[s] = Math.max(1, sum); return d; }
                void place(Graphics2D g, int s, double a, double span, double r, double dr, double cx, double cy, double[] leaves) {
                    double mid = a + span / 2; px[s] = (float) (cx + r * Math.cos(mid)); py[s] = (float) (cy + r * Math.sin(mid));
                    for (int p : atlas.pasts(s)) if (!atlas.onLoop[p]) {
                        double q = span * leaves[p] / leaves[s]; place(g, p, a, q, r + dr, dr, cx, cy, leaves); a += q;
                        g.setColor(fade(SOFT, 0.35)); g.setStroke(new BasicStroke(0.7f)); g.draw(new Line2D.Float(px[s], py[s], px[p], py[p])); g.setColor(fade(TEXT, 0.75)); g.fill(new Ellipse2D.Float(px[p] - 1.1f, py[p] - 1.1f, 2.2f, 2.2f));
                    }
                }
            }

            final class Price extends Card {
                Price() { super(null); }
                void draw(Graphics2D g, int w, int h) {
                    g.setFont(HEAD); g.setColor(TEXT); g.drawString(atlas != null ? "The price of order" : "Two hundred random starts", 14, 25); g.setFont(SMALLF); g.setColor(SOFT);
                    if (atlas != null) price(g, w, h); else survey(g, w, h);
                }
                void price(Graphics2D g, int w, int h) {
                    double end = atlas.bitsAtEnd; int y = wrap(g, reversible ? "Nothing is forgotten, ever. The price is that nothing settles either."
                            : String.format("A state holds %d bits. Once the network settles, only %.1f are left. The rest is gone, which is why you can't run it back. %.0f%% of states have no past at all.", n, end, 100.0 * atlas.orphans / atlas.states), 14, 46, w - 28);
                    int x = 50, t = y + 6, b = h - 30, cw = w - x - 16, steps = 12;
                    g.setFont(SMALLF.deriveFont(11f));
                    for (int q = 0; q <= 2; q++) { int gy = b - (b - t) * q / 2; g.setColor(EDGE); g.drawLine(x, gy, x + cw, gy); g.setColor(SOFT); g.drawString(q * 50 + "%", 14, gy + 4); }
                    for (int i = 0; i <= steps; i += 3) { String s = "" + i; g.drawString(s, x + cw * i / steps - g.getFontMetrics().stringWidth(s) / 2, b + 15); }
                    String cap = "steps"; g.drawString(cap, x + cw / 8 - 14 , b + 15);
                    Path2D p = new Path2D.Double(); for (int i = 0; i <= steps; i++) { double qx = x + cw * i / (double) steps, qy = b - (b - t) * atlas.bits[i] / n; if (i == 0) p.moveTo(qx, qy); else p.lineTo(qx, qy); }
                    g.setStroke(new BasicStroke(reversible ? 1.4f : 2.4f)); g.setColor(reversible ? fade(GOLD, 0.5) : GOLD); g.draw(p); g.drawString("ordinary", x + cw - 50, (int) (b - (b - t) * atlas.bits[steps] / n) - 6);
                    g.setStroke(new BasicStroke(reversible ? 2.4f : 1.4f)); g.setColor(reversible ? TEAL : fade(TEAL, 0.6)); g.drawLine(x, t, x + cw, t); g.drawString("reversible", x + cw - 56, t + 14); g.setStroke(new BasicStroke(1));
                }
                void survey(Graphics2D g, int w, int h) {
                    if (lengths == null) { g.drawString("Trying them…", 14, 46); return; }
                    if (lengths.isEmpty()) { wrap(g, "Not one of the 200 found a loop within 3,000 steps. " + (reversible ? "With nothing forgotten there is nothing to settle into. It must come round to its start one day, but not soon." : "Loops exist, because the states are finite in number, but they are out of reach. This is chaos, not order."), 14, 46, w - 28); return; }
                    List<Integer> l = new ArrayList<>(lengths); Collections.sort(l); int mid = l.get(l.size() / 2), max = l.get(l.size() - 1);
                    int y = wrap(g, String.format("%d of 200 settled within 3,000 steps, into %d different %s. The typical loop is %,d long; the longest found is %,d.", l.size(), distinct, distinct == 1 ? "loop" : "loops", mid, max), 14, 46, w - 28);
                    int[] bin = new int[13]; int top = 0, last = 0; for (int v : l) { int q = 31 - Integer.numberOfLeadingZeros(v); bin[q]++; top = Math.max(top, bin[q]); last = Math.max(last, q); }
                    last = Math.max(last, 5); int b = h - 42, t = y + 14; double bw = (w - 28.0) / (last + 1); g.setFont(SMALLF.deriveFont(11f));
                    for (int i = 0; i <= last; i++) {
                        double bh = (b - t) * bin[i] / (double) top, x = 14 + i * bw; g.setColor(GOLD); if (bin[i] > 0) g.fill(new RoundRectangle2D.Double(x + 2, b - bh, bw - 4, bh, 4, 4));
                        String s = i == 0 ? "1" : (1 << i) + "–" + ((2 << i) - 1); if (bw < 34) s = "" + (1 << i); g.setColor(SOFT); g.drawString(s, (int) (x + bw / 2 - g.getFontMetrics().stringWidth(s) / 2.0), b + 14);
                        if (bin[i] > 0) { s = "" + bin[i]; g.setColor(TEXT); g.drawString(s, (int) (x + bw / 2 - g.getFontMetrics().stringWidth(s) / 2.0), (int) (b - bh) - 3); }
                    }
                    g.setColor(SOFT); g.drawString("Length of the loop, in steps", 14, h - 10);
                }
            }
        }
    }

    // =====================================================================
    //  7b. THE SHORE TAB
    // =====================================================================

    static final String[] SHORES = {
            "The circle of eight  (its root needs stirring)",
            "Three families, one root  (needs more stirring)",
            "A root that holds on  (survives without any)",
            "Another that holds on  (three families)",
            "Whatever is in The Soup now",
            "Ten thousand random molecules"};
    static final int[] SHORE_SEED = {23, 144, 350, 272};

    static final class ShoreTab extends JPanel {
        final SoupTab soupTab; final Object lock = new Object(); Shore shore; volatile boolean running; volatile double rate = 20;
        final Btn play, cutBtn, pluckBtn; final Slide stir; int world = 0; boolean plucking; double stirring;
        // copies for the painter
        int[] cells = new int[0]; int[] familyOf = new int[0]; List<Term> families = new ArrayList<>(); final Map<Term, Integer> slot = new LinkedHashMap<>();
        Map<Term, Integer> size = new HashMap<>(); Term marked; boolean named; double round, gather; int bare; Boolean makeable; String note = "";
        final List<double[]> story = new ArrayList<>(); boolean loading; int ticket;

        ShoreTab(SoupTab soupTab) {
            this.soupTab = soupTab;
            setLayout(new BorderLayout(10, 6)); setOpaque(false); setBorder(BorderFactory.createEmptyBorder(6, 12, 12, 12));
            play = new Btn("Run", "Start or stop (space bar)", this::toggle);
            Btn world = new Btn("Shores ▾", "What to lay on the grid", null); world.addActionListener(e -> menu(world, SHORES, this::load));
            Slide sp = new Slide("Speed", 0.6, 130, v -> Math.round(Math.pow(150, v)) + " rounds a second", v -> rate = Math.pow(150, v)); sp.setPreferredSize(new Dimension(175, 36));
            stir = new Slide("Stirring", 0, 210, v -> String.format(stirring < 0.1 ? "%.1f%%" : "%.0f%%", stirring * 100), v -> { stirring = v * v * v; if (shore != null) synchronized (lock) { shore.stirring = stirring; } });
            stir.setToolTipText("How often a partner or a landing place is picked from anywhere, instead of next door");
            cutBtn = new Btn("Drag to cut", "Dragging on the grid leaves bare ground", () -> mode(false)); pluckBtn = new Btn("Drag to pluck the root", "Dragging removes only the marked family, and leaves the others", () -> mode(true));
            Btn hole = new Btn("Cut a hole", "A round hole, fifty cells across", () -> act("Cut a hole fifty cells across.", s -> s.cut(i -> { int x = i % Shore.L - 50, y = i / Shore.L - 50; return x * x + y * y < 625; })));
            Btn half = new Btn("Take the root from the left half", "Remove the marked family from half the grid", () -> { if (marked != null) act("Took the marked family from the left half.", s -> s.remove(marked, i -> i % Shore.L < 50)); });
            Btn all = new Btn("Take it everywhere", "Remove the marked family altogether", () -> { if (marked != null) act("Took every last one of the marked family.", s -> s.remove(marked, i -> true)); });
            Btn again = new Btn("Start again", "The same soup, scattered afresh", () -> load(this.world));
            add(bar(play, sp, world, stir, again, hole, half, all, cutBtn, pluckBtn), BorderLayout.NORTH);
            JPanel right = new JPanel(new BorderLayout(10, 10)); right.setOpaque(false); right.setPreferredSize(new Dimension(470, 400));
            JPanel low = new JPanel(new GridLayout(2, 1, 0, 10)); low.setOpaque(false); low.add(new Families()); low.add(new Story());
            right.add(new Word(), BorderLayout.NORTH); right.add(low, BorderLayout.CENTER);
            add(new Ground(), BorderLayout.CENTER); add(right, BorderLayout.EAST); mode(false);
            Thread t = new Thread(null, this::work, "shore", 1L << 28); t.setDaemon(true); t.start();
        }
        void mode(boolean pluck) { plucking = pluck; cutBtn.light(!pluck); pluckBtn.light(pluck); }
        void toggle() { running = !running; play.setText(running ? "Pause" : "Run"); play.light(running); }
        void act(String what, Consumer<Shore> f) { if (shore == null) return; synchronized (lock) { f.accept(shore); } note = what; makeable = null; refresh(); }

        /** Settling a soup takes a moment, so it is done off the event thread. */
        void load(int k) {
            world = k; loading = true; note = ""; int mine = ++ticket; long seed = k < 2 ? 1 : 60 + k; repaint();
            Species[] borrowed = k == 4 ? soupTab.slots.clone() : null;
            Thread t = new Thread(null, () -> {
                Shore s;
                if (k < 4) { Soup soup = new Soup(1000, SHORE_SEED[k], true); for (int i = 0; i < 900_000; i++) soup.step(); s = new Shore(soup.slot, seed); }
                else if (k == 4) s = new Shore(borrowed, System.nanoTime());
                else { s = new Shore(System.nanoTime()); Soup soup = new Soup(1, System.nanoTime(), true); for (int i = 0; i < Shore.N; i++) s.cell[i] = s.id(soup.randomMolecule()); }
                SwingUtilities.invokeLater(() -> {
                    if (mine != ticket) return;
                    synchronized (lock) { shore = s; s.stirring = stirring; }
                    loading = false; story.clear(); slot.clear(); makeable = null; named = k < 4; marked = null;
                    Map<Term, Integer> f = s.families(); List<Term> l = new ArrayList<>(f.keySet());
                    l.sort((x, y) -> !f.get(y).equals(f.get(x)) ? f.get(y) - f.get(x) : Integer.compare(x.hash, y.hash));
                    if (k < 4) for (Term x : l) if (marked == null || nesting(x) > nesting(marked)) marked = x;
                    if (marked == null && !l.isEmpty()) marked = l.get(l.size() > 1 && k == 4 ? 1 : 0);
                    refresh();
                });
            }, "settle", 1L << 28);
            t.setDaemon(true); t.start();
        }
        void work() {
            double owed = 0; long last = System.nanoTime();
            while (true) {
                long now = System.nanoTime(); double dt = Math.min(0.1, (now - last) / 1e9); last = now;
                if (running && shore != null) synchronized (lock) {
                    owed = Math.min(owed + dt * rate * Shore.N, rate * Shore.N * 0.2 + 1); long stop = System.nanoTime() + 14_000_000;
                    while (owed >= 1 && System.nanoTime() < stop) { int n = (int) Math.min(owed, 500); for (int i = 0; i < n; i++) shore.step(); owed -= n; }
                    shore.tidy();
                }
                try { Thread.sleep(5); } catch (InterruptedException e) { return; }
            }
        }
        void refresh() {
            if (shore == null) return;
            synchronized (lock) {
                cells = shore.cell.clone(); round = shore.round();
                families = new ArrayList<>(); Map<Term, Integer> at = new HashMap<>(); size = new HashMap<>(); int[] of = new int[shore.terms.size()]; Arrays.fill(of, -1); bare = 0;
                for (int x : cells) { if (x < 0) { bare++; continue; }
                    if (of[x] < 0) { Term f = shore.terms.get(x).core(); Integer q = at.get(f); if (q == null) { at.put(f, q = families.size()); families.add(f); } of[x] = q; }
                    size.merge(families.get(of[x]), 1, Integer::sum); }
                familyOf = of; gather = marked == null ? 0 : shore.gathering(marked);
                if (marked != null && !size.containsKey(marked) && makeable == null && size.size() < 40) makeable = shore.canBeMade(marked);
            }
            if (size.containsKey(marked)) makeable = null;
            slot.keySet().removeIf(f -> !size.containsKey(f));
            List<Term> big = ranked();
            for (Term f : big.subList(0, Math.min(8, big.size()))) if (!f.equals(marked) && !slot.containsKey(f)) {
                if (slot.size() >= PLAIN.length) for (int i = big.size() - 1; i >= 8; i--) if (slot.remove(big.get(i)) != null) break;
                for (int i = 0; i < PLAIN.length; i++) if (!slot.containsValue(i)) { slot.put(f, i); break; }
            }
            slot.remove(marked);
            double share = marked == null ? 0 : size.getOrDefault(marked, 0) / (double) Math.max(1, Shore.N - bare);
            if (story.isEmpty() || round - story.get(story.size() - 1)[0] >= Math.max(0.5, story.get(story.size() - 1)[0] / 400) || story.get(story.size() - 1)[1] != share && !running)
                story.add(new double[]{round, share, bare / (double) Shore.N});
            if (story.size() > 1500) for (int i = story.size() - 2; i > 0; i -= 2) story.remove(i);
            repaint();
        }
        List<Term> ranked() { List<Term> l = new ArrayList<>(size.keySet()); l.sort((x, y) -> !size.get(y).equals(size.get(x)) ? size.get(y) - size.get(x) : Integer.compare(x.hash, y.hash)); return l; }
        static final Color[] PLAIN = {GOLD, new Color(0x5C9DF2), new Color(0x8CC665), new Color(0xA488F0), new Color(0x4FC1B0), new Color(0xF0A070), new Color(0x63C6E8), new Color(0xC2B8A3)};
        static final Color MARK = new Color(0xE8506A);
        Color colour(Term f) { if (f.equals(marked)) return MARK; Integer i = slot.get(f); return i == null ? new Color(0x666B77) : PLAIN[i]; }

        final class Ground extends Card {
            final BufferedImage img = new BufferedImage(Shore.L, Shore.L, BufferedImage.TYPE_INT_RGB); int mx = -1, my;
            Ground() {
                super("The shore");
                MouseAdapter m = new MouseAdapter() {
                    @Override public void mousePressed(MouseEvent e) { mouseDragged(e); }
                    @Override public void mouseMoved(MouseEvent e) { mx = e.getX(); my = e.getY(); repaint(); }
                    @Override public void mouseExited(MouseEvent e) { mx = -1; repaint(); }
                    @Override public void mouseDragged(MouseEvent e) {
                        mx = e.getX(); my = e.getY(); double u = side() / Shore.L, cx = (mx - left()) / u, cy = (my - 52) / u;
                        if (cx < -5 || cy < -5 || cx > Shore.L + 5 || cy > Shore.L + 5) return;
                        IntPredicate w = i -> Math.hypot(i % Shore.L + 0.5 - cx, i / Shore.L + 0.5 - cy) < 5;
                        act(plucking ? "You plucked out some of the marked family." : "You cut away some of the shore.", s -> { if (plucking) s.remove(marked, w); else s.cut(w); });
                    }
                };
                addMouseListener(m); addMouseMotionListener(m);
            }
            double side() { return Math.max(100, Math.min(getWidth() - 28, getHeight() - 66)); }
            double left() { return (getWidth() - side()) / 2; }
            void draw(Graphics2D g, int w, int h) {
                g.setFont(SMALLF); g.setColor(SOFT);
                g.drawString(clip(g.getFontMetrics(), loading ? "Settling a soup before laying it out…" : String.format("Round %,d. Molecules meet only their neighbours, except when stirred. Edges join up.", (long) round), w - 28), 14, 43);
                if (cells.length == 0) return;
                for (int i = 0; i < cells.length; i++) img.setRGB(i % Shore.L, i / Shore.L, cells[i] < 0 ? 0x0A0B0F : colour(families.get(familyOf[cells[i]])).getRGB());
                int x = (int) left(), s = (int) side(); g.drawImage(img, x, 52, s, s, null);
                if (mx >= 0) { double r = 5 * side() / Shore.L; g.setColor(plucking ? MARK : TEXT); g.draw(new Ellipse2D.Double(mx - r, my - r, 2 * r, 2 * r)); }
            }
        }

        final class Word extends Card {
            Word() { super(null); setPreferredSize(new Dimension(470, 176)); }
            void draw(Graphics2D g, int w, int h) {
                String head, say; double share = marked == null ? 0 : size.getOrDefault(marked, 0) / (double) Math.max(1, Shore.N - bare); String it = named ? "root" : "marked";
                if (shore == null || loading) { head = "One moment"; say = "Settling a soup, then scattering it over the grid."; }
                else if (share == 0) { head = "The " + it + " family is gone"; say = makeable == null ? "Click another in the list to follow that one instead." : makeable ? "But something still here can make it, so it may yet return." : "Nothing left on the shore can make it, so it will not come back by itself."; }
                else {
                    double then = share; for (double[] q : story) if (q[0] <= round - 100) then = q[1];
                    head = bare > 0 ? "Healing" : round < 1 ? "Scattered at random" : share < then * 0.75 ? "The " + it + " family is fading" : share > then * 1.33 ? "The " + it + " family is spreading" : "The " + it + " family is holding on";
                    say = String.format("The %s family makes up %.1f%% of the shore. ", it, share * 100) + (gather < 1.15 ? "Its members are scattered evenly." : String.format("Its members gather: their neighbours are family %.1f times as often as chance would have it.", gather))
                            + (bare > 0 ? String.format(" %.1f%% of the ground is bare.", bare * 100.0 / Shore.N) : "");
                }
                g.setFont(HEAD.deriveFont(21f)); g.setColor(share == 0 && !loading && shore != null ? MARK : GOLD); g.drawString(head, 14, 30);
                g.setFont(UI); g.setColor(TEXT); int y = wrap(g, say, 14, 54, w - 28);
                if (!note.isEmpty()) { g.setColor(TEAL); wrap(g, note, 14, y + 6, w - 28); }
            }
        }

        final class Families extends Card {
            Families() { super("The families"); addMouseListener(new MouseAdapter() { @Override public void mousePressed(MouseEvent e) {
                int i = (e.getY() - 52) / 24; List<Term> l = ranked(); if (e.getY() >= 52 && i < Math.min(l.size(), rows())) { marked = l.get(i); named = false; story.clear(); makeable = null; refresh(); } } }); }
            int rows() { return Math.max(1, (getHeight() - 60) / 24); }
            void draw(Graphics2D g, int w, int h) {
                g.setFont(SMALLF); g.setColor(SOFT); g.drawString("Red is the marked family. Click another to mark it instead.", 14, 43);
                List<Term> l = ranked();
                for (int i = 0; i < Math.min(l.size(), rows()); i++) {
                    Term f = l.get(i); int y = 52 + i * 24; double q = size.get(f) / (double) Math.max(1, Shore.N - bare);
                    g.setColor(colour(f)); g.fillRoundRect(14, y + 5, 12, 12, 4, 4);
                    g.setFont(CODE.deriveFont(12f)); g.setColor(TEXT); g.drawString(clip(g.getFontMetrics(), looks(f), w - 190), 36, y + 16);
                    g.setColor(EDGE); g.fillRoundRect(w - 140, y + 8, 80, 6, 6, 6); g.setColor(colour(f)); g.fillRoundRect(w - 140, y + 8, (int) Math.max(2, 80 * q), 6, 6, 6);
                    String s = String.format("%.1f%%", q * 100); g.setFont(SMALLF); g.setColor(SOFT); g.drawString(s, w - 14 - g.getFontMetrics().stringWidth(s), y + 16);
                }
            }
            /** Shown by its simplest possible member. */
            String looks(Term f) { Term t = f; do t = Term.lam(t); while (t.free > 0); return t.toString(); }
        }

        final class Story extends Card {
            Story() { super("How the marked family has fared"); }
            void draw(Graphics2D g, int w, int h) {
                g.setFont(SMALLF.deriveFont(11f)); if (story.isEmpty()) return;
                double max = 0.05, end = Math.max(50, story.get(story.size() - 1)[0]); for (double[] q : story) max = Math.max(max, Math.max(q[1], q[2]) * 1.1);
                int x = 48, t = 44, b = h - 28, cw = w - x - 18;
                for (int q = 0; q <= 2; q++) { int y = b - (b - t) * q / 2; g.setColor(EDGE); g.drawLine(x, y, x + cw, y); g.setColor(SOFT); g.drawString(String.format("%.0f%%", max * 50 * q), 14, y + 4); }
                g.drawString("0", x - 3, b + 15); String s = String.format("round %,d", (long) end); g.drawString(s, x + cw - g.getFontMetrics().stringWidth(s), b + 15);
                boolean cut = false; for (double[] q : story) cut |= q[2] > 0;
                for (int k = cut ? 2 : 1; k >= 1; k--) {
                    Path2D p = new Path2D.Double(); for (int i = 0; i < story.size(); i++) { double[] q = story.get(i); double px = x + cw * q[0] / end, py = b - (b - t) * q[k] / max; if (i == 0) p.moveTo(px, py); else p.lineTo(px, py); }
                    g.setColor(k == 1 ? MARK : SOFT); g.setStroke(new BasicStroke(k == 1 ? 2.2f : 1.3f)); g.draw(p); g.setStroke(new BasicStroke(1));
                }
                if (cut) { g.setColor(SOFT); g.drawString("grey: bare ground", x + cw / 2 - 40, b + 15); }
            }
        }
    }

    // =====================================================================
    //  8. THE GUIDE
    // =====================================================================

    static final String GUIDE = """
        <html><body style='font-family:serif;font-size:14px;color:#E9E4D6;margin:18px 40px 30px 40px;width:680px'>
        <h1 style='color:#E3B44C;font-size:24px'>Can there be organisation without any single thing copying itself?</h1>
        <p>In <b>The Soup</b>, order comes from parts that make each other. <b>The Shore</b> lays that soup on a grid and finds that it needs stirring. In <b>Kauffman's Networks</b>, order comes from fixed wiring. All of it turns out to depend on forgetting.</p>
        <h2 style='color:#E3B44C;font-size:18px'>The Soup</h2>
        <p>Each molecule is a function: something that takes a thing in and gives a thing back. When two collide, the first is given the second, and the answer is a new molecule. So <code>λa.a</code> takes <i>a</i> and gives back <i>a</i>, while <code>λab.a</code> takes two things and gives back the first. A random molecule drops out to make room. That is every rule there is. Walter Fontana and Leo Buss devised it in the early 1990s and called it AlChemy.</p>
        <p>Leave copying allowed and a molecule that copies itself will often take over. Now forbid it: any collision whose product is the same as either partner is thrown away. No molecule can reproduce. Many soups organise themselves all the same.</p>
        <p><b>Try this.</b></p>
        <ol>
        <li>Choose <i>Worlds, The ladder</i> and let it run until the verdict says Organised. On the map you will see one family standing in a column. Each member swallows whatever it meets and steps down one rung. Only the ones at the bottom actually use what they are given, and what they build lands back up the ladder. It is a clock that winds itself.</li>
        <li>Click a molecule on the map, then <i>Knock out this kind</i>. Every copy is gone, and nothing in the soup is able to copy. Watch how soon it comes back.</li>
        <li>Now try whole families. Let <i>A closed circle of eight</i> settle, click a molecule of the larger family and <i>Knock out its family</i>. The smaller one builds it again from nothing. Then do the same to the smaller family. The larger one cannot return the favour: that loss is for good. Then try <i>Three families, one root</i>, and find out which family the other two depend on.</li>
        <li>Drop in a hundred strangers, or write a molecule of your own.</li>
        <li>See <i>Choked</i>: forbidding copying does not guarantee anything. Some soups just go silent.</li>
        </ol>
        <p><b>The pictures</b> of molecules are John Tromp's lambda diagrams. A bar is a λ, a line hanging from it is a use of what that λ was given, and a link joining two lines applies the left to the right.</p>
        <h2 style='color:#E3B44C;font-size:18px'>The Shore</h2>
        <p>In The Soup, any molecule can meet any other. Here ten thousand of them lie on a grid and meet only their neighbours. Some soups have a <i>root</i>: one family that can rebuild the others, though they can't rebuild it. It is marked in red. <i>Stirring</i> sets how often a meeting, or a landing place, is picked from anywhere on the grid.</p>
        <ol>
        <li>Lay out <i>The circle of eight</i> with stirring at zero and press Run. The root gathers into clumps, and the clumps wink out.</li>
        <li>Start again with stirring at about 10%. Now the root survives. Find the least stirring that will save it.</li>
        <li>Choose <i>A root that holds on</i> and take the root from the left half. It creeps back from the right. Then take it everywhere.</li>
        <li>Cut a hole and watch it close from its edges, or drag on the grid to do damage of your own.</li>
        </ol>
        <p>Why should stillness be fatal? The likeliest reason is crowding. In the soups examined closely, a root molecule is only ever made in a meeting that already includes one. When they huddle they mostly meet each other, and many of those meetings give only copies, which are forbidden. That is an explanation, not a proof.</p>
        <h2 style='color:#E3B44C;font-size:18px'>Kauffman's Networks</h2>
        <p>Every gene is on or off. Each looks at a few others and follows a rule chosen by coin toss. A hundred such genes have about 1,000,000,000,000,000,000,000,000,000,000 possible states, yet with two wires into each they usually fall into a short loop. Stuart Kauffman called it order for free. Give each gene five wires and the order vanishes.</p>
        <p>It is not quite free. Many states lead to one, so the network forgets where it began, and you can't run it backwards.</p>
        <ol>
        <li>Choose <i>Small enough to see everything</i>. The picture on the right shows every state that drains into the present loop. <i>The price of order</i> counts what is forgotten, step by step.</li>
        <li>Press <i>Run it backwards</i>. It has to guess at every fork, and soon reaches a state with no past at all.</li>
        <li>Now choose <i>The same 12 genes, made reversible</i>. The rules are unchanged, but each step is combined with the state before last, which is Edward Fredkin's trick. Let it run, then run it backwards. It retraces every step to the beginning. But it no longer settles.</li>
        </ol>
        <p>That is the bargain. A network can settle down, or it can remember the way back. It can't do both.</p>
        <h2 style='color:#E3B44C;font-size:18px'>What this does not show</h2>
        <p>The ban on copying is imposed from outside; real chemistry has no such policeman. The Soup has no places in it, and even The Shore has no cells and no bodies: it regrows its mixture, never a shape. A collision that takes too long or grows too large is treated as a bounce, and those limits are choices. The organisations here maintain themselves, but they do not evolve in Darwin's sense.</p>
        <h2 style='color:#E3B44C;font-size:18px'>Reading</h2>
        <p>W. Fontana and L. W. Buss, “The Arrival of the Fittest”: Toward a Theory of Biological Organization, <i>Bulletin of Mathematical Biology</i> 56, 1994.<br>
        C. Mathis, D. Patel, W. Weimer and S. Forrest, Self-Organization in Computation and Chemistry: Return to AlChemy, <i>Chaos</i>, 2024.<br>
        S. Kauffman, <i>At Home in the Universe</i>, 1995.</p>
        </body></html>""";

    static JComponent guide() {
        JEditorPane p = new JEditorPane("text/html", GUIDE); p.setEditable(false); p.setBackground(PANEL); p.setCaretPosition(0);
        JScrollPane s = new JScrollPane(p); s.setBorder(BorderFactory.createEmptyBorder(6, 12, 12, 12)); s.setOpaque(false); s.getViewport().setBackground(PANEL); s.getVerticalScrollBar().setUnitIncrement(20); darkBar(s); return s;
    }

    // =====================================================================
    //  9. THE WINDOW
    // =====================================================================

    final JFrame frame = new JFrame("Alchemy Lab"); final SoupTab soupTab = new SoupTab(); final ShoreTab shoreTab = new ShoreTab(soupTab); final NetTab netTab = new NetTab();
    final CardLayout deck = new CardLayout(); final JPanel body = new JPanel(deck); final Btn[] tabs = new Btn[4]; int tab;

    AlchemyLab() {
        body.setOpaque(false); body.add(soupTab, "0"); body.add(shoreTab, "1"); body.add(netTab, "2"); body.add(guide(), "3");
        JPanel top = new JPanel(new BorderLayout()); top.setOpaque(false);
        JLabel title = new JLabel("Alchemy Lab"); title.setFont(HEAD.deriveFont(24f)); title.setForeground(GOLD); title.setBorder(BorderFactory.createEmptyBorder(8, 16, 4, 18));
        String[] names = {"The Soup", "The Shore", "Kauffman's Networks", "Guide"}; JPanel t = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 9)); t.setOpaque(false);
        for (int i = 0; i < 4; i++) { int k = i; tabs[i] = new Btn(names[i], null, () -> show(k)); t.add(tabs[i]); }
        top.add(title, BorderLayout.WEST); top.add(t, BorderLayout.CENTER);
        JPanel all = new JPanel(new BorderLayout()); all.setBackground(INK); all.add(top, BorderLayout.NORTH); all.add(body, BorderLayout.CENTER);
        frame.setContentPane(all); frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        Rectangle scr = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        frame.setSize(Math.min(1440, scr.width), Math.min(900, scr.height)); frame.setMinimumSize(new Dimension(1120, 700)); frame.setLocationRelativeTo(null);
        all.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("SPACE"), "go");
        all.getActionMap().put("go", new AbstractAction() { @Override public void actionPerformed(ActionEvent e) { if (tab == 0) soupTab.toggle(); else if (tab == 1) shoreTab.toggle(); else if (tab == 2) netTab.toggle(); } });
        long[] was = {System.nanoTime()};
        new javax.swing.Timer(40, e -> { long now = System.nanoTime(); double dt = (now - was[0]) / 1e9; was[0] = now;
            if (tab == 0 && soupTab.running) soupTab.refresh(false); if (tab == 1 && shoreTab.running) shoreTab.refresh(); if (tab == 2) netTab.tick(dt); }).start();
        show(0);
    }
    void show(int k) { if (k != 1 && shoreTab.running) shoreTab.toggle(); if (k != 0 && soupTab.running) soupTab.toggle(); if (k == 1 && shoreTab.shore == null && !shoreTab.loading) shoreTab.load(0);
        tab = k; deck.show(body, "" + k); for (int i = 0; i < 4; i++) tabs[i].light(i == k); }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--selftest")) { Thread t = new Thread(null, AlchemyLab::selfTest, "test", 1L << 28); t.start(); t.join(); return; }
        System.setProperty("apple.awt.application.name", "Alchemy Lab");
        SwingUtilities.invokeLater(() -> { ToolTipManager.sharedInstance().setDismissDelay(12000); AlchemyLab lab = new AlchemyLab(); lab.frame.setVisible(true); });
    }

    // =====================================================================
    // 10. CHECKS
    // =====================================================================

    static Term rootOf(Shore s) { Term r = null; for (Term f : s.families().keySet()) if (r == null || nesting(f) > nesting(r)) r = f; return r; }

    static int failures;
    static void check(boolean ok, String what) { System.out.println((ok ? "  ok    " : "  FAIL  ") + what); if (!ok) failures++; }
    static Term church(int n) { Term t = Term.var(0); for (int i = 0; i < n; i++) t = Term.app(Term.var(1), t); return Term.lam(Term.lam(t)); }

    static void selfTest() {
        Reducer r = new Reducer(); Term I = Parser.read("λa.a"), K = Parser.read("λab.a"), S = Parser.read("λabc.a c (b c)");
        System.out.println("Molecules");
        check(r.normal(Term.app(Term.app(S, K), K)).equals(I), "S K K = I");
        Term add = Parser.read("λmnfa.m f (n f a)"), mul = Parser.read("λmnf.m (n f)");
        check(r.normal(Term.app(Term.app(add, church(3)), church(4))).equals(church(7)), "3 + 4 = 7 in Church's numerals");
        check(r.normal(Term.app(Term.app(mul, church(3)), church(4))).equals(church(12)), "3 x 4 = 12");
        check(r.normal(Term.app(church(3), church(2))).equals(church(8)), "2 to the power 3 = 8");
        Term w = Parser.read("λa.a a"); check(r.collide(w, w) == null, "the endless molecule bounces");
        Random q = new Random(5); boolean round = true, stable = true;
        for (int i = 0; i < 5000; i++) { Term t = r.normal(randomTerm(q, 8, 0)); if (t == null) continue; round &= Parser.read(t.toString()).equals(t); stable &= t.equals(r.normal(t)) && t.free == 0; }
        check(round, "5,000 random molecules survive being printed and read back"); check(stable, "finished molecules are closed and stay finished");

        System.out.println("The soup");
        Soup s = new Soup(1000, 1, true); boolean copied = false; int total = 0;
        for (int i = 0; i < 400_000; i++) { s.step(); if ((s.last == Outcome.NEW || s.last == Outcome.KNOWN) && (s.lastC.equals(s.lastA) || s.lastC.equals(s.lastB))) copied = true; }
        for (Species x : s.living.values()) total += x.count;
        check(total == 1000, "molecules are conserved"); check(!copied, "with copying forbidden, no collision ever copied");
        Organisation o = new Organisation(s, 100); check(o.core.size() == s.living.size() && o.core.size() >= 8, "The ladder: all " + o.core.size() + " kinds are made by the others");
        boolean eats = true; for (Species x : s.living.values()) if (x.term.usesOfArgument() == 0) eats &= r.collide(x.term, I).equals(r.collide(x.term, K)); check(eats, "swallowers ignore their partner");
        Species top = o.looked.get(0); s.knockOut(x -> x == top, null); boolean gone = !s.living.containsKey(top.term); int took = 0; while (s.knockedKinds > 0 && took < 100_000) { s.step(); took++; }
        check(gone && s.knockedKinds == 0, "knocked out " + top.term + " completely; rebuilt after " + took + " collisions");

        Soup e = new Soup(1000, 23, true); for (int i = 0; i < 700_000; i++) e.step();
        o = new Organisation(e, 100); Map<Term, Integer> fam = new HashMap<>(); for (Species x : e.living.values()) fam.merge(x.family, x.count, Integer::sum);
        List<Term> order = new ArrayList<>(fam.keySet()); order.sort((x, y) -> fam.get(y) - fam.get(x));
        check(e.living.size() == 8 && o.core.size() == 8 && o.closed == 1, "The circle: eight kinds, and every collision among them stays among them");
        e.knockOut(x -> x.family.equals(order.get(0)), order.get(0)); for (int i = 0; i < 200_000; i++) e.step(); check(e.missing.isEmpty(), "its small family rebuilds the large one");
        e.knockOut(x -> x.family.equals(order.get(1)), order.get(1)); for (int i = 0; i < 200_000; i++) e.step(); check(e.missing.size() == 3, "its large family cannot rebuild the small one");

        System.out.println("The shore");
        int still = 0, stirred = 0, saved = 0, lostForGood = 0; boolean closed = true;
        Soup c8 = new Soup(1000, 23, true); for (int i = 0; i < 900_000; i++) c8.step();
        Soup hold = new Soup(1000, 350, true); for (int i = 0; i < 900_000; i++) hold.step();
        for (int seed = 1; seed <= 3; seed++) {
            Shore a = new Shore(c8.slot, seed), b = new Shore(c8.slot, seed); Term root = rootOf(a); b.stirring = 0.1; a.rounds(600); b.rounds(600);
            if (a.share(root) == 0 && !a.canBeMade(root)) still++; if (b.share(root) > 0.05) stirred++;
            Shore d = new Shore(hold.slot, seed); root = rootOf(d); d.rounds(200); d.remove(root, i -> i % Shore.L < 50); d.rounds(400); if (d.share(root) > 0.15) saved++;
            d.cut(i -> i % Shore.L < 30 && i / Shore.L < 30); d.rounds(200); for (int x : d.cell) closed &= x != Shore.BARE;
            d.remove(root, i -> true); d.rounds(200); if (d.share(root) == 0) lostForGood++;
        }
        check(still == 3, "circle of eight, no stirring: the root dies out and nothing left can make it (3 of 3)"); check(stirred == 3, "with 10% stirring it survives (3 of 3)");
        check(saved == 3, "where the root can live, the half that lost it is rescued from the other half (3 of 3)"); check(lostForGood == 3, "taken everywhere, it never returns (3 of 3)"); check(closed, "holes close");

        System.out.println("The networks");
        boolean agree = true, inverse = true, permutes = true;
        for (int seed = 1; seed <= 20; seed++) {
            Network n = new Network(12, 1 + seed % 4, seed); Random z = new Random(seed);
            for (int i = 0; i < 200; i++) { boolean[] x = randomState(12, z); agree &= pack(n.next(x)) == n.next(pack(x)); }
            Run run = new Run(new Network(100, 1 + seed % 5, seed), true, null, seed); for (int i = 0; i < 500; i++) run.step(); run.turnRound(); while (!run.halted) run.step(); inverse &= Arrays.equals(run.now, run.start) && Arrays.equals(run.before, run.startBefore) && run.backSteps == 500;
            Network m = new Network(7, 2, seed); BitSet hit = new BitSet(); for (int b = 0; b < 128; b++) for (int c = 0; c < 128; c++) hit.set(c << 7 | (m.next(c) ^ b)); permutes &= hit.cardinality() == 128 * 128;
        }
        check(agree, "both ways of stepping a network agree"); check(inverse, "reversible networks return to the exact start from 500 steps out"); check(permutes, "reversible step is one-to-one over every state");
        Atlas a = new Atlas(new Network(12, 2, 5)); int sum = 0; for (int x : a.basinSize) sum += x; boolean down = true; for (int i = 1; i < a.bits.length; i++) down &= a.bits[i] <= a.bits[i - 1] + 1e-9;
        check(sum == a.states, "every state belongs to exactly one basin"); check(Math.abs(a.bits[0] - 12) < 1e-9 && down, "information starts at 12 bits and only ever falls (to " + String.format("%.2f", a.bitsAtEnd) + ")");
        System.out.println(failures == 0 ? "\nAll is well." : "\n" + failures + " failed.");
    }
}
