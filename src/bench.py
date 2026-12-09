"""Quick benchmark: python -I src/bench.py [n_per_family]"""
import os, sys, time
from multiprocessing import Pool
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, HERE)
from common import load_puzzles, validate
import solver

def work(p):
    t0 = time.time()
    prog = solver.solve(p)
    err = validate(p, prog) if prog is not None else 'none'
    return p['family'], (len(prog) if not err else None), int(p['lower_bound']), err, time.time() - t0

if __name__ == '__main__':
    n = int(sys.argv[1]) if len(sys.argv) > 1 else 10
    P = load_puzzles(os.path.join(HERE, '..', 'data', 'practice_puzzles.csv'))
    sel = []
    for f in ['independent', 'mixed', 'shared', 'multiplicative']:
        sel += [p for p in P if p['family'] == f and p['design_tier'] == 'hard'][:n]
    t0 = time.time()
    res = {}
    with Pool(8) as pool:
        for fam, L, lb, err, dt in pool.imap_unordered(work, sel):
            if err: print('ERR', fam, err)
            r = res.setdefault(fam, [0, 0, 0.0]); r[0] += L or 0; r[1] += lb; r[2] = max(r[2], dt)
    tot = sum(r[0] for r in res.values()); lbt = sum(r[1] for r in res.values())
    for k, (a, b, m) in sorted(res.items()):
        print(f'{k:15s} {a:6d} lb {b:5d} ratio {a/b:.2f} maxt {m:.1f}s')
    print(f'ALL {tot} ratio {tot/lbt:.3f} wall {time.time()-t0:.0f}s')
