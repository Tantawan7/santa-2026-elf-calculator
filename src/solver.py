"""Greedy search solver for Santa 2026 - The Elf Calculator.

State = register file. Each round: find the remaining target that is cheapest to
build from the current registers (exact search up to 3 instructions), emit it.
If no target is within 3 instructions, build one with a mixed-radix reduction
t = b*q +/- r (b a register, r cheap), recursing on q.
"""
import math

OPS = '+-*/'
RADIX_TRY = 10


def apply(op, a, b):
    if op == '+':
        return a + b
    if op == '-':
        return a - b if a > b else None
    if op == '*':
        return a * b
    if b and a % b == 0:
        return a // b
    return None


# Plan nodes: ('r', value)  -> value already in a register
#             (op, A, B)    -> compute from sub-plans
def plan_cost(p):
    if p[0] == 'r':
        return 0
    return 1 + plan_cost(p[1]) + plan_cost(p[2])


class Machine:
    def __init__(self, puzzle):
        self.R = puzzle['registers']
        self.L = puzzle['value_limit']
        self.regs = [None] * self.R
        self.last = [0] * self.R
        self.clock = 0
        self.prog = []
        for k, v in enumerate(puzzle['starting_values']):
            self.regs[k] = v
        self.covered = set(puzzle['starting_values'])

    def where(self, v):
        try:
            return self.regs.index(v)
        except ValueError:
            return None

    def alloc(self, protect):
        free = [k for k in range(self.R) if self.regs[k] is None]
        if free:
            return free[0]
        cand = [k for k in range(self.R) if k not in protect]
        # evict least recently used; ties -> smaller value less useful? keep simple
        return min(cand, key=lambda k: self.last[k])

    def emit(self, plan, protect=None):
        """Emit instructions for plan; returns register holding its value."""
        protect = set() if protect is None else protect
        regs_needed = set()

        def collect(p):
            if p[0] == 'r':
                k = self.where(p[1])
                assert k is not None, p
                regs_needed.add(k)
            else:
                collect(p[1]); collect(p[2])
        collect(plan)
        prot = set(protect) | regs_needed

        def evalp(p):
            if p[0] == 'r':
                return p[1]
            return apply(p[0], evalp(p[1]), evalp(p[2]))

        def go(p):
            if p[0] == 'r':
                k = self.where(p[1])
                self.clock += 1
                self.last[k] = self.clock
                return k
            v = evalp(p)
            k0 = self.where(v)
            if k0 is not None:
                self.clock += 1
                self.last[k0] = self.clock
                prot.add(k0)
                return k0
            ka = go(p[1])
            prot.add(ka)
            kb = go(p[2])
            prot.add(kb)
            a, b = self.regs[ka], self.regs[kb]
            c = apply(p[0], a, b)
            assert c is not None and 0 < c <= self.L, (p[0], a, b, c)
            existing = self.where(c)
            d = self.alloc(prot)
            self.prog.append([p[0], ka, kb, d])
            self.regs[d] = c
            self.covered.add(c)
            self.clock += 1
            self.last[d] = self.clock
            # sources consumed: free their protection unless still needed
            if ka not in regs_needed:
                prot.discard(ka)
            if kb not in regs_needed:
                prot.discard(kb)
            prot.add(d)
            return d
        return go(plan)


class Searcher:
    """Exact short-plan search over current register values."""

    def __init__(self, regs, L):
        self.L = L
        S = sorted(set(v for v in regs if v is not None))
        self.S = S
        self.Sset = set(S)
        V1 = {}
        for i, a in enumerate(S):
            for b in S[i:]:
                for op, x, y in (('+', a, b), ('*', a, b)):
                    c = apply(op, x, y)
                    if c is not None and c <= L and c not in self.Sset and c not in V1:
                        V1[c] = (op, ('r', x), ('r', y))
                hi, lo = (b, a) if b >= a else (a, b)
                for op in '-/':
                    c = apply(op, hi, lo)
                    if c is not None and c <= L and c not in self.Sset and c not in V1:
                        V1[c] = (op, ('r', hi), ('r', lo))
                if a == b:
                    if 1 not in self.Sset and 1 not in V1:
                        V1[1] = ('/', ('r', a), ('r', a))
        self.V1 = V1
        self.V1keys = None

    def leaf(self, v):
        """Plan for v if cost <= 1, else None."""
        if v in self.Sset:
            return ('r', v)
        return self.V1.get(v)

    def inverses(self, t, z):
        """All (u, plan_builder) with u op z = t or z op u = t."""
        L = self.L
        out = []
        u = t - z
        if u > 0:
            out.append((u, lambda U, Z: ('+', U, Z)))
        u = t + z
        if u <= L:
            out.append((u, lambda U, Z: ('-', U, Z)))
        if z > t:
            out.append((z - t, lambda U, Z: ('-', Z, U)))
        if t % z == 0:
            out.append((t // z, lambda U, Z: ('*', U, Z)))
        u = t * z
        if u <= L:
            out.append((u, lambda U, Z: ('/', U, Z)))
        if z % t == 0:
            out.append((z // t, lambda U, Z: ('/', Z, U)))
        return out

    def cost2(self, t):
        V1 = self.V1
        for z in self.S:
            for u, mk in self.inverses(t, z):
                p = V1.get(u)
                if p is not None:
                    return mk(p, ('r', z))
        # u op u
        if t % 2 == 0 and (t // 2) in V1:
            p = V1[t // 2]
            return ('+', p, p)
        r = math.isqrt(t)
        if r * r == t and r in V1:
            return ('*', V1[r], V1[r])
        return None

    def cost3(self, t):
        V1 = self.V1
        L = self.L
        # chain: (u op z1) op z2 with u in V1
        for z in self.S:
            for v, mk in self.inverses(t, z):
                if v in V1 or v in self.Sset:
                    continue
                p2 = self.cost2(v) if v <= L else None
                if p2 is not None:
                    return mk(p2, ('r', z))
        # u op w, u,w in V1
        for w, pw in V1.items():
            u = t - w
            if u > 0 and u in V1:
                return ('+', V1[u], pw)
            u = t + w
            if u <= L and u in V1:
                return ('-', V1[u], pw)
            if t % w == 0:
                u = t // w
                if u in V1:
                    return ('*', V1[u], pw)
            u = w - t
            if u > 0 and u in V1:
                return ('-', pw, V1[u])
        return None

    def best(self, t, maxc=3):
        p = self.leaf(t)
        if p is not None:
            return p
        if maxc >= 2:
            p = self.cost2(t)
            if p is not None:
                return p
        if maxc >= 3:
            return self.cost3(t)
        return None


def binary_plan(t, srch):
    """t from 1 by doubling (always works)."""
    one = ('r', 1) if 1 in srch.Sset else srch.V1.get(1)
    if one is None:
        a = srch.S[0]
        one = ('/', ('r', a), ('r', a))
    if t == 1:
        return one
    p = None
    for bit in bin(t)[2:]:
        if p is None:
            p = one
            continue
        p = ('+', p, p)
        if bit == '1':
            p = ('+', p, one)
    return p


def radix_plan(t, srch, depth=0):
    """Plan for t via t = b*q + r or b*q - r (b, r cheap), recursing on q.

    Always returns a plan when some register value exists (robust fallback)."""
    if t in srch.Sset:
        return ('r', t)
    p = srch.best(t, 3 if depth <= 1 or t < 4096 else 2)
    if p is not None:
        return p
    if depth > 80:
        return None
    L = srch.L
    V1 = srch.V1
    Sset = srch.Sset

    def cheap(v):
        if v == 0:
            return (None, 0)
        if v in Sset:
            return (('r', v), 0)
        pv = V1.get(v)
        if pv is not None:
            return (pv, 1)
        return None

    bases = [(v, ('r', v), 0) for v in srch.S if 2 <= v < t]
    big = sorted((v for v in V1 if 2 <= v < t), reverse=True)[:40]
    bases += [(v, V1[v], 1) for v in big]
    lt = math.log2(t)
    best = None
    for b, pb, cb in bases:
        rm = t % b
        # t = b*q + r, r = rm + k*b ; t = b*q - r, r = (b - rm) + k*b
        for k in range(0, 40):
            for r, sgn in ((rm + k * b, '+'), ((b - rm) % b + k * b, '-')):
                if sgn == '+' and r >= t:
                    continue
                c = cheap(r)
                if c is None:
                    continue
                q = (t - r) // b if sgn == '+' else (t + r) // b
                if q < 1 or b * q > L:
                    continue
                ops = (1 if q > 1 else 0) + (1 if r else 0) + c[1] + cb
                gain = lt - math.log2(q)
                sc = gain / max(ops, 1) - 1e-9 * k
                if best is None or sc > best[0]:
                    best = (sc, q, b, pb, c[0], sgn if r else None)
    if best is None:
        # generic: t = b*q + r with r built recursively, b largest base
        if not bases:
            return binary_plan(t, srch)
        b, pb, cb = max(bases, key=lambda x: (x[0] if x[2] == 0 else x[0] ** 0.5))
        q, r = divmod(t, b)
        pq = radix_plan(q, srch, depth + 1) if q > 1 else None
        if q > 1 and pq is None:
            return None
        prod = ('*', pq, pb) if q > 1 else pb
        if r == 0:
            return prod
        pr = radix_plan(r, srch, depth + 1)
        return None if pr is None else ('+', prod, pr)
    _, q, b, pb, pr, sgn = best
    if q > 1:
        pq = radix_plan(q, srch, depth + 1)
        if pq is None:
            return None
        prod = ('*', pq, pb)
    else:
        prod = pb
    if sgn is None:
        return prod
    return (sgn, prod, pr)


def solve(puzzle):
    m = Machine(puzzle)
    remaining = set(puzzle['targets']) - m.covered
    while remaining:
        srch = Searcher(m.regs, m.L)
        rem = sorted(remaining)
        choice = None
        for maxc in (1, 2):
            for t in rem:
                p = srch.leaf(t) if maxc == 1 else srch.cost2(t)
                if p is not None:
                    choice = p
                    break
            if choice:
                break
        if choice is None:
            for t in rem:
                p = srch.cost3(t)
                if p is not None:
                    choice = p
                    break
        if choice is None:
            # radix fallback on target with the cheapest plan (try a few)
            bestp = None
            for t in rem[:RADIX_TRY]:
                p = radix_plan(t, srch)
                if p is not None and (bestp is None or plan_cost(p) < plan_cost(bestp)):
                    bestp = p
            choice = bestp
        if choice is None:
            return None
        if choice[0] == 'r':
            # already in a register (should not happen)
            remaining -= m.covered
            continue
        m.emit(choice)
        remaining -= m.covered
    return m.prog
