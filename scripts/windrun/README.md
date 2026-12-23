# Windrun snapshot scripts

Convert a manual Windrun dump into SQL, then load it. Python 3, standard library only.

```
python3 -I scripts/windrun/windrun_snapshot.py <abilities.json> <ability-pairs.json> --date YYYY-MM-DD [--top 0] [--min-games 1] --out <file.sql>
scripts/windrun/load-snapshot.sh local|prod <file.sql>
```

`--top 0` (the default) keeps every valid pair and writes 0 as `top_pairs_per_skill`; `--top N` keeps each skill's best N partners. `--min-games` drops pairs with fewer games.

`local` needs the `dbuff-postgres` container. `prod` needs `AWS_PROFILE=dbuff`, takes a backup first and loads in one transaction.

Never commit dump files or generated SQL. The steps of the monthly dump are in the container runbook `docs/windrun-snapshot-runbook.md`.
