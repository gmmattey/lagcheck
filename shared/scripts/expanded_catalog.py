"""Gera o suplemento da Decisão 171. Sem escrita em produção ou no motor."""
import argparse
import datetime as dt
import json
import os
from pathlib import Path
import re
import tempfile
import time
import unicodedata
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / "shared/catalog"
IOS = ROOT / "apps/ios/Sources/NolaggyInfrastructure/Resources"
ANDROID = ROOT / "apps/android/app/src/main/assets"
NAME = "expanded-v1.json"
PLATFORMS = {6: "pc (microsoft windows)", 34: "android", 39: "ios",
             48: "playstation 4", 167: "playstation 5", 49: "xbox one",
             169: "xbox series x|s", 130: "nintendo switch", 508: "nintendo switch 2"}
FIELDS = {"genres": "genres", "themes": "themes", "keywords": "keywords",
          "gameModes": "game_modes", "playerPerspectives": "player_perspectives",
          "franchises": "franchises"}
QUERY = ("id,name,slug,game_type,game_status,parent_game,version_parent,first_release_date,"
         "release_dates.date,release_dates.platform,platforms.name,cover.image_id,franchise.name,"
         "multiplayer_modes.platform,multiplayer_modes.onlinecoop,multiplayer_modes.onlinemax,"
         + ",".join(k + ".name" for k in FIELDS.values()))
ONLINE = "(multiplayer_modes.onlinemax >= 2 | multiplayer_modes.onlinecoop = true)"


def key(value):
    return "".join(c for c in unicodedata.normalize("NFKD", value.casefold()) if c.isalnum())


def read(path):
    return json.loads(path.read_bytes())


def retrieve(ids):
    """Consulta por ID para atualizar um lote ou pagina todos os candidatos para triagem."""
    credentials = urlencode(dict(client_id=os.environ["IGDB_CLIENT_ID"],
                                 client_secret=os.environ["IGDB_CLIENT_SECRET"],
                                 grant_type="client_credentials")).encode()
    with urlopen("https://id.twitch.tv/oauth2/token", credentials, timeout=25) as response:
        token = json.load(response)["access_token"]
    headers = {"Client-ID": os.environ["IGDB_CLIENT_ID"], "Authorization": "Bearer " + token,
               "Content-Type": "text/plain"}
    start = 0
    while True:
        page = ids[start:start + 150] if ids else []
        predicate = ("id = (" + ",".join(map(str, page)) + ")" if page else
                     f"game_type = 0 & {ONLINE} & id > {start}")
        query = f"fields {QUERY}; where {predicate}; sort id asc; limit 500;"
        time.sleep(0.5)
        request = Request("https://api.igdb.com/v4/games", query.encode(), headers)
        with urlopen(request, timeout=45) as response:
            rows = json.load(response)
        if not isinstance(rows, list):
            raise ValueError("Resposta inválida do IGDB")
        yield from rows
        if ids:
            start += len(page)
            if start == len(ids):
                return
        else:
            if len(rows) < 500:
                return
            if rows[-1]["id"] <= start:
                raise ValueError("Paginação sem avanço")
            start = rows[-1]["id"]


def translate(game, permitted, now):
    if (game.get("game_type") != 0 or game.get("parent_game") or game.get("version_parent")
            or game.get("game_status") not in (None, 0)
            or not 0 < game.get("first_release_date", 0) <= now):
        raise ValueError("Jogo secundário, indisponível ou ainda não lançado")
    released = {r.get("platform") for r in game.get("release_dates", []) if 0 < r.get("date", 0) <= now}
    available = {p["id"] for p in game.get("platforms", [])}
    modes = [m for m in game.get("multiplayer_modes", [])
             if m.get("platform") in permitted & released & available & PLATFORMS.keys()
             and (m.get("onlinecoop") is True or (type(m.get("onlinemax")) is int and m["onlinemax"] >= 2))]
    platforms = {m["platform"] for m in modes}
    if not platforms or platforms != permitted:
        raise ValueError("Falta comprovação online na plataforma")
    signals = {dst: sorted({v["name"].strip().lower() for v in game.get(src, []) if v.get("name")})
               for dst, src in FIELDS.items()}
    if game.get("franchise", {}).get("name"):
        signals["franchises"] = sorted(set(signals["franchises"]) | {game["franchise"]["name"].lower()})
    if ({"turn-based strategy (tbs)", "card & board game"} & set(signals["genres"])
            or any("asynchronous" in k or "turn-based" in k for k in signals["keywords"])):
        raise ValueError("Revisar relevância da latência")
    signals["onlineCoop"] = any(m.get("onlinecoop") is True for m in modes)
    signals["onlineMax"] = max((m.get("onlinemax") or 0 for m in modes), default=0) or None
    cover = game.get("cover", {}).get("image_id", "")
    artwork = []
    if re.fullmatch(r"[a-zA-Z0-9_-]+", cover):
        artwork.append(dict(source="igdb", url=f"https://images.igdb.com/igdb/image/upload/t_cover_big/{cover}.jpg"))
    return dict(igdbId=game["id"], slug=game["slug"], name=game["name"], category="Online",
                isBaseGame=True, networkMultiplayer=True, allowlisted=False,
                platforms=[PLATFORMS[i] for i in sorted(platforms)], artworkCandidates=artwork,
                classification=signals)


def build(rows, evidence, revision, now):
    base = read(ANDROID / "catalog-base.json")
    if base != read(IOS / "DebugCatalogBase.json") or len(base["games"]) < 124:
        raise ValueError("Verifique o catálogo principal nas duas plataformas")
    reserved = read(DATA / "reserved.json")
    ids = set(reserved["reservedIds"]) | set(map(int, reserved["excludedIds"]))
    names = {key(g[k]) for g in base["games"] for k in ("name", "id")}
    by_id = {g["id"]: g for g in rows}
    entries = []
    for proof in sorted(evidence, key=lambda x: x["id"]):
        i = proof["id"]
        game = by_id.get(i)
        if type(i) is not int or i <= 0 or not game or i in ids or game["name"] != proof["title"]:
            raise ValueError(f"ID reservado, duplicado, ausente ou renomeado: {i}")
        aliases = {key(game[k]) for k in ("name", "slug")}
        if "" in aliases or aliases & names:
            raise ValueError(f"Sobreposição de nome ou edição: {i}")
        ids.add(i)
        names.update(aliases)
        dt.date.fromisoformat(proof["verified"])
        if any(urlsplit(url).scheme != "https" or not urlsplit(url).hostname for url in proof["sources"].values()):
            raise ValueError(f"Fonte inválida para {i}")
        try:
            entries.append(translate(game, set(map(int, proof["sources"])), now))
        except ValueError as error:
            raise ValueError(f"{i}: {error}") from error
    if not entries or revision < 1:
        raise ValueError("Lote vazio ou revisão inválida")
    data = (json.dumps(dict(schemaVersion=1, revision=revision, results=entries),
                       ensure_ascii=False, separators=(",", ":")) + "\n").encode()
    if len(data) > 5 * 1024 * 1024:
        raise ValueError("Excedeu o limite móvel")
    return data


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as f:
        f.write(data)
    os.chmod(f.name, 0o644)
    os.replace(f.name, path)


def validate_update(path, data, excluded):
    if not path.exists() or path.read_bytes() == data:
        return
    old, new = read(path), json.loads(data)
    if old["revision"] >= new["revision"]:
        raise ValueError(f"Incremente a revisão antes de substituir {path}")
    previous = {g["igdbId"] for g in old["results"]}
    current = {g["igdbId"] for g in new["results"]}
    lost = previous - current - excluded
    if lost:
        raise ValueError(f"Revisão incompleta. Confira os IDs ausentes: {sorted(lost)}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, help="Snapshot local do IGDB em JSON")
    parser.add_argument("--discover", type=Path, help="Exporta a triagem fora dos apps")
    parser.add_argument("--revision", type=int)
    parser.add_argument("--site-web", type=Path, help="Diretório web do site Lagcheck")
    parser.add_argument("--site-only", action="store_true", help="Atualiza só o arquivo do site, sem modificar os apps")
    parser.add_argument("--apply", action="store_true", help="Grava os recursos validados")
    args = parser.parse_args()
    if args.site_only and not args.site_web:
        parser.error("--site-only requer --site-web")
    proof = read(DATA / "availability.json")
    now = int(time.time())
    rows = read(args.input) if args.input else list(retrieve([] if args.discover else [v["id"] for v in proof]))
    if args.discover:
        if args.apply or args.site_web:
            parser.error("Triagem não pode atualizar recursos")
        write(args.discover, json.dumps(rows, ensure_ascii=False).encode())
        print(len(rows), "registros para triagem")
        return
    if not args.revision:
        parser.error("Informe --revision")
    data = build(rows, proof, args.revision, now)
    bundles = [IOS / NAME, ANDROID / NAME]
    paths = [] if args.site_only else bundles.copy()
    if args.site_web:
        paths.append(args.site_web / "v1/catalog/igdb" / NAME)
    excluded = set(map(int, read(DATA / "reserved.json")["excludedIds"]))
    for path in set(paths + bundles):
        validate_update(path, data, excluded)
    if args.apply:
        for path in paths:
            write(path, data)
    print(len(proof), "jogos,", len(data), "bytes,", "gravado" if args.apply else "simulação")


if __name__ == "__main__":
    main()
