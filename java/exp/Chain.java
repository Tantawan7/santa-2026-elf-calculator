import java.nio.file.*; import java.util.*;
// Backward chain search: t = x op s (s in pool), recursively, until x in pool. Report min depth per target.
public class Chain {
    static long L; static long[] pool; static HashSet<Long> poolSet = new HashSet<>();
    static long nodes;
    static boolean dfs(long t, int d) {
        nodes++;
        if (poolSet.contains(t)) return true;
        if (d == 0) return false;
        for (long s : pool) {
            long[] c = new long[6]; int n = 0;
            if (t > s) c[n++] = t - s;
            if (t + s <= L) c[n++] = t + s;
            if (s > t) c[n++] = s - t;
            if (t % s == 0) c[n++] = t / s;
            if (t <= L / s) c[n++] = t * s;
            for (int i = 0; i < n; i++) if (c[i] > 0 && dfs(c[i], d - 1)) return true;
        }
        return false;
    }
    public static void main(String[] a) throws Exception {
        for (String l : Files.readAllLines(Paths.get(a[0]))) {
            String[] f = l.split(" "); if (!f[0].equals(a[1])) continue;
            int p = 1; L = Long.parseLong(f[p++]); p++;
            int n = Integer.parseInt(f[p++]); long[] st = new long[n]; for (int i = 0; i < n; i++) st[i] = Long.parseLong(f[p++]);
            int m = Integer.parseInt(f[p++]); long[] tg = new long[m]; for (int i = 0; i < m; i++) tg[i] = Long.parseLong(f[p++]);
            // pool: starts plus pairwise products/sums (cost 1 each in reality)
            TreeSet<Long> ps = new TreeSet<>(); for (long x : st) ps.add(x);
            if (a.length > 2) for (long x : st) for (long y : st) { ps.add(x * y); ps.add(x + y); if (x > y) ps.add(x - y); }
            pool = ps.stream().mapToLong(x -> x).toArray(); for (long x : pool) poolSet.add(x);
            System.out.println(Arrays.toString(st) + " pool " + pool.length);
            int maxD = Integer.parseInt(System.getProperty("maxd", "7"));
            for (int i = 0; i < Math.min(m, 6); i++) {
                int found = -1; nodes = 0; long t0 = System.currentTimeMillis();
                for (int d = 1; d <= maxD; d++) if (dfs(tg[i], d)) { found = d; break; }
                System.out.println(tg[i] + " depth " + found + " nodes " + nodes + " " + (System.currentTimeMillis() - t0) + "ms");
            }
        }
    }
}
