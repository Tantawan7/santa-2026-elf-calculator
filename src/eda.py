# EDA of the 1000 scored puzzles, using the R0 public programs (Santa likes Elfs v66) for lengths.
import sys, json, math, statistics as st
sys.path.insert(0, 'src')
from common import load_puzzles, load_submission
P = {p['id']: p for p in load_puzzles('data/puzzles.csv')}; ids = list(P)
R = load_submission('public/r0_v66.csv'); B = load_submission('public/best_dra.csv'); O = load_submission('out/submission.csv')
rows = []
for k in ids:
    p = P[k]; s = set(p['starting_values']); T = p['targets']
    lb = sum(1 for t in T if t not in s)
    bits = [int(t).bit_length() for t in T]
    span = max(bits) - min(bits)
    # small-prime smoothness: share of targets whose largest prime factor <= 1000 (trial division only up to 1000)
    def smooth(n):
        for q in range(2, 1001):
            while n % q == 0: n //= q
        return n == 1
    sm = sum(smooth(int(t)) for t in T) / len(T)
    st_ = sorted(T); gaps = [b - a for a, b in zip(st_, st_[1:])]
    near = sum(1 for g in gaps if g < 2**16) / max(1, len(gaps))   # near-duplicate targets
    rows.append(dict(id=k, n=len(T), lb=lb, maxb=max(bits), span=span, limb=int(p['value_limit']).bit_length(),
                     nstart=len(p['starting_values']), smooth=sm, near=near, r0=len(R[k]), best=len(B[k]), ours=len(O[k]),
                     ratio=len(R[k]) / max(1, lb)))
def cluster(r):
    if r['n'] <= 12: return 'C1 tiny (<=12 targets)'
    if r['smooth'] >= 0.5: return 'C2 smooth/multiplicative'
    if r['near'] >= 0.3: return 'C3 near-duplicate targets (shared helpers)'
    if r['maxb'] >= 50: return 'C4 wide 50-60 bit independent'
    return 'C5 independent ~40 bit'
for r in rows: r['cl'] = cluster(r)
json.dump(rows, open('out/eda_rows.json', 'w'))
print('total R0', sum(r['r0'] for r in rows), 'LB', sum(r['lb'] for r in rows))
print('| Cluster | Puzzles | Mean targets | Mean max bits | Mean R0 length | R0/LB | Share of R0 total | Improved R0->best |')
print('|---|---|---|---|---|---|---|---|')
tot = sum(r['r0'] for r in rows)
for c in sorted(set(r['cl'] for r in rows)):
    g = [r for r in rows if r['cl'] == c]
    imp = sum(1 for r in g if r['best'] < r['r0'])
    print(f"| {c} | {len(g)} | {st.mean(r['n'] for r in g):.1f} | {st.mean(r['maxb'] for r in g):.1f} | {st.mean(r['r0'] for r in g):.1f} | {st.mean(r['ratio'] for r in g):.2f} | {100*sum(r['r0'] for r in g)/tot:.1f}% | {imp} |")
print('improved R0->best:', [(r['id'], r['cl'], r['r0'], r['best'], round(r['ratio'],2)) for r in rows if r['best'] < r['r0']])
A = [40,98,108,154,234,248,260,261,315,323,410,434,489,503,544,576,585,713,765,863]
print('\nassigned:')
for i in A:
    r = next(x for x in rows if x['id'] == 'scored_%04d' % i)
    print(r['id'], r['cl'], 'n', r['n'], 'maxb', r['maxb'], 'near', round(r['near'],2), 'smooth', round(r['smooth'],2), 'R0', r['r0'], 'LB', r['lb'], 'ratio', round(r['ratio'],2), 'ours', r['ours'])
# ratio distribution percentile per puzzle
rs = sorted(r['ratio'] for r in rows)
print('ratio quartiles', [round(rs[int(q*999)],2) for q in (0.1,0.25,0.5,0.75,0.9)])
