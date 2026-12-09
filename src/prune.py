# Greedy pruning: try deleting each instruction; keep the deletion if the program still passes validate().
import sys, json
sys.path.insert(0, 'src')
from common import load_puzzles, validate, write_submission
P = {p['id']: p for p in load_puzzles('data/puzzles.csv')}; ids = list(P)
M = json.load(open('out/best_merged.json'))
gain = {}
for k in ids:
    prog = M[k]; n0 = len(prog); i = len(prog) - 1
    while i >= 0:
        t = prog[:i] + prog[i+1:]
        if validate(P[k], t) is None: prog = t
        i -= 1
    if len(prog) < n0: gain[k] = (n0, len(prog)); M[k] = prog
print('improved', gain, 'total', sum(len(M[k]) for k in ids))
json.dump(M, open('out/best_merged.json', 'w'))
write_submission('out/submission_merged.csv', M, ids)
