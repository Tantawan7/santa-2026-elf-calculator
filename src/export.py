"""Write puzzles as plain text for the Java solver: id limit regs n s... m t..."""
import os, sys
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, HERE)
from common import load_puzzles
D = os.path.join(HERE, '..', 'data')
for name, f in (('scored', 'puzzles.csv'), ('practice', 'practice_puzzles.csv')):
    with open(os.path.join(D, name + '.txt'), 'w') as o:
        for p in load_puzzles(os.path.join(D, f)):
            o.write(' '.join(map(str, [p['id'], p['value_limit'], p['registers'], len(p['starting_values'])] + p['starting_values'] + [len(p['targets'])] + p['targets'])) + '\n')
