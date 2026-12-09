"""Validate Java output and merge into best-known programs.

usage: python -I src/collect.py practice|scored <java_out.txt> [more.txt ...]
Keeps out/best_<set>.json (shortest valid program per id). For scored, writes
out/submission.csv using the sample program wherever we have nothing better.
"""
import json, os, sys
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, HERE)
from common import load_puzzles, load_submission, validate, write_submission

ROOT = os.path.join(HERE, '..'); DATA = os.path.join(ROOT, 'data'); OUT = os.path.join(ROOT, 'out')


def main():
    which = sys.argv[1]
    P = load_puzzles(os.path.join(DATA, 'puzzles.csv' if which == 'scored' else 'practice_puzzles.csv'))
    byid = {p['id']: p for p in P}
    cache = os.path.join(OUT, f'best_{which}.json')
    best = json.load(open(cache)) if os.path.exists(cache) else {}
    bad = improved = seen = 0
    run_tot = {}
    for path in sys.argv[2:]:
        for line in open(path, encoding='utf-8'):
            if not line.strip():
                continue
            pid, js = line.rstrip('\n').split('\t')
            prog = json.loads(js)
            err = validate(byid[pid], prog)
            seen += 1
            if err:
                bad += 1; print('INVALID', pid, err); continue
            run_tot[pid] = min(run_tot.get(pid, 10**9), len(prog))
            if pid not in best or len(prog) < len(best[pid]):
                best[pid] = prog; improved += 1
    json.dump(best, open(cache, 'w'))
    print(f'read {seen} invalid {bad} improved {improved}; this-run total {sum(run_tot.values())} over {len(run_tot)}')
    if which == 'practice':
        fam = {}
        for p in P:
            if p['id'] in run_tot:
                f = fam.setdefault(p['family'], [0, 0]); f[0] += run_tot[p['id']]; f[1] += int(p['lower_bound'])
        for k, (a, b) in sorted(fam.items()):
            print(f'  {k:15s} {a:7d} lb {b:6d} ratio {a/max(b,1):.2f}')
        a = sum(x[0] for x in fam.values()); b = sum(x[1] for x in fam.values())
        print(f'  ALL {a} lb {b} ratio {a/max(b,1):.3f}')
    else:
        S = load_submission(os.path.join(DATA, 'sample_submission.csv'))
        final = {}
        ours = 0
        for p in P:
            c = best.get(p['id'])
            if c is not None and len(c) < len(S[p['id']]) and validate(p, c) is None:
                final[p['id']] = c; ours += 1
            else:
                final[p['id']] = S[p['id']]
        assert all(validate(p, final[p['id']]) is None for p in P)
        write_submission(os.path.join(OUT, 'submission.csv'), final, [p['id'] for p in P])
        print('SUBMISSION SCORE', sum(len(v) for v in final.values()), 'ours used', ours, '/', len(P))


if __name__ == '__main__':
    main()
