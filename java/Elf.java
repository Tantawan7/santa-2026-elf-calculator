import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/**
 * Santa 2026 - The Elf Calculator: greedy solver with exact short-plan search.
 *
 * usage: java Elf <puzzles.txt> <out.txt> [threads] [c5:0/1] [ids-filter-prefix]
 * out line: id<TAB>JSON program
 */
public class Elf {
    static final int OP_ADD = 0, OP_SUB = 1, OP_MUL = 2, OP_DIV = 3;
    static final char[] OPC = {'+', '-', '*', '/'};
    static boolean USE_C5 = true, USE_C6 = true; static int C6_TRY = 4; static java.util.concurrent.atomic.AtomicLong stat5c = new java.util.concurrent.atomic.AtomicLong();
    static int stat5, stat6; static long SEED = 0; static int EVICT = 0; static double EW = 0.1; static int HELPERS = 0, LOOK_K = 1, LOOK_SLACK = 1; static double LOOK_W = 1.0, LOOK_FAR = 6;
    static final boolean DEBUG = System.getenv("ELF_DEBUG") != null;

    // ---------- arithmetic ----------
    static long apply(int op, long a, long b, long L) {
        switch (op) {
            case OP_ADD: { long c = a + b; return c <= L ? c : -1; }
            case OP_SUB: return a > b ? a - b : -1;
            case OP_MUL: { if (a > L / b) return -1; long c = a * b; return c <= L ? c : -1; }
            default: return (b != 0 && a % b == 0) ? a / b : -1;
        }
    }

    // inverse kinds: given t and z find u with:
    // 0: u+z=t  1: u-z=t  2: z-u=t  3: u*z=t  4: u/z=t  5: z/u=t
    static long inv(int k, long t, long z, long L) {
        switch (k) {
            case 0: return t > z ? t - z : -1;
            case 1: { long u = t + z; return u <= L ? u : -1; }
            case 2: return z > t ? z - t : -1;
            case 3: return t % z == 0 ? t / z : -1;
            case 4: { if (t > L / z) return -1; long u = t * z; return u <= L ? u : -1; }
            default: return z % t == 0 ? z / t : -1;
        }
    }

    static Node invNode(int k, Node u, Node z, long t) {
        switch (k) {
            case 0: return new Node(OP_ADD, u, z, t);
            case 1: return new Node(OP_SUB, u, z, t);
            case 2: return new Node(OP_SUB, z, u, t);
            case 3: return new Node(OP_MUL, u, z, t);
            case 4: return new Node(OP_DIV, u, z, t);
            default: return new Node(OP_DIV, z, u, t);
        }
    }

    // ---------- plan tree ----------
    static final class Node {
        final int op; final Node a, b; final long v; // op<0 => leaf (value in register)
        Node(long v) { this.op = -1; this.a = null; this.b = null; this.v = v; }
        Node(int op, Node a, Node b, long v) { this.op = op; this.a = a; this.b = b; this.v = v; }
        int cost(LongSet have) { // distinct non-leaf values not already present
            LongSet seen = new LongSet(16);
            return costRec(have, seen);
        }
        private int costRec(LongSet have, LongSet seen) {
            if (op < 0 || have.contains(v) || seen.contains(v)) return 0;
            seen.add(v);
            return 1 + a.costRec(have, seen) + b.costRec(have, seen);
        }
    }

    // ---------- open addressing long->long map ----------
    static final class LongMap {
        long[] keys; long[] vals; int mask, size;
        LongMap(int cap) { int c = Integer.highestOneBit(Math.max(4, cap * 2 - 1)) << 1; keys = new long[c]; vals = new long[c]; mask = c - 1; }
        static int h(long k) { k ^= k >>> 33; k *= 0xff51afd7ed558ccdL; k ^= k >>> 33; return (int) k; }
        boolean putIfAbsent(long k, long v) { // keys are >0
            if (size * 2 >= keys.length) grow();
            int i = h(k) & mask;
            while (keys[i] != 0) { if (keys[i] == k) return false; i = (i + 1) & mask; }
            keys[i] = k; vals[i] = v; size++; return true;
        }
        long get(long k) { int i = h(k) & mask; while (keys[i] != 0) { if (keys[i] == k) return vals[i]; i = (i + 1) & mask; } return Long.MIN_VALUE; }
        boolean contains(long k) { return get(k) != Long.MIN_VALUE; }
        void grow() { long[] ok = keys, ov = vals; keys = new long[ok.length * 2]; vals = new long[ok.length * 2]; mask = keys.length - 1; size = 0;
            for (int i = 0; i < ok.length; i++) if (ok[i] != 0) putIfAbsent(ok[i], ov[i]); }
    }
    static final class LongSet {
        LongMap m; LongSet(int c) { m = new LongMap(c); }
        void add(long k) { m.putIfAbsent(k, 0); } boolean contains(long k) { return m.contains(k); }
    }

    // ---------- searcher over a fixed register state ----------
    static final class Searcher {
        final long L; final long[] S; final int nS; final LongSet sSet;
        long[] v1; int[] v1code; int nV1; LongMap v1Map; // code: op<<12 | i<<6 | j  (S indices)
        LongMap a2; long[] a2keys; int nA2; // value -> code: k<<16 | j<<8 | kind   (j=255 => self)

        Searcher(long[] regs, long L) {
            this.L = L;
            long[] tmp = Arrays.stream(regs).filter(x -> x > 0).distinct().sorted().toArray();
            S = tmp; nS = S.length; sSet = new LongSet(64);
            for (long x : S) sSet.add(x);
            v1 = new long[nS * nS * 4 + 4]; v1code = new int[v1.length]; v1Map = new LongMap(v1.length);
            for (int i = 0; i < nS; i++) for (int j = 0; j < nS; j++) for (int op = 0; op < 4; op++) {
                if ((op == OP_ADD || op == OP_MUL) && j < i) continue;
                long c = apply(op, S[i], S[j], L);
                if (c <= 0 || sSet.contains(c)) continue;
                if (v1Map.putIfAbsent(c, nV1)) { v1[nV1] = c; v1code[nV1] = (op << 12) | (i << 6) | j; nV1++; }
            }
        }

        boolean inS(long v) { return sSet.contains(v); }
        Node leaf(long v) { return new Node(v); }
        Node v1Node(int k) { int c = v1code[k]; return new Node(c >> 12, leaf(S[(c >> 6) & 63]), leaf(S[c & 63]), v1[k]); }
        Node cheap(long v) { if (sSet.contains(v)) return leaf(v); long k = v1Map.get(v); return k == Long.MIN_VALUE ? null : v1Node((int) k); }
        int cheapCost(long v) { if (sSet.contains(v)) return 0; return v1Map.contains(v) ? 1 : -1; }

        void buildA2() {
            if (a2 != null) return;
            a2 = new LongMap(nV1 * (nS + 1) * 3);
            for (int k = 0; k < nV1; k++) {
                long u = v1[k];
                for (int j = 0; j < nS; j++) {
                    long z = S[j];
                    for (int kind = 0; kind < 6; kind++) {
                        long c = fwd(kind, u, z);
                        if (c > 0 && !sSet.contains(c) && !v1Map.contains(c)) a2.putIfAbsent(c, ((long) k << 16) | (j << 8) | kind);
                    }
                }
                long c = apply(OP_ADD, u, u, L);
                if (c > 0 && !sSet.contains(c) && !v1Map.contains(c)) a2.putIfAbsent(c, ((long) k << 16) | (255 << 8) | 0);
                c = apply(OP_MUL, u, u, L);
                if (c > 0 && !sSet.contains(c) && !v1Map.contains(c)) a2.putIfAbsent(c, ((long) k << 16) | (255 << 8) | 3);
            }
            a2keys = new long[a2.size]; int n = 0;
            for (long key : a2.keys) if (key != 0) a2keys[n++] = key;
            nA2 = n;
        }

        // value produced by combining u (first operand role in inv kinds) with z
        long fwd(int kind, long u, long z) {
            switch (kind) {
                case 0: return apply(OP_ADD, u, z, L);
                case 1: return apply(OP_SUB, u, z, L);
                case 2: return apply(OP_SUB, z, u, L);
                case 3: return apply(OP_MUL, u, z, L);
                case 4: return apply(OP_DIV, u, z, L);
                default: return apply(OP_DIV, z, u, L);
            }
        }

        Node a2Node(long v) {
            long code = a2.get(v);
            if (code == Long.MIN_VALUE) return null;
            int k = (int) (code >> 16), j = (int) ((code >> 8) & 255), kind = (int) (code & 255);
            Node u = v1Node(k);
            if (j == 255) return new Node(kind == 0 ? OP_ADD : OP_MUL, u, u, v);
            return invNode(kind, u, leaf(S[j]), v);
        }

        // node of cost <= 2 (exact-ish), or null
        Node upTo2(long v) {
            Node n = cheap(v);
            if (n != null) return n;
            return a2Node(v);
        }

        /** minimal-cost plan with cost <= maxc (search forms listed in comments) */
        Node find(long t, int maxc) {
            Node n = cheap(t);
            if (n != null || maxc < 2) return n;
            buildA2();
            n = a2Node(t);
            if (n != null || maxc < 3) return n;
            // cost 3: (A2 op S) , (V1 op V1)
            for (int j = 0; j < nS; j++) for (int kind = 0; kind < 6; kind++) {
                long u = inv(kind, t, S[j], L);
                if (u <= 0) continue;
                Node nu = a2Node(u);
                if (nu != null) return invNode(kind, nu, leaf(S[j]), t);
            }
            for (int k = 0; k < nV1; k++) for (int kind = 0; kind < 6; kind++) {
                long u = inv(kind, t, v1[k], L);
                if (u <= 0) continue;
                long ku = v1Map.get(u);
                if (ku != Long.MIN_VALUE) return invNode(kind, v1Node((int) ku), v1Node(k), t);
            }
            if (maxc < 4) return null;
            // cost 4: (A2 op V1), ((A2 op S) op S)
            for (int k = 0; k < nV1; k++) for (int kind = 0; kind < 6; kind++) {
                long u = inv(kind, t, v1[k], L);
                if (u <= 0) continue;
                Node nu = a2Node(u);
                if (nu != null) return invNode(kind, nu, v1Node(k), t);
            }
            for (int j = 0; j < nS; j++) for (int kind = 0; kind < 6; kind++) {
                long u = inv(kind, t, S[j], L);
                if (u <= 0 || sSet.contains(u) || v1Map.contains(u) || a2.contains(u)) continue;
                for (int j2 = 0; j2 < nS; j2++) for (int kind2 = 0; kind2 < 6; kind2++) {
                    long w = inv(kind2, u, S[j2], L);
                    if (w <= 0) continue;
                    Node nw = a2Node(w);
                    if (nw != null) return invNode(kind, invNode(kind2, nw, leaf(S[j2]), u), leaf(S[j]), t);
                }
            }
            if (maxc < 5) return null;
            // cost 5: (A2 op A2)
            for (int i = 0; i < nA2; i++) {
                long z = a2keys[i];
                for (int kind = 0; kind < 6; kind++) {
                    long u = inv(kind, t, z, L);
                    if (u <= 0) continue;
                    if (a2.contains(u)) return invNode(kind, a2Node(u), a2Node(z), t);
                }
            }
            return null;
        }
    }

    static Node find5(Searcher s, long t) { // A2 op A2
        s.buildA2(); long L = s.L;
        for (int i = 0; i < s.nA2; i++) {
            long z = s.a2keys[i];
            for (int kind = 0; kind < 6; kind++) {
                long u = inv(kind, t, z, L);
                if (u > 0 && s.a2.contains(u)) return invNode(kind, s.a2Node(u), s.a2Node(z), t);
            }
        }
        return null;
    }

    static Node cheap2(Searcher s, long v) { Node n = s.cheap(v); return n != null ? n : s.a2Node(v); }

    /** 6-op forms: X*y +- Z (X,Z in A1uA2, y in S) and X*Y +- Z (X,Y in S u A1, Z in A2). */
    static Node find6(Searcher s, long t) {
        s.buildA2(); long L = s.L;
        // form 1
        for (long y : s.S) {
            if (y < 2) continue;
            for (int i = 0; i < s.nA2 + s.nV1; i++) {
                long z = i < s.nA2 ? s.a2keys[i] : s.v1[i - s.nA2];
                long w = t - z;
                if (w > 0 && w % y == 0) { long x = w / y; if (s.a2.contains(x) || s.v1Map.contains(x))
                    return new Node(OP_ADD, new Node(OP_MUL, cheap2(s, x), s.leaf(y), w), cheap2(s, z), t); }
                w = t + z;
                if (w <= L && w % y == 0) { long x = w / y; if (s.a2.contains(x) || s.v1Map.contains(x))
                    return new Node(OP_SUB, new Node(OP_MUL, cheap2(s, x), s.leaf(y), w), cheap2(s, z), t); }
            }
        }
        // form 2
        int n1 = s.nS + s.nV1;
        long[] c1 = new long[n1];
        for (int i = 0; i < s.nS; i++) c1[i] = s.S[i];
        for (int i = 0; i < s.nV1; i++) c1[s.nS + i] = s.v1[i];
        Arrays.sort(c1);
        for (int i = 0; i < n1; i++) {
            long x = c1[i]; if (x < 2) continue;
            for (int j = i; j < n1; j++) {
                long y = c1[j];
                if (y > (L) / x) break;
                long p = x * y;
                long z = p > t ? p - t : t - p;
                if (z == 0 || !s.a2.contains(z)) continue;
                Node prod = new Node(OP_MUL, s.cheap(x), s.cheap(y), p);
                return p > t ? new Node(OP_SUB, prod, s.a2Node(z), t) : new Node(OP_ADD, prod, s.a2Node(z), t);
            }
        }
        return null;
    }

    // ---------- fallback: mixed radix with small beam ----------
    static int BEAM = 3, BEAM_DEPTH = 2, KOFF = 40;

    static int cheap2Cost(Searcher s, long v) {
        if (s.sSet.contains(v)) return 0;
        if (s.v1Map.contains(v)) return 1;
        return s.a2.contains(v) ? 2 : -1;
    }

    static Node radix(long t, Searcher s, int depth, int maxc, LongSet have) {
        Node p = s.find(t, depth == 0 ? maxc : Math.min(maxc, 4));
        if (p != null) return p;
        if (depth > 40) return null;
        long L = s.L;
        ArrayList<long[]> bases = new ArrayList<>(); // {b, cost, v1idx or -1}
        for (long b : s.S) if (b >= 2 && b < t) bases.add(new long[]{b, 0, -1});
        Integer[] order = new Integer[s.nV1]; int nc = 0;
        for (int k = 0; k < s.nV1; k++) if (s.v1[k] >= 2 && s.v1[k] < t) order[nc++] = k;
        Arrays.sort(order, 0, nc, (x, y) -> Long.compare(s.v1[y], s.v1[x]));
        for (int i = 0; i < Math.min(nc, 48); i++) bases.add(new long[]{s.v1[order[i]], 1, order[i]});
        if (bases.isEmpty()) return binary(t, s);
        double lt = Math.log(t) / Math.log(2);
        int W = depth < BEAM_DEPTH ? BEAM : 1;
        // top-W candidates: {score, q, r, sign, baseIndex}
        double[] cs = new double[W]; long[][] cv = new long[W][]; int filled = 0;
        for (int bi = 0; bi < bases.size(); bi++) {
            long[] B = bases.get(bi);
            long b = B[0]; long rm = t % b;
            for (int k = 0; k < KOFF; k++) {
                for (int sg = 0; sg < 2; sg++) {
                    long r;
                    if (sg == 0) { r = rm + k * b; if (r >= t) continue; }
                    else { r = ((b - rm) % b) + k * b; }
                    if (r < 0) continue;
                    int cr = r == 0 ? 0 : cheap2Cost(s, r);
                    if (cr < 0) continue;
                    long q;
                    if (sg == 0) q = (t - r) / b;
                    else { if (t > L - r) continue; q = (t + r) / b; }
                    if (q < 1 || q > L / b) continue;
                    int ops = (q > 1 ? 1 : 0) + (r != 0 ? 1 : 0) + cr + (int) B[1];
                    double gain = lt - Math.log(q) / Math.log(2);
                    double sc = gain / Math.max(ops, 1) - 1e-9 * k;
                    // insert into top-W
                    int pos = filled;
                    while (pos > 0 && cs[pos - 1] < sc) pos--;
                    if (pos >= W) continue;
                    for (int x = Math.min(filled, W - 1); x > pos; x--) { cs[x] = cs[x - 1]; cv[x] = cv[x - 1]; }
                    cs[pos] = sc; cv[pos] = new long[]{q, r, sg, bi};
                    if (filled < W) filled++;
                }
            }
        }
        if (filled == 0) {
            long[] B = bases.get(0);
            for (long[] x : bases) if (x[1] == 0 && x[0] > B[0]) B = x;
            long b = B[0], q = t / b, r = t % b;
            Node nb = B[2] < 0 ? s.leaf(b) : s.v1Node((int) B[2]);
            Node prod = nb;
            if (q > 1) { Node nq = radix(q, s, depth + 1, maxc, have); if (nq == null) return null; prod = new Node(OP_MUL, nq, nb, q * b); }
            if (r == 0) return prod;
            Node nr = radix(r, s, depth + 1, maxc, have); if (nr == null) return null;
            return new Node(OP_ADD, prod, nr, t);
        }
        Node best = null; int bestC = Integer.MAX_VALUE;
        for (int i = 0; i < filled; i++) {
            long q = cv[i][0], r = cv[i][1]; int sg = (int) cv[i][2];
            long[] B = bases.get((int) cv[i][3]);
            long b = B[0];
            Node nb = B[2] < 0 ? s.leaf(b) : s.v1Node((int) B[2]);
            Node prod = nb;
            if (q > 1) { Node nq = radix(q, s, depth + 1, maxc, have); if (nq == null) continue; prod = new Node(OP_MUL, nq, nb, q * b); }
            Node n = prod;
            if (r != 0) { Node nr = s.upTo2(r); n = sg == 0 ? new Node(OP_ADD, prod, nr, t) : new Node(OP_SUB, prod, nr, t); }
            int c = n.cost(have);
            if (c < bestC) { bestC = c; best = n; }
        }
        return best;
    }

    static Node binary(long t, Searcher s) {
        Node one = s.cheap(1);
        if (one == null) one = new Node(OP_DIV, s.leaf(s.S[0]), s.leaf(s.S[0]), 1);
        Node p = null; long v = 0;
        for (int i = 63 - Long.numberOfLeadingZeros(t); i >= 0; i--) {
            if (p == null) { p = one; v = 1; continue; }
            p = new Node(OP_ADD, p, p, v * 2); v *= 2;
            if (((t >> i) & 1) != 0) { p = new Node(OP_ADD, p, one, v + 1); v += 1; }
        }
        return p;
    }

    // ---------- machine ----------
    static final class Machine {
        final long L; final int R; final long[] regs; final long[] last; long clock = 0;
        final ArrayList<int[]> prog = new ArrayList<>();
        final HashSet<Long> covered = new HashSet<>();
        Machine(long L, int R, long[] start) {
            this.L = L; this.R = R; regs = new long[R]; last = new long[R];
            for (int i = 0; i < start.length; i++) { regs[i] = start[i]; covered.add(start[i]); }
            startVals = start.clone();
        }
        Machine(Machine o) {
            L = o.L; R = o.R; regs = o.regs.clone(); last = o.last.clone(); clock = o.clock;
            prog.addAll(o.prog); covered.addAll(o.covered); startVals = o.startVals;
        }
        int where(long v) { for (int i = 0; i < R; i++) if (regs[i] == v) return i; return -1; }
        LongSet have() { LongSet h = new LongSet(64); for (long x : regs) if (x > 0) h.add(x); return h; }
        int alloc(boolean[] prot) {
            for (int i = 0; i < R; i++) if (regs[i] == 0) return i;
            int best = -1;
            for (int i = 0; i < R; i++) if (!prot[i] && (best < 0 || last[i] < last[best])) best = i;
            return best;
        }
        // remaining uses of each value within the plan being emitted
        HashMap<Long, Integer> need = new HashMap<>();
        void countUses(Node n, HashSet<Long> visited) {
            need.merge(n.v, 1, Integer::sum);
            if (where(n.v) >= 0 || n.op < 0 || !visited.add(n.v)) return;
            countUses(n.a, visited); countUses(n.b, visited);
        }
        int emitPlan(Node n) {
            need.clear();
            countUses(n, new HashSet<>());
            return emit(n);
        }
        boolean better(int i, int j) { // should i be evicted rather than j?
            switch (EVICT) {
                case 1: return regs[i] > regs[j] || (regs[i] == regs[j] && last[i] < last[j]);
                case 2: { // LRU but keep starting values
                    boolean si = isStart(regs[i]), sj = isStart(regs[j]);
                    if (si != sj) return sj;
                    return last[i] < last[j]; }
                case 3: { // LRU among the larger half: score = age * log(value)
                    double a = (clock - last[i]) * Math.log(regs[i] + 1.0), b = (clock - last[j]) * Math.log(regs[j] + 1.0);
                    return a > b; }
                case 4: { double a = Math.log(regs[i]) / Math.log(2) + EW * (clock - last[i]), b = Math.log(regs[j]) / Math.log(2) + EW * (clock - last[j]); return a > b; }
                case 5: { boolean si = isStart(regs[i]), sj = isStart(regs[j]);
                    if (si != sj) return sj;
                    return regs[i] > regs[j] || (regs[i] == regs[j] && last[i] < last[j]); }
                default: return last[i] < last[j];
            }
        }
        long[] startVals;
        boolean isStart(long v) { for (long x : startVals) if (x == v) return true; return false; }
        int alloc2() {
            for (int i = 0; i < R; i++) if (regs[i] == 0) return i;
            int best = -1;
            for (int i = 0; i < R; i++) {
                Integer c = need.get(regs[i]);
                if (c != null && c > 0) continue;
                if (best < 0 || better(i, best)) best = i;
            }
            if (best < 0) throw new IllegalStateException("no free register");
            return best;
        }
        int emit(Node n) {
            int k = where(n.v);
            if (k >= 0) { last[k] = ++clock; need.merge(n.v, -1, Integer::sum); return k; }
            if (n.op < 0) throw new IllegalStateException("leaf missing " + n.v);
            int ka = emit(n.a);
            need.merge(n.a.v, 1, Integer::sum); // keep a alive while computing b
            int kb = emit(n.b);
            need.merge(n.a.v, -1, Integer::sum);
            ka = where(n.a.v); kb = where(n.b.v);
            long c = apply(n.op, regs[ka], regs[kb], L);
            if (c != n.v || c <= 0) throw new IllegalStateException("bad value");
            // sources are read before write: they may be overwritten now
            int d = alloc2();
            prog.add(new int[]{n.op, ka, kb, d});
            regs[d] = c; covered.add(c); last[d] = ++clock;
            need.merge(c, -1, Integer::sum);
            return d;
        }
    }

    // ---------- solve ----------
    static List<int[]> solve(long L, int R, long[] start, long[] targets, long seed) {
        Random rng = new Random(seed);
        boolean rnd = seed != 0;
        Machine m = new Machine(L, R, start);
        TreeSet<Long> rem = new TreeSet<>();
        for (long t : targets) if (!m.covered.contains(t)) rem.add(t);
        // optional helpers: values from V1 spread over log scale
        for (int h = 0; h < HELPERS && !rem.isEmpty(); h++) {
            Searcher s0 = new Searcher(m.regs, L);
            double lo = 0, hi = Math.log(L);
            // pick V1 value whose log is farthest from existing register logs
            int bestK = -1; double bestD = -1;
            for (int k = 0; k < s0.nV1; k++) {
                double lv = Math.log(s0.v1[k]);
                if (lv > 0.6 * hi) continue;
                double d = 1e9;
                for (long x : s0.S) d = Math.min(d, Math.abs(Math.log(x) - lv));
                if (d > bestD) { bestD = d; bestK = k; }
            }
            if (bestK < 0) break;
            m.emitPlan(s0.v1Node(bestK));
            rem.removeIf(m.covered::contains);
        }
        while (!rem.isEmpty()) {
            Searcher s = new Searcher(m.regs, L);
            LongSet have = m.have();
            ArrayList<Object[]> cands = new ArrayList<>(); // {Node, Integer cost}
            for (long t : rem) {
                Node p = s.find(t, 4);
                if (p != null) cands.add(new Object[]{p, p.cost(have)});
            }
            boolean far = cands.isEmpty();
            if (far) {
                int bestC = Integer.MAX_VALUE;
                for (long t : rem) {
                    Node p = radix(t, s, 0, 4, have);
                    if (p != null) { int c = p.cost(have); cands.add(new Object[]{p, c}); bestC = Math.min(bestC, c); }
                }
                if (USE_C5 && bestC > 5) {
                    for (long t : rem) { Node p = find5(s, t); if (p != null) { int c = p.cost(have); if (c < bestC) { cands.add(new Object[]{p, c}); bestC = c; stat5++; break; } } }
                }
                if (USE_C6 && bestC > 6) {
                    int tried = 0;
                    for (long t : rem) { if (tried++ >= C6_TRY) break; Node p = find6(s, t); if (p != null) { int c = p.cost(have); if (c < bestC) { cands.add(new Object[]{p, c}); bestC = c; stat6++; break; } } }
                }
            }
            if (cands.isEmpty()) return null;
            if (rnd) Collections.shuffle(cands, rng);
            cands.sort(Comparator.comparingInt(x -> (Integer) x[1]));
            int minC = (Integer) cands.get(0)[1];
            Node best = (Node) cands.get(0)[0]; int bestC = minC;
            int K = Math.min(LOOK_K, cands.size());
            if (K > 1) {
                double bestScore = Double.MAX_VALUE;
                for (int i = 0; i < K; i++) {
                    int c = (Integer) cands.get(i)[1];
                    if (c > minC + LOOK_SLACK) break;
                    Node p = (Node) cands.get(i)[0];
                    Machine m2 = new Machine(m);
                    m2.emitPlan(p);
                    double est = 0;
                    Searcher s2 = new Searcher(m2.regs, L);
                    for (long t : rem) {
                        if (m2.covered.contains(t)) continue;
                        Node q = s2.find(t, 3);
                        est += q == null ? LOOK_FAR : q.cost(m2.have());
                    }
                    double score = c + LOOK_W * est;
                    if (score < bestScore) { bestScore = score; best = p; bestC = c; }
                }
            }
            int before = m.prog.size();
            m.emitPlan(best);
            if (DEBUG) System.err.print(m.prog.size() - before + (far ? "*" : "") + " ");
            rem.removeIf(m.covered::contains);
        }
        return m.prog;
    }

    static String toJson(List<int[]> prog) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < prog.size(); i++) {
            int[] x = prog.get(i);
            if (i > 0) sb.append(',');
            sb.append("[\"").append(OPC[x[0]]).append("\",").append(x[1]).append(',').append(x[2]).append(',').append(x[3]).append(']');
        }
        return sb.append(']').toString();
    }

    public static void main(String[] args) throws Exception {
        List<String> lines = Files.readAllLines(Paths.get(args[0]));
        int threads = args.length > 2 ? Integer.parseInt(args[2]) : 8;
        if (args.length > 3) USE_C5 = !args[3].equals("0");
        if (System.getenv("ELF_LK") != null) LOOK_K = Integer.parseInt(System.getenv("ELF_LK"));
        if (System.getenv("ELF_LS") != null) LOOK_SLACK = Integer.parseInt(System.getenv("ELF_LS"));
        if (System.getenv("ELF_LW") != null) LOOK_W = Double.parseDouble(System.getenv("ELF_LW"));
        if (System.getenv("ELF_LF") != null) LOOK_FAR = Double.parseDouble(System.getenv("ELF_LF"));
        if (System.getenv("ELF_HELP") != null) HELPERS = Integer.parseInt(System.getenv("ELF_HELP"));
        if (System.getenv("ELF_EW") != null) EW = Double.parseDouble(System.getenv("ELF_EW"));
        if (System.getenv("ELF_EVICT") != null) EVICT = Integer.parseInt(System.getenv("ELF_EVICT"));
        if (System.getenv("ELF_SEED") != null) SEED = Long.parseLong(System.getenv("ELF_SEED"));
        if (System.getenv("ELF_C6") != null) USE_C6 = !System.getenv("ELF_C6").equals("0");
        if (System.getenv("ELF_C6TRY") != null) C6_TRY = Integer.parseInt(System.getenv("ELF_C6TRY"));
        if (System.getenv("ELF_BEAM") != null) BEAM = Integer.parseInt(System.getenv("ELF_BEAM"));
        if (System.getenv("ELF_BEAMD") != null) BEAM_DEPTH = Integer.parseInt(System.getenv("ELF_BEAMD"));
        String filter = args.length > 4 ? args[4] : null;
        List<String> work = new ArrayList<>();
        for (String l : lines) if (!l.isBlank() && (filter == null || l.startsWith(filter))) work.add(l);
        PrintWriter out = new PrintWriter(new BufferedWriter(new FileWriter(args[1])));
        ExecutorService ex = Executors.newFixedThreadPool(threads);
        AtomicInteger done = new AtomicInteger();
        AtomicLong total = new AtomicLong();
        long t0 = System.currentTimeMillis();
        List<Future<?>> fs = new ArrayList<>();
        for (String l : work) fs.add(ex.submit(() -> {
            String[] f = l.trim().split(" ");
            int p = 0; String id = f[p++]; long L = Long.parseLong(f[p++]); int R = Integer.parseInt(f[p++]);
            int n = Integer.parseInt(f[p++]); long[] st = new long[n]; for (int i = 0; i < n; i++) st[i] = Long.parseLong(f[p++]);
            int m = Integer.parseInt(f[p++]); long[] tg = new long[m]; for (int i = 0; i < m; i++) tg[i] = Long.parseLong(f[p++]);
            String res;
            try {
                List<int[]> prog = solve(L, R, st, tg, SEED == 0 ? 0 : SEED * 1000003L + id.hashCode());
                res = prog == null ? null : toJson(prog);
                if (prog != null) total.addAndGet(prog.size());
            } catch (Throwable e) { res = null; System.err.println(id + " " + e); }
            synchronized (out) { if (res != null) out.println(id + "\t" + res); out.flush(); }
            int d = done.incrementAndGet();
            if (d % 50 == 0) System.err.printf("%d/%d %.0fs total=%d%n", d, work.size(), (System.currentTimeMillis() - t0) / 1000.0, total.get());
            return null;
        }));
        for (Future<?> fu : fs) fu.get();
        ex.shutdown(); out.close();
        System.err.printf("done %d in %.0fs total=%d  c5hits=%d c6hits=%d%n", work.size(), (System.currentTimeMillis() - t0) / 1000.0, total.get(), stat5, stat6);
    }
}
