import csv, json, sys
csv.field_size_limit(10**9)

def load_puzzles(path):
    out = []
    with open(path, newline='', encoding='utf-8') as f:
        for r in csv.DictReader(f):
            r['starting_values'] = json.loads(r['starting_values'])
            r['targets'] = json.loads(r['targets'])
            r['value_limit'] = int(r['value_limit'])
            r['registers'] = int(r['registers'])
            out.append(r)
    return out

def load_submission(path):
    with open(path, newline='', encoding='utf-8') as f:
        return {r['id']: json.loads(r['program']) for r in csv.DictReader(f)}

def write_submission(path, progs, ids):
    with open(path, 'w', newline='', encoding='utf-8') as f:
        w = csv.writer(f)
        w.writerow(['id', 'program'])
        for i in ids:
            w.writerow([i, json.dumps(progs[i], separators=(',', ':'))])

def validate(p, prog):
    """Return None if valid, else error string. Exact rule replay."""
    R = p['registers']; L = p['value_limit']
    if len(prog) > 4096: return 'too many instructions'
    if len(json.dumps(prog, separators=(',', ':')).encode()) > 131072: return 'cell too big'
    reg = [None] * R
    for k, v in enumerate(p['starting_values']):
        reg[k] = v
    need = set(p['targets']) - set(x for x in reg if x is not None)
    for n, ins in enumerate(prog):
        if not (isinstance(ins, list) and len(ins) == 4): return f'{n}: bad shape'
        op, i, j, d = ins
        if op not in '+-*/' or len(op) != 1: return f'{n}: bad op'
        for x in (i, j, d):
            if type(x) is not int or not 0 <= x < R: return f'{n}: bad index'
        a, b = reg[i], reg[j]
        if a is None or b is None: return f'{n}: undefined src'
        if op == '+': c = a + b
        elif op == '-':
            if a <= b: return f'{n}: nonpositive sub'
            c = a - b
        elif op == '*': c = a * b
        else:
            if a % b: return f'{n}: inexact div'
            c = a // b
        if c > L: return f'{n}: over limit {c}>{L}'
        reg[d] = c
        need.discard(c)
    if need: return f'missing {len(need)} targets'
    return None
