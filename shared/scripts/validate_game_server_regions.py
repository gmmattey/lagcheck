#!/usr/bin/env python3
"""Valida shared/catalog/game-server-regions.json e confere as cópias byte-idênticas (Decisão 177).

Uso: python3 shared/scripts/validate_game_server_regions.py [--sync] [--site-dir DIR]
  --sync      copia a fonte única para Android (assets), iOS (Resources) e, se informado, o site.
  --site-dir  raiz de pages/lagcheck do site (opcional).
"""
import json, re, shutil, sys, filecmp
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "shared/catalog/game-server-regions.json"
COPIES = [
    ROOT / "apps/android/app/src/main/assets/game-server-regions.json",
    ROOT / "apps/ios/Sources/NolaggyInfrastructure/Resources/game-server-regions.json",
]
CATALOG_V3 = ROOT / "apps/worker/catalog/catalog-v3.candidate.json"
BASE = ROOT / "apps/android/app/src/main/assets/catalog-base.json"
EXPANDED = ROOT / "apps/android/app/src/main/assets/expanded-v1.json"


def fail(msg):
    print("ERRO:", msg)
    sys.exit(1)


def main():
    args = sys.argv[1:]
    site_dir = Path(args[args.index("--site-dir") + 1]) if "--site-dir" in args else None
    copies = list(COPIES) + ([site_dir / "src/data/game-server-regions.json"] if site_dir else [])
    if "--sync" in args:
        for c in copies:
            c.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(SRC, c)
    d = json.loads(SRC.read_text())
    homologated = {r["id"] for r in json.loads(CATALOG_V3.read_text())["regions"]}
    if set(d["regions"]) != homologated:
        fail("regions diferem dos 21 beacons homologados do catalog-v3")
    seen = set()
    for g in d["games"]:
        gid = g["gameId"]
        if gid in seen:
            fail(f"gameId duplicado: {gid}")
        seen.add(gid)
        if not g["regionIds"]:
            fail(f"{gid}: sem regiões (escopo vazio é erro de dado)")
        bad = [r for r in g["regionIds"] if r not in homologated]
        if bad:
            fail(f"{gid}: regiões não homologadas {bad}")
        if g["basis"] not in ("official", "publisher-group"):
            fail(f"{gid}: basis inválido")
        if g["basis"] == "official":
            if not (g.get("sourceUrl") or "").startswith("http") or not re.fullmatch(r"\d{4}-\d{2}-\d{2}", g.get("checkedOn") or ""):
                fail(f"{gid}: official exige sourceUrl e checkedOn")
        elif not g.get("groupLabel"):
            fail(f"{gid}: publisher-group exige groupLabel")
    for al, target in d["aliases"].items():
        if target not in seen:
            fail(f"alias {al} aponta para gameId inexistente {target}")
    need = {g["id"] for g in json.loads(CATALOG_V3.read_text())["games"]}
    need |= {g["id"] for g in json.loads(BASE.read_text())["games"]}
    need |= {f"igdb-{r['igdbId']}" for r in json.loads(EXPANDED.read_text())["results"]}
    missing = sorted(need - seen)
    if missing:
        fail(f"jogos sem entrada: {missing}")
    if not set(d["fallbackForUnlistedGames"]["macros"]) <= set(d["macros"]):
        fail("fallback com macro desconhecida")
    for c in copies:
        if not c.exists() or not filecmp.cmp(SRC, c, shallow=False):
            fail(f"cópia diferente ou ausente: {c} (rode com --sync)")
    print(f"OK: {len(seen)} jogos, {len(copies)} cópias idênticas")


main()
