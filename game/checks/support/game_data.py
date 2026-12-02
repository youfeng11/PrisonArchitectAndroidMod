"""Read sprite banks and top-level definitions from OBB and mod ZIP fixtures."""

import re
from zipfile import ZipFile


SPRITE = re.compile(
    r'BEGIN "\[i (\d+)\]"\s+Name ("[^"]+"|\S+)\s+x (\d+)\s+y (\d+)\s+w (\d+)\s+h (\d+)'
    r'\s+RotateType (\d+)(?:\s+TopAligned (true|false))?'
)


def sprites(obb):
    with ZipFile(obb) as archive:
        bank = archive.read("data/objects.spritebank").decode().split("BEGIN Markers", 1)[0]
        records = [
            (int(index), name.strip('"'), (*map(int, (x, y, w, h, rotation)), aligned == "true"))
            for index, name, x, y, w, h, rotation, aligned in SPRITE.findall(bank)
        ]
        materials = archive.read("data/materials.txt").decode()
        objects = {}
        for block in re.findall(r"(?ms)^BEGIN (?:Object|Equipment)[ \t]*\r?\n.*?^END\b", materials):
            fields = dict(re.findall(r"(?m)^\s*(Name|Sprite|SpriteVariants)\s+(\S+)", block))
            if fields.get("Sprite", "").startswith("PAToolsMod_"):
                objects[fields["Name"]] = (fields["Sprite"], int(fields.get("SpriteVariants", 1)))
        return records, objects


def definitions(archive, name):
    kind = None
    depth = 0
    with ZipFile(archive) as zip_file:
        lines = zip_file.read(next(p for p in zip_file.namelist() if p.endswith(name))).decode().splitlines()
    for line in lines:
        fields = line.split(None, 1)
        if fields and fields[0] == "BEGIN":
            if not depth:
                kind, entries = fields[1].strip(), {}
            depth += 1
        elif fields and fields[0] == "END":
            depth -= 1
            if not depth:
                yield kind, entries
        elif depth == 1 and len(fields) == 2:
            entries[fields[0]] = fields[1].strip()
