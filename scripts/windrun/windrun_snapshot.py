#!/usr/bin/env python3
"""Convert a Windrun dump (abilities + ability-pairs JSON) into one SQL file for the dbuff database."""
import argparse
import datetime
import json
import math
import os
import sys

Z = 1.96
BATCH = 500
PATCH_MAX = 64


class DumpError(Exception):
    pass


def wilson_lower_bound(wins, games):
    if games <= 0:
        return 0.0
    n = float(games)
    p = wins / n
    z2 = Z * Z
    centre = p + z2 / (2 * n)
    spread = Z * math.sqrt((p * (1 - p) + z2 / (4 * n)) / n)
    return max(0.0, (centre - spread) / (1 + z2 / n))


def load_json(path):
    try:
        with open(path, encoding="utf-8") as f:
            return json.load(f)
    except (OSError, ValueError) as e:
        raise DumpError("cannot read %s: %s" % (path, e))


def rows_of(doc, key, path):
    data = doc.get("data", doc) if isinstance(doc, dict) else None
    rows = data.get(key) if isinstance(data, dict) else None
    if not isinstance(rows, list):
        raise DumpError("%s has no data.%s list" % (path, key))
    return data, rows


def number(value):
    if isinstance(value, bool) or not isinstance(value, (int, float)) or not math.isfinite(value):
        return None
    return value


def games_and_wins(row):
    """Returns (games, wins) or None when the row must be skipped (design D2)."""
    games = number(row.get("numPicks"))
    if games is None or games <= 0:
        return None
    games = int(games)
    wins = number(row.get("wins"))
    if wins is not None and 0 <= wins <= games:
        return games, int(wins)
    rate = number(row.get("winrate"))
    if rate is None or rate < 0 or rate > 100:
        return None
    if rate > 1:
        rate = rate / 100.0
    return games, int(math.floor(rate * games + 0.5))


def pick_position(row):
    value = number(row.get("avgPickPosition"))
    return None if value is None or value <= 0 else float(value)


def patch_of(data):
    patches = data.get("patches")
    overall = patches.get("overall") if isinstance(patches, dict) else None
    if not isinstance(overall, list) or not overall:
        return "unknown"
    return ", ".join(str(p) for p in overall)[:PATCH_MAX]


def single_stats(rows):
    stats, seen, skipped = [], set(), 0
    for row in rows:
        ability = row.get("abilityId") if isinstance(row, dict) else None
        gw = games_and_wins(row) if isinstance(ability, int) and not isinstance(ability, bool) and ability != 0 else None
        if gw is None or ability in seen:
            skipped += 1
            continue
        seen.add(ability)
        kind, first = ("HERO", -ability) if ability < 0 else ("SKILL", ability)
        stats.append((kind, first, None, gw[0], gw[1], pick_position(row)))
    return stats, skipped


def pair_candidates(rows, min_games):
    """Valid pairs as {key: (kind, first, second, games, wins, one, two)}; also the skipped count."""
    found, skipped = {}, 0
    for row in rows:
        if not isinstance(row, dict):
            skipped += 1
            continue
        one, two = row.get("abilityIdOne"), row.get("abilityIdTwo")
        gw = games_and_wins(row)
        if (
            not isinstance(one, int)
            or not isinstance(two, int)
            or isinstance(one, bool)
            or isinstance(two, bool)
            or one == 0
            or two == 0
            or one == two
            or gw is None
            or (one < 0 and two < 0)
        ):
            skipped += 1
            continue
        if gw[0] < min_games:
            continue
        if one < 0 or two < 0:
            hero, skill = (-one, two) if one < 0 else (-two, one)
            kind, first, second = "HERO_SKILL", hero, skill
        else:
            kind, first, second = "SKILL_PAIR", min(one, two), max(one, two)
        key = (kind, first, second)
        if key in found:
            skipped += 1
            continue
        found[key] = (kind, first, second, gw[0], gw[1], one, two)
    return found, skipped


def select_pairs(found, top):
    by_member = {}
    for pair in found.values():
        by_member.setdefault(pair[5], []).append(pair)
        by_member.setdefault(pair[6], []).append(pair)
    if top == 0:
        return sorted(found.values(), key=lambda p: (p[0], p[1], p[2]))
    kept = {}
    for member, pairs in by_member.items():
        partner = (lambda p, m=member: p[6] if p[5] == m else p[5])
        pairs.sort(key=lambda p: (-wilson_lower_bound(p[4], p[3]), -p[3], partner(p)))
        for pair in pairs[:top]:
            kept[(pair[0], pair[1], pair[2])] = pair
    return sorted(kept.values(), key=lambda p: (p[0], p[1], p[2]))


def quote(text):
    return "'" + text.replace("'", "''") + "'"


def nullable(value):
    return "NULL" if value is None else str(value)


def build_sql(patch, date, top, min_games, stats, pairs, skipped):
    heroes = sum(1 for s in stats if s[0] == "HERO")
    skills = len(stats) - heroes
    rows = list(stats) + [p[:5] + (None,) for p in pairs]
    out = ["DELETE FROM windrun_stat;", "DELETE FROM windrun_snapshot;"]
    out.append(
        "INSERT INTO windrun_snapshot (patch, snapshot_date, imported_at, top_pairs_per_skill, "
        "min_pair_games, skill_rows, hero_rows, pair_rows, skipped_rows) VALUES "
        "(%s, %s, now(), %d, %d, %d, %d, %d, %d);"
        % (quote(patch), quote(date), top, min_games, skills, heroes, len(pairs), skipped)
    )
    for i in range(0, len(rows), BATCH):
        values = ",\n".join(
            "(%s, %d, %s, %d, %d, %s)" % (quote(k), f, nullable(s), g, w, nullable(a))
            for k, f, s, g, w, a in rows[i : i + BATCH]
        )
        out.append(
            "INSERT INTO windrun_stat (kind, first_id, second_id, games, wins, avg_pick_position) "
            "VALUES\n%s;" % values
        )
    return "\n".join(out) + "\n", skills, heroes


def convert(abilities_path, pairs_path, date, top, min_games):
    datetime.date.fromisoformat(date)
    data, ability_rows = rows_of(load_json(abilities_path), "abilityStats", abilities_path)
    _, pair_rows = rows_of(load_json(pairs_path), "abilityPairs", pairs_path)
    stats, skipped = single_stats(ability_rows)
    if not any(s[0] == "SKILL" for s in stats):
        raise DumpError("%s holds no usable skill rows" % abilities_path)
    found, pair_skipped = pair_candidates(pair_rows, min_games)
    pairs = select_pairs(found, top)
    patch = patch_of(data)
    sql, skills, heroes = build_sql(patch, date, top, min_games, stats, pairs, skipped + pair_skipped)
    summary = {
        "patch": patch,
        "date": date,
        "SKILL": skills,
        "HERO": heroes,
        "HERO_SKILL": sum(1 for p in pairs if p[0] == "HERO_SKILL"),
        "SKILL_PAIR": sum(1 for p in pairs if p[0] == "SKILL_PAIR"),
        "skipped": skipped + pair_skipped,
    }
    return sql, summary


def parse_args(argv):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("abilities")
    parser.add_argument("pairs")
    parser.add_argument("--date", required=True, help="YYYY-MM-DD of the dump")
    parser.add_argument("--top", type=int, default=0, help="partners kept per skill; 0 keeps every pair")
    parser.add_argument("--min-games", type=int, default=1)
    parser.add_argument("--out", required=True)
    return parser.parse_args(argv)


def main(argv=None):
    args = parse_args(sys.argv[1:] if argv is None else argv)
    try:
        if args.top < 0 or args.min_games < 1:
            raise DumpError("--top must be 0 or more and --min-games at least 1")
        sql, summary = convert(args.abilities, args.pairs, args.date, args.top, args.min_games)
        tmp = args.out + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            f.write(sql)
        os.replace(tmp, args.out)
    except (DumpError, ValueError, OSError) as e:
        print("error: %s" % e, file=sys.stderr)
        return 2
    print(
        "patch %(patch)s, dump %(date)s: SKILL %(SKILL)d, HERO %(HERO)d, "
        "HERO_SKILL %(HERO_SKILL)d, SKILL_PAIR %(SKILL_PAIR)d, skipped %(skipped)d" % summary
    )
    print("wrote %s" % args.out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
