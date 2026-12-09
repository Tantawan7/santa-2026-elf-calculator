"""Probe hidden structure t = m*X + e."""
import sys, os, math, collections
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, HERE)
from common import load_puzzles

def convergents(x, y, maxq):
    a, b = x, y; h0, h1, k0, k1 = 0, 1, 1, 0
    while b:
        q = a // b; a, b = b, a - q * b
        h0, h1 = h1, q * h1 + h0; k0, k1 = k1, q * k1 + k0
        if k1 > maxq: return
        yield h1, k1

def find_m(T, maxq=1 << 26):
    big = [t for t in T if t > 1 << 20]
    cands = collections.Counter()
    for i in range(len(big)):
        for j in range(i + 1, len(big)):
            t1, t2 = big[i], big[j]
            for h, k in convergents(t2, t1, maxq):
                # t2/t1 ~ h/k => t1 ~ m*k, t2 ~ m*h
                err = abs(t2 * k - t1 * h)
                if err * (1 << 12) < t1 and k > 1:
                    m = round(t1 / k)
                    cands[m] += 1
    return cands

def score_m(T, m, E):
    ok = 0
    for t in T:
        r = t % m
        if min(r, m - r) <= E: ok += 1
    return ok

if __name__ == '__main__':
    P = {p['id']: p for p in load_puzzles(os.path.join(HERE, '..', 'data', 'practice_puzzles.csv'))}
    for pid in sys.argv[1:]:
        p = P[pid]; T = p['targets']
        c = find_m(T)
        print(pid, p['family'], p['starting_values'], 'cands', len(c))
        for m, n in c.most_common(5):
            # refine: neighbor m values may be off by rounding; check spread
            print('  m', m, 'votes', n)
        if c:
            m = c.most_common(1)[0][0]
            for t in T[:40]:
                X = round(t / m); e = t - X * m
                fs = []; n = X
                for q in range(2, 5000):
                    while n % q == 0: fs.append(q); n //= q
                print(f'   t={t} X={X} e={e} factors={fs} rest={n}')
