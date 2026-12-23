# Windrun snapshot scripts

Convert a manual Windrun dump into SQL, then load it. Python 3, standard library only.

```
python3 -I scripts/windrun/windrun_snapshot.py <abilities.json> <ability-pairs.json> --date YYYY-MM-DD [--top 10] [--min-games 100] --out <file.sql>
scripts/windrun/load-snapshot.sh local|prod <file.sql>
```

`local` needs the `dbuff-postgres` container. `prod` needs `AWS_PROFILE=dbuff`, takes a backup first and loads in one transaction.

Never commit dump files or generated SQL. The steps of the monthly dump are in the container runbook `docs/windrun-snapshot-runbook.md`.
