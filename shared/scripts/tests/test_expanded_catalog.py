import hashlib
import tempfile
from unittest.mock import patch
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import expanded_catalog as catalog


class ExpandedCatalogTests(unittest.TestCase):
    def setUp(self):
        self.game = dict(id=999999, name="Example", slug="example", game_type=0,
                         first_release_date=1, release_dates=[dict(platform=6, date=1)],
                         platforms=[dict(id=6)], multiplayer_modes=[dict(platform=6, onlinemax=2)],
                         game_modes=[dict(name="Multiplayer")])
        self.proof = dict(id=999999, title="Example", verified="2026-12-06",
                          sources={"6": "https://store.steampowered.com/app/123/"})

    def test_site_only_preserves_both_installed_resources(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            with patch.object(catalog, "IOS", root / "ios"), patch.object(catalog, "ANDROID", root / "android"):
                old = b'{"revision":2,"results":[{"igdbId":1}]}'
                new = b'{"revision":3,"results":[{"igdbId":1},{"igdbId":2}]}'
                for directory in (catalog.IOS, catalog.ANDROID):
                    catalog.write(directory / catalog.NAME, old)
                site = root / "web"
                argv = ["catalog", "--input", str(catalog.DATA / "availability.json"), "--site-web",
                        str(site), "--revision", "3", "--apply", "--site-only"]
                with patch.object(sys, "argv", argv), patch.object(catalog, "build", return_value=new):
                    catalog.main()
                self.assertEqual((site / "v1/catalog/igdb" / catalog.NAME).read_bytes(), new)
                for directory in (catalog.IOS, catalog.ANDROID):
                    self.assertEqual((directory / catalog.NAME).read_bytes(), old)

    def test_site_rejects_accidental_removal_and_stale_revision(self):
        with tempfile.TemporaryDirectory() as temp:
            site = Path(temp) / catalog.NAME
            catalog.write(site, b'{"revision":3,"results":[{"igdbId":1},{"igdbId":2}]}')
            incomplete = b'{"revision":4,"results":[{"igdbId":1}]}'
            with self.assertRaises(ValueError):
                catalog.validate_update(site, incomplete, set())
            catalog.validate_update(site, incomplete, {2})
            with self.assertRaises(ValueError):
                catalog.validate_update(site, b'{"revision":2,"results":[{"igdbId":1}]}', {2})

    def test_same_124_games_bundled(self):
        base = catalog.ANDROID / "catalog-base.json"
        self.assertEqual(base.read_bytes(), (catalog.IOS / "DebugCatalogBase.json").read_bytes())
        ids = sorted(g["id"] for g in catalog.read(base)["games"])
        self.assertEqual(len(set(ids)), 124)
        self.assertEqual(hashlib.sha256("\n".join(ids).encode()).hexdigest(), "0ecccabcd54e144679e5d6e6503fc270e6cee6cbb49a323087bd4ecdffc937c2")

    def test_same_offline_supplement_and_evidence(self):
        asset = catalog.ANDROID / catalog.NAME
        self.assertEqual(asset.read_bytes(), (catalog.IOS / catalog.NAME).read_bytes())
        self.assertLessEqual(asset.stat().st_size, 5 * 1024 * 1024)
        payload = catalog.read(asset)
        self.assertEqual(payload["schemaVersion"], 1)
        self.assertGreater(payload["revision"], 0)
        evidence = catalog.read(catalog.DATA / "availability.json")
        by_id = {e["id"]: e for e in evidence}
        reserved = catalog.read(catalog.DATA / "reserved.json")
        denied = set(reserved["reservedIds"]) | set(map(int, reserved["excludedIds"]))
        names = {catalog.key(g[k]) for g in catalog.read(catalog.ANDROID / "catalog-base.json")["games"]
                 for k in ("id", "name")}
        ids = [g["igdbId"] for g in payload["results"]]
        self.assertTrue(ids)
        # IDs da revisão 2, presentes antes da expansão remota.
        previous = [
            72, 124, 333, 527, 1369, 1381, 1879, 1881, 1907, 2165,
            2903, 3019, 3042, 3225, 3278, 5551, 5574, 5587, 5973, 6292,
            7046, 7291, 7504, 7878, 8255, 8372, 9527, 9667, 11064, 11247,
            13205, 14758, 17000, 18158, 18853, 19554, 21623, 23975, 25076, 27082,
            27789, 28512, 28552, 55044, 55189, 65503, 65832, 90099, 101006, 103020,
            103301, 103341, 103380, 104967, 105049, 107215, 107262, 110474, 110846, 113108,
            113598, 117199, 125166, 127346, 127918, 130475, 133307, 133604, 133748, 134584,
            136993, 138590, 138592, 141547, 143613, 144465, 152061, 174897, 185258, 200165,
            202956, 228535, 248643, 294041, 317407, 325591, 338067, 348330, 349524
        ]
        self.assertTrue(set(previous).issubset(ids))
        self.assertTrue(set(ids).issubset(by_id))
        self.assertEqual(len(by_id), len(evidence))
        self.assertTrue(denied.isdisjoint(ids))
        for game in payload["results"]:
            proof = by_id[game["igdbId"]]
            self.assertEqual(game["name"], proof["title"])
            aliases = {catalog.key(game[k]) for k in ("name", "slug")}
            self.assertTrue(aliases.isdisjoint(names))
            names.update(aliases)
            self.assertTrue(game["platforms"])
            self.assertEqual(game["platforms"], [catalog.PLATFORMS[i] for i in sorted(map(int, proof["sources"]))])
            self.assertTrue(game["isBaseGame"] and game["networkMultiplayer"])
            self.assertFalse({"profileID", "routes", "host", "port", "score"} & game.keys())
            signals = game["classification"]
            self.assertTrue(signals["onlineCoop"] is True or (signals["onlineMax"] or 0) >= 2)
            for artwork in game["artworkCandidates"]:
                self.assertEqual(artwork["source"], "igdb")
                self.assertRegex(artwork["url"], r"^https://images\.igdb\.com/igdb/image/upload/t_cover_big/[a-zA-Z0-9_-]+\.jpg$")

    def test_refuse_local_unscoped_wrong_platform_and_partial_evidence(self):
        for mode in [{}, {"platform": 6, "offlinemax": 4}, {"onlinemax": 8},
                     {"platform": 39, "onlinecoop": True}, {"platform": 6, "onlinemax": 1}]:
            with self.subTest(mode=mode), self.assertRaises(ValueError):
                catalog.translate(dict(self.game, multiplayer_modes=[mode]), {6}, 10)
        with self.assertRaises(ValueError):
            catalog.translate(self.game, {6, 39}, 10)

    def test_online_coop_is_sufficient_and_no_route_is_created(self):
        self.game["multiplayer_modes"] = [dict(platform=6, onlinecoop=True)]
        entry = catalog.translate(self.game, {6}, 10)
        self.assertEqual(entry["platforms"], ["pc (microsoft windows)"])
        self.assertTrue(entry["classification"]["onlineCoop"])
        self.assertNotIn("routes", entry)

    def test_refuse_offline_future_secondary_or_ambiguous_games(self):
        for change in [dict(game_status=5), dict(game_type=1), dict(parent_game=25),
                       dict(version_parent=20), dict(first_release_date=100),
                       dict(release_dates=[]), dict(genres=[dict(name="Card & Board Game")])]:
            with self.subTest(change=change), self.assertRaises(ValueError):
                catalog.translate(dict(self.game, **change), {6}, 10)

    def test_abort_invalid_batches_instead_of_truncating(self):
        for games, proofs in [([], [self.proof]), ([self.game], [self.proof] * 2),
                              ([dict(self.game, slug="fortnite")], [self.proof]),
                              ([dict(self.game, id=526)], [dict(self.proof, id=526)]), ([], [])]:
            with self.assertRaises(ValueError):
                catalog.build(games, proofs, 1, 10)
