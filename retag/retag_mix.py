#!/usr/bin/env python3
"""
Retaguea todos los archivos de una carpeta (p. ej. MIX) para que Navidrome
los agrupe como UN solo album.

Que cambia en cada archivo:
  - Album            -> "Mix"              (--album)
  - Album artist     -> "Various Artists"  (--album-artist)
  - Compilation      -> 1
  - Track / Disc     -> numerados segun el orden del nombre de archivo (--no-renumber para no tocarlos)
  - Borra los IDs de album de MusicBrainz y "albumversion" (Navidrome los usa para separar albums)
  - Mueve la fecha de lanzamiento (TDRL / (c)day / YEAR) a "original year":
    Navidrome 0.64 usa la fecha de lanzamiento para el ID del album y separaria el Mix por anio.
No toca titulo, artista, genero, portada ni el audio.

Uso:
  python3 retag_mix.py /ruta/a/musica/MIX              # simulacion: solo muestra que cambiaria
  python3 retag_mix.py /ruta/a/musica/MIX --apply      # aplica y guarda un respaldo JSON
  python3 retag_mix.py --restore mix_backup_XXXX.json  # deshace usando el respaldo

Requiere mutagen:  pip3 install mutagen   (o: sudo apt install python3-mutagen)
"""
import argparse
import datetime as dt
import json
import os
import sys

try:
    import mutagen
    from mutagen.id3 import ID3, ID3NoHeaderError, Frames, TXXX
    from mutagen.mp4 import MP4, MP4FreeForm
except ImportError:
    sys.exit("Falta mutagen. Instala con: pip3 install mutagen  (o sudo apt install python3-mutagen)")

AUDIO_EXT = {".mp3", ".m4a", ".mp4", ".m4b", ".aac", ".flac", ".ogg", ".oga", ".opus"}

# Descripciones TXXX / nombres Vorbis que separan albums en Navidrome
ID3_TXXX_REMOVE = {
    "musicbrainz album id", "musicbrainz album artist id", "musicbrainz release group id",
    "albumversion", "musicbrainz album comment", "releasedate",
}
VORBIS_REMOVE = {
    "MUSICBRAINZ_ALBUMID", "MUSICBRAINZ_ALBUMARTISTID", "MUSICBRAINZ_RELEASEGROUPID",
    "ALBUMVERSION", "MUSICBRAINZ_ALBUMCOMMENT", "RELEASEDATE",
}
MP4_FF = "----:com.apple.iTunes:"
MP4_REMOVE = {
    MP4_FF + "MusicBrainz Album Id", MP4_FF + "MusicBrainz Album Artist Id",
    MP4_FF + "MusicBrainz Release Group Id", MP4_FF + "ALBUMVERSION",
    MP4_FF + "MusicBrainz Album Comment", MP4_FF + "RELEASEDATE",
}
MP4_ORIG_YEAR = MP4_FF + "originalyear"


def list_audio(folder):
    files = []
    for root, _dirs, names in os.walk(folder):
        for n in names:
            if os.path.splitext(n)[1].lower() in AUDIO_EXT:
                files.append(os.path.join(root, n))
    # orden natural por ruta relativa (igual que se ve en el explorador)
    return sorted(files, key=lambda p: os.path.relpath(p, folder).lower())


# ---------------------------------------------------------------- ID3 (MP3)
def id3_get(tags, key):
    return [str(t) for t in tags[key].text] if key in tags else None


def id3_set(tags, key, value):
    """value: lista de strings, o None para borrar."""
    tags.delall(key)
    if value is None:
        return
    if key.startswith("TXXX:"):
        tags.add(TXXX(encoding=3, desc=key[5:], text=value))
    else:
        tags.add(Frames[key](encoding=3, text=value))


def plan_id3(path, album, album_artist, track, total):
    try:
        tags = ID3(path)
    except ID3NoHeaderError:
        tags = ID3()
    changes = {}  # key -> (old, new)

    def want(key, new):
        old = id3_get(tags, key)
        if old != new:
            changes[key] = (old, new)

    want("TALB", [album])
    want("TPE2", [album_artist])
    want("TCMP", ["1"])
    if track:
        want("TRCK", [f"{track}/{total}"])
        want("TPOS", ["1/1"])
    for key in list(tags.keys()):
        if key.startswith("TXXX:") and key[5:].lower() in ID3_TXXX_REMOVE:
            changes[key] = (id3_get(tags, key), None)
    rel = id3_get(tags, "TDRL")
    if rel:
        changes["TDRL"] = (rel, None)
        if "TDOR" not in tags:
            changes["TDOR"] = (None, rel)
    return tags, changes


def apply_id3(path, tags, changes):
    for key, (_old, new) in changes.items():
        id3_set(tags, key, new)
    tags.save(path, v2_version=4)


# ---------------------------------------------------------------- MP4 (M4A)
def mp4_get(tags, key):
    if tags is None or key not in tags:
        return None
    v = tags[key]
    if key == "cpil":
        return bool(v)
    if key in ("trkn", "disk"):
        return [list(x) for x in v]
    if key.startswith(MP4_FF):
        return [bytes(x).decode("utf-8", "replace") for x in v]
    return [str(x) for x in v]


def mp4_set(tags, key, value):
    if value is None:
        tags.pop(key, None)
    elif key == "cpil":
        tags[key] = bool(value)
    elif key in ("trkn", "disk"):
        tags[key] = [tuple(x) for x in value]
    elif key.startswith(MP4_FF):
        tags[key] = [MP4FreeForm(x.encode("utf-8")) for x in value]
    else:
        tags[key] = value


def plan_mp4(path, album, album_artist, track, total):
    f = MP4(path)
    if f.tags is None:
        f.add_tags()
    tags = f.tags
    changes = {}

    def want(key, new):
        old = mp4_get(tags, key)
        if old != new:
            changes[key] = (old, new)

    want("\xa9alb", [album])
    want("aART", [album_artist])
    want("cpil", True)
    if track:
        want("trkn", [[track, total]])
        want("disk", [[1, 1]])
    for key in list(tags.keys()):
        if key.lower() in {k.lower() for k in MP4_REMOVE}:
            changes[key] = (mp4_get(tags, key), None)
    day = mp4_get(tags, "\xa9day")
    if day:
        # (c)day es "releasedate" para Navidrome: lo pasamos a originalyear para conservar el anio
        changes["\xa9day"] = (day, None)
        if not any(k.lower() == MP4_ORIG_YEAR.lower() for k in tags.keys()):
            changes[MP4_ORIG_YEAR] = (None, [day[0][:4]])
    return f, changes


def apply_mp4(path, f, changes):
    for key, (_old, new) in changes.items():
        mp4_set(f.tags, key, new)
    f.save()


# ---------------------------------------------------------------- Vorbis (FLAC/OGG/OPUS)
def plan_vorbis(path, album, album_artist, track, total):
    f = mutagen.File(path)
    if f is None:
        raise ValueError("formato no reconocido")
    if f.tags is None:
        f.add_tags()
    tags = f.tags
    changes = {}

    def get(key):
        return list(tags[key]) if key in tags else None

    def want(key, new):
        old = get(key)
        if old != new:
            changes[key] = (old, new)

    want("ALBUM", [album])
    want("ALBUMARTIST", [album_artist])
    want("COMPILATION", ["1"])
    if track:
        want("TRACKNUMBER", [str(track)])
        want("TRACKTOTAL", [str(total)])
        want("DISCNUMBER", ["1"])
        want("DISCTOTAL", ["1"])
    for key in list(tags.keys()):
        if key.upper() in VORBIS_REMOVE:
            changes[key.upper()] = (get(key), None)
    year = get("YEAR")  # YEAR es alias de releasedate; DATE (recordingdate) se deja
    if year:
        changes["YEAR"] = (year, None)
        if "ORIGINALYEAR" not in tags and "ORIGINALDATE" not in tags:
            changes["ORIGINALYEAR"] = (None, year)
    return f, changes


def apply_vorbis(path, f, changes):
    for key, (_old, new) in changes.items():
        if new is None:
            if key in f.tags:
                del f.tags[key]
        else:
            f.tags[key] = new
    f.save()


def kind_of(path):
    ext = os.path.splitext(path)[1].lower()
    if ext == ".mp3":
        return "id3"
    if ext in (".m4a", ".mp4", ".m4b", ".aac"):
        return "mp4"
    return "vorbis"


PLAN = {"id3": plan_id3, "mp4": plan_mp4, "vorbis": plan_vorbis}
APPLY = {"id3": apply_id3, "mp4": apply_mp4, "vorbis": apply_vorbis}


def fmt(v):
    if v is None:
        return "(vacio)"
    if isinstance(v, list) and len(v) == 1:
        return repr(v[0])
    return repr(v)


def run(folder, album, album_artist, renumber, apply):
    folder = os.path.abspath(folder)
    if not os.path.isdir(folder):
        sys.exit(f"No existe la carpeta: {folder}")
    files = list_audio(folder)
    if not files:
        sys.exit("No encontre archivos de audio.")
    total = len(files)
    backup = {"folder": folder, "created": dt.datetime.now().isoformat(), "files": []}
    errors = changed = 0
    for i, path in enumerate(files, 1):
        rel = os.path.relpath(path, folder)
        kind = kind_of(path)
        try:
            obj, changes = PLAN[kind](path, album, album_artist, i if renumber else None, total)
        except Exception as e:  # archivo corrupto, permisos, etc.
            errors += 1
            print(f"[ERROR] {rel}: {e}")
            continue
        if not changes:
            print(f"[ok]    {rel}: sin cambios")
            continue
        changed += 1
        print(f"[{'cambio' if apply else 'simula'}] {rel}")
        for key, (old, new) in changes.items():
            print(f"          {key!s:<40} {fmt(old)} -> {fmt(new)}")
        if apply:
            try:
                APPLY[kind](path, obj, changes)
                backup["files"].append({
                    "path": path, "kind": kind,
                    "old": {k: o for k, (o, _n) in changes.items()},
                })
            except Exception as e:
                errors += 1
                print(f"[ERROR] al guardar {rel}: {e}")

    print(f"\n{total} archivos, {changed} con cambios, {errors} errores.")
    if apply and backup["files"]:
        name = f"mix_backup_{dt.datetime.now():%Y%m%d-%H%M%S}.json"
        with open(name, "w", encoding="utf-8") as fh:
            json.dump(backup, fh, ensure_ascii=False, indent=1)
        print(f"Respaldo guardado en {os.path.abspath(name)}  (deshacer: --restore {name})")
        print("Ahora lanza un escaneo completo en Navidrome (Ajustes > 'Escaneo completo').")
    elif not apply:
        print("Fue una SIMULACION. Para aplicar, agrega --apply")
    return errors


def restore(backup_file):
    with open(backup_file, encoding="utf-8") as fh:
        data = json.load(fh)
    errors = 0
    for entry in data["files"]:
        path, kind, old = entry["path"], entry["kind"], entry["old"]
        try:
            if kind == "id3":
                try:
                    tags = ID3(path)
                except ID3NoHeaderError:
                    tags = ID3()
                for k, v in old.items():
                    id3_set(tags, k, v)
                tags.save(path, v2_version=4)
            elif kind == "mp4":
                f = MP4(path)
                for k, v in old.items():
                    mp4_set(f.tags, k, v)
                f.save()
            else:
                f = mutagen.File(path)
                for k, v in old.items():
                    if v is None:
                        if k in f.tags:
                            del f.tags[k]
                    else:
                        f.tags[k] = v
                f.save()
            print(f"[restaurado] {path}")
        except Exception as e:
            errors += 1
            print(f"[ERROR] {path}: {e}")
    print(f"\n{len(data['files'])} archivos restaurados, {errors} errores.")
    return errors


def main():
    ap = argparse.ArgumentParser(description="Agrupa una carpeta (MIX) como un solo album para Navidrome.")
    ap.add_argument("folder", nargs="?", help="carpeta MIX")
    ap.add_argument("--album", default="Mix")
    ap.add_argument("--album-artist", default="Various Artists")
    ap.add_argument("--no-renumber", action="store_true", help="no cambiar numeros de pista/disco")
    ap.add_argument("--apply", action="store_true", help="escribir los cambios (sin esto es simulacion)")
    ap.add_argument("--restore", metavar="BACKUP.json", help="deshacer cambios usando un respaldo")
    a = ap.parse_args()
    if a.restore:
        sys.exit(1 if restore(a.restore) else 0)
    if not a.folder:
        ap.error("indica la carpeta MIX")
    sys.exit(1 if run(a.folder, a.album, a.album_artist, not a.no_renumber, a.apply) else 0)


if __name__ == "__main__":
    main()
