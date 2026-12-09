import sys, os, collections, math
sys.path.insert(0, os.path.dirname(__file__))
from common import *
D = os.path.join(os.path.dirname(__file__), '..', 'data')
P = load_puzzles(os.path.join(D, 'puzzles.csv'))
PP = load_puzzles(os.path.join(D, 'practice_puzzles.csv'))
S = load_submission(os.path.join(D, 'sample_submission.csv'))
tot = 0; bad = 0
for p in P:
    e = validate(p, S[p['id']]); bad += e is not None; tot += len(S[p['id']])
print('sample score', tot, 'invalid', bad)
lb = sum(len(set(p['targets']) - set(p['starting_values'])) for p in P)
print('scored lower bound', lb)
nt = [len(p['targets']) for p in P]; print('targets/puzzle min/med/max', min(nt), sorted(nt)[500], max(nt))
c = collections.Counter((r['family'], r['design_tier']) for r in PP); print(c)
for fam in ['independent','shared','multiplicative','mixed','tiny']:
    ex = [r for r in PP if r['family']==fam][:2]
    for r in ex:
        print(fam, r['design_tier'], 'start', r['starting_values'], 'ntar', len(r['targets']), 'lim %.2e'%r['value_limit'], 'lb', r['lower_bound'], 'tar', r['targets'][:6])
