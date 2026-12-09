"""Run solver over a puzzle file in parallel, keep best valid program per id.

usage: python -I src/run.py practice|scored [limit]
Best programs are cached in out/best_<set>.json; scored run also writes
out/submission.csv (falls back to the sample program when ours is worse/invalid).
"""
import json, os, sys, time
from multiprocessing import Pool

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from common import load_puzzles, load_submission, validate, write_submission
import solver

ROOT = os.path.join(HERE, '..')
DATA = os.path.join(ROOT, 'data')
OUT = os.path.join(ROOT, 'out')


def work(p):
    t0 = time.time()
    try:
        prog = solver.solve(p)
        err = None if prog is not None else 'no plan'
        if prog is not None:
            err = validate(p, prog)
    except Exception as e:  # keep going, report
        prog, err = None, repr(e)
    return p['id'], (prog if err is None else None), err, time.time() - t0


def main():
    which = sys.argv[1]
    limit = int(sys.argv[2]) if len(sys.argv) > 2 else None
    fname = 'puzzles.csv' if which == 'scored' else 'practice_puzzles.csv'
    P = load_puzzles(os.path.join(DATA, fname))
    if limit:
        P = P[:limit]
    os.makedirs(OUT, exist_ok=True)
    cache_path = os.path.join(OUT, f'best_{which}.json')
    best = json.load(open(cache_path)) if os.path.exists(cache_path) else {}
    t0 = time.time()
    errs = 0
    improved = 0
    with Pool(8) as pool:
        for n, (pid, prog, err, dt) in enumerate(pool.imap_unordered(work, P, chunksize=1), 1):
            if err:
                errs += 1
                print('ERR', pid, err, flush=True)
            elif pid not in best or len(prog) < len(best[pid]):
                best[pid] = prog
                improved += 1
            if n % 50 == 0:
                print(f'{n}/{len(P)} {time.time()-t0:.0f}s', flush=True)
                json.dump(best, open(cache_path, 'w'))
    json.dump(best, open(cache_path, 'w'))
    print(f'done {time.time()-t0:.0f}s errors={errs} improved={improved}')

    if which == 'practice':
        tot = sum(len(best[p['id']]) for p in P if p['id'] in best)
        lb = sum(int(p['lower_bound']) for p in P if p['id'] in best)
        fam = {}
        for p in P:
            if p['id'] in best:
                f = fam.setdefault(p['family'], [0, 0])
                f[0] += len(best[p['id']]); f[1] += int(p['lower_bound'])
        print('total', tot, 'lower_bound', lb, 'ratio %.2f' % (tot / max(lb, 1)))
        for k, (a, b) in sorted(fam.items()):
            print(f'  {k:15s} {a:7d} lb {b:6d} ratio {a/max(b,1):.2f}')
    else:
        S = load_submission(os.path.join(DATA, 'sample_submission.csv'))
        allP = load_puzzles(os.path.join(DATA, 'puzzles.csv'))
        final = {}
        for p in allP:
            cand = best.get(p['id'])
            if cand is not None and validate(p, cand) is None and len(cand) < len(S[p['id']]):
                final[p['id']] = cand
            else:
                final[p['id']] = S[p['id']]
        bad = [p['id'] for p in allP if validate(p, final[p['id']]) is not None]
        assert not bad, bad[:5]
        score = sum(len(v) for v in final.values())
        write_submission(os.path.join(OUT, 'submission.csv'), final, [p['id'] for p in allP])
        print('SCORE', score, 'from_ours', sum(final[p['id']] is best.get(p['id']) for p in allP))


if __name__ == '__main__':
    main()
