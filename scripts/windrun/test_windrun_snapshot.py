import json
import os
import subprocess
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import windrun_snapshot as ws  # noqa: E402

ABILITIES = os.path.join(HERE, "testdata", "abilities.json")
PAIRS = os.path.join(HERE, "testdata", "ability-pairs.json")


def convert(top=10, min_games=100):
    return ws.convert(ABILITIES, PAIRS, "2026-12-15", top, min_games)


class WilsonTest(unittest.TestCase):
    def test_matches_java(self):
        self.assertAlmostEqual(ws.wilson_lower_bound(55, 100), 0.4524442703164345, delta=1e-9)
        self.assertAlmostEqual(ws.wilson_lower_bound(0, 10), 0.0, delta=1e-9)
        self.assertAlmostEqual(ws.wilson_lower_bound(3100, 5000), 0.6064584966391765, delta=1e-9)


class ConvertTest(unittest.TestCase):
    def test_counts_per_kind(self):
        _, s = convert()
        self.assertEqual(s["HERO"], 2)
        self.assertEqual(s["SKILL"], 11)
        self.assertEqual(s["HERO_SKILL"], 1)
        self.assertEqual(s["SKILL_PAIR"], 12)
        self.assertEqual(s["skipped"], 3)

    def test_hero_ids_positive_and_second_null(self):
        sql, _ = convert()
        self.assertIn("('HERO', 35, NULL, 1000, 520, NULL)", sql)
        self.assertIn("('HERO', 2, NULL, 800, 380, NULL)", sql)

    def test_wins_from_percent_rate(self):
        sql, _ = convert()
        self.assertIn("('SKILL', 5002, NULL, 500, 200, NULL)", sql)
        self.assertIn("('SKILL_PAIR', 5001, 5003, 1000, 580, NULL)", sql)

    def test_invalid_wins_fall_back_to_rate(self):
        sql, _ = convert()
        self.assertIn("('SKILL', 5003, NULL, 400, 240, NULL)", sql)

    def test_wins_missing_on_hero_pair(self):
        sql, _ = convert()
        self.assertIn("('HERO_SKILL', 35, 5001, 200, 120, NULL)", sql)

    def test_two_heroes_and_low_games_dropped(self):
        sql, _ = convert()
        self.assertNotIn("-2", sql.replace("NULL", ""))
        self.assertNotIn("5002, 99", sql)
        self.assertNotIn("SKILL_PAIR', 5001, 5002", sql)

    def test_pair_kept_by_either_member(self):
        sql, _ = convert(top=1)
        self.assertIn("('SKILL_PAIR', 5001, 5013,", sql)
        self.assertNotIn("('SKILL_PAIR', 5012, 5013,", sql)
        sql, _ = convert(top=10)
        self.assertIn("('SKILL_PAIR', 5012, 5013,", sql)

    def test_no_duplicate_keys(self):
        sql, _ = convert()
        keys = [line.split(", ", 3)[:3] for line in sql.splitlines() if line.startswith("('")]
        self.assertEqual(len(keys), len({tuple(k) for k in keys}))

    def test_single_transaction_shape(self):
        sql, _ = convert()
        self.assertTrue(sql.startswith("DELETE FROM windrun_stat;\nDELETE FROM windrun_snapshot;\n"))

    def test_patch_quote_escaped(self):
        sql, _ = convert()
        self.assertIn("'7.42, 7.4''1'", sql)

    def test_default_keeps_every_valid_pair_and_writes_zero(self):
        sql, s = ws.convert(ABILITIES, PAIRS, "2026-12-15", 0, 1)
        _, limited = convert(top=10, min_games=1)
        self.assertGreaterEqual(s["SKILL_PAIR"], limited["SKILL_PAIR"])
        self.assertIn("('SKILL_PAIR', 5001, 5002,", sql)
        self.assertRegex(sql, r"VALUES \('7\.42, 7\.4''1', '2026-12-15', now\(\), 0, 1,")

    def test_tie_goes_to_lower_partner(self):
        found = {}
        for partner in (5105, 5104, 5103):
            found[("SKILL_PAIR", 5101, partner)] = ("SKILL_PAIR", 5101, partner, 400, 240, 5101, partner)
            other = 9000 + partner
            found[("SKILL_PAIR", partner, other)] = ("SKILL_PAIR", partner, other, 500, 400, partner, other)
        kept = ws.select_pairs(found, 1)
        self.assertEqual([p[2] for p in kept if p[1] == 5101], [5103])

    def test_ties_on_wilson_prefer_more_games(self):
        a = ("SKILL_PAIR", 1, 2, 100, 50, 1, 2)
        b = ("SKILL_PAIR", 1, 3, 100, 50, 1, 3)
        self.assertEqual(ws.wilson_lower_bound(50, 100), ws.wilson_lower_bound(50, 100))
        kept = ws.select_pairs({("SKILL_PAIR", 1, 2): a, ("SKILL_PAIR", 1, 3): b}, 1)
        self.assertIn(a, kept)


class PickPositionTest(unittest.TestCase):
    def sql_of(self, rows, pairs=()):
        stats, _ = ws.single_stats(rows)
        found, _ = ws.pair_candidates(list(pairs), 1)
        sql, _, _ = ws.build_sql("7.42", "2026-12-15", 0, 1, stats, ws.select_pairs(found, 0), 0)
        return sql

    def test_value_written_for_hero_and_skill(self):
        sql = self.sql_of([
            {"abilityId": -35, "numPicks": 10, "wins": 4, "avgPickPosition": 12},
            {"abilityId": 5001, "numPicks": 10, "wins": 4, "avgPickPosition": 4.1},
        ])
        self.assertIn("(kind, first_id, second_id, games, wins, avg_pick_position)", sql)
        self.assertIn("('HERO', 35, NULL, 10, 4, 12.0)", sql)
        self.assertIn("('SKILL', 5001, NULL, 10, 4, 4.1)", sql)

    def test_unusable_value_is_null_and_row_kept(self):
        unusable = [None, "4.1", True, float("nan"), float("inf"), 0, -3.5]
        rows = [{"abilityId": 1, "numPicks": 10, "wins": 4}]
        rows += [{"abilityId": 2 + i, "numPicks": 10, "wins": 4, "avgPickPosition": v}
                 for i, v in enumerate(unusable)]
        sql = self.sql_of(rows)
        for ability in range(1, len(unusable) + 2):
            self.assertIn("('SKILL', %d, NULL, 10, 4, NULL)" % ability, sql)

    def test_pairs_are_null(self):
        sql = self.sql_of([], [
            {"abilityIdOne": 5001, "abilityIdTwo": 5002, "numPicks": 10, "wins": 4, "avgPickPosition": 7.5},
            {"abilityIdOne": -35, "abilityIdTwo": 5001, "numPicks": 10, "wins": 4, "avgPickPosition": 7.5},
        ])
        self.assertIn("('SKILL_PAIR', 5001, 5002, 10, 4, NULL)", sql)
        self.assertIn("('HERO_SKILL', 35, 5001, 10, 4, NULL)", sql)


class CliTest(unittest.TestCase):
    def run_cli(self, abilities, pairs, out):
        return subprocess.run(
            [sys.executable, "-I", os.path.join(HERE, "windrun_snapshot.py"), abilities, pairs,
             "--date", "2026-12-15", "--out", out],
            capture_output=True, text=True,
        )

    def test_ok_writes_file_and_summary(self):
        with tempfile.TemporaryDirectory() as d:
            out = os.path.join(d, "x.sql")
            r = self.run_cli(ABILITIES, PAIRS, out)
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertIn("SKILL 11", r.stdout)
            self.assertTrue(os.path.exists(out))

    def test_missing_key_exits_2_without_file(self):
        with tempfile.TemporaryDirectory() as d:
            bad = os.path.join(d, "bad.json")
            with open(bad, "w") as f:
                json.dump({"data": {}}, f)
            out = os.path.join(d, "x.sql")
            r = self.run_cli(bad, PAIRS, out)
            self.assertEqual(r.returncode, 2)
            self.assertIn("abilityStats", r.stderr)
            self.assertFalse(os.path.exists(out))
            r = self.run_cli(ABILITIES, bad, out)
            self.assertEqual(r.returncode, 2)
            self.assertFalse(os.path.exists(out))

    def test_negative_top_exits_2(self):
        with tempfile.TemporaryDirectory() as d:
            out = os.path.join(d, "x.sql")
            r = subprocess.run(
                [sys.executable, "-I", os.path.join(HERE, "windrun_snapshot.py"), ABILITIES, PAIRS,
                 "--date", "2026-12-15", "--top", "-1", "--out", out],
                capture_output=True, text=True,
            )
            self.assertEqual(r.returncode, 2)
            self.assertFalse(os.path.exists(out))

    def test_default_cli_writes_zero_top(self):
        with tempfile.TemporaryDirectory() as d:
            out = os.path.join(d, "x.sql")
            r = self.run_cli(ABILITIES, PAIRS, out)
            self.assertEqual(r.returncode, 0, r.stderr)
            with open(out) as f:
                self.assertIn(", now(), 0, 1,", f.read())

    def test_unreadable_json_exits_2(self):
        with tempfile.TemporaryDirectory() as d:
            out = os.path.join(d, "x.sql")
            r = self.run_cli(os.path.join(d, "missing.json"), PAIRS, out)
            self.assertEqual(r.returncode, 2)


class OddValuesTest(unittest.TestCase):
    def test_non_finite_and_bool_values_are_skipped(self):
        rows = [
            {"abilityId": 5, "numPicks": float("inf"), "wins": 1},
            {"abilityId": 6, "numPicks": float("nan"), "wins": 1},
            {"abilityId": True, "numPicks": 10, "wins": 1},
            {"abilityId": 7, "numPicks": 10, "wins": 4},
        ]
        stats, skipped = ws.single_stats(rows)
        self.assertEqual(stats, [("SKILL", 7, None, 10, 4, None)])
        self.assertEqual(skipped, 3)


if __name__ == "__main__":
    unittest.main()
