# Santa 2026 (The Elf Calculator): IS&A final exam code

Code for my answer in the IS&A final exam thread (9 Dec 2026). Competition data and submission files are not included; put the competition's `puzzles.csv` and related files in `data/`.

## Files

| File | What it does |
|---|---|
| `src/common.py` | Loads puzzles and submissions, writes submissions, and `validate()`: an exact replay of every rule (positive subtraction, exact division, value limit, register indices, targets covered). |
| `src/export.py` | Converts the CSVs into the text format the Java solver reads. |
| `java/Elf.java` | Main greedy solver. Each round it searches exactly (up to 6 operations) for the cheapest way to make any remaining target from the current registers, with a mixed-radix fallback (`t = b*q +/- r`) for hard targets. Register eviction policy 4 (evict large, old values first) was the best on a practice benchmark. Seeded random tie-breaks. |
| `run_seeds.ps1` | Runs several seeds and merges each run. |
| `src/collect.py` | Validates solver output and keeps the shortest valid program per puzzle; writes `out/submission.csv`. |
| `src/eda.py` | EDA of the 1,000 puzzles: features, clusters, and R0 lengths. |
| `src/prune.py` | Tries deleting each instruction of a program and keeps the deletion if the program still validates. |
| `src/solver.py`, `src/run.py`, `src/bench.py` | Earlier Python version of the solver and the practice benchmark. |
| `src/atoms.py`, `src/stats.py`, `java/exp/Chain.java` | Experiments: hidden-multiplier probe, dataset statistics, backward chain search (no gain). |

## Usage

```
python src/export.py
cd java && javac -d build Elf.java
java -cp build Elf ../data/scored.txt ../out/run.txt 8 1      # env: ELF_SEED, ELF_EVICT=4, ELF_EW=0.1
python src/collect.py scored out/run.txt
```

## Agents

Written with an AI agent (Claude Opus 5.5 in Claude Code), directed by me. Public programs used for the final submission come from the notebooks "Santa likes Elfs" (CYPHERION, v66) and "Santa 2026 | Deep Rebuild Annealing" (goodpjw2008); they are credited in my exam post and not included here.
