#!/usr/bin/env python3
"""Build a verified TerraMine V2 R9 resource pack from the checked-in base ZIP."""
from __future__ import annotations
import json
import struct
import zlib
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "TerraMine-ResourcePack.zip"
OUTPUT = ROOT / "dist" / "TerraMine-ResourcePack-R9.zip"

def chunk(kind: bytes, payload: bytes) -> bytes:
    body = kind + payload
    return struct.pack(">I", len(payload)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

def make_unknown_icon() -> bytes:
    width = height = 64
    row_size = 1 + width * 4
    pixels = bytearray()
    transparent = (0, 0, 0, 0)
    gold = (221, 179, 83, 255)
    bright = (250, 225, 157, 255)
    dark = (23, 31, 42, 255)
    teal = (26, 85, 91, 255)
    deep = (10, 16, 24, 255)
    for y in range(height):
        pixels.append(0)
        for x in range(width):
            colour = transparent
            if 6 <= x <= 57 and 6 <= y <= 57:
                colour = gold
            if 10 <= x <= 53 and 10 <= y <= 53:
                colour = dark
            if 14 <= x <= 49 and 14 <= y <= 49:
                colour = teal
            if 16 <= x <= 47 and 16 <= y <= 47:
                colour = deep
            pixels.extend(colour)
    question = (
        "00111100", "01100110", "00000110", "00001100",
        "00011000", "00011000", "00000000", "00011000",
    )
    for gy, line in enumerate(question):
        for gx, cell in enumerate(line):
            if cell != "1":
                continue
            for dy in range(5):
                for dx in range(5):
                    x, y = 12 + gx * 5 + dx, 12 + gy * 5 + dy
                    offset = y * row_size + 1 + x * 4
                    colour = bright if gy == 0 or gx == 1 else gold
                    pixels[offset:offset + 4] = bytes(colour)
    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", ihdr)
            + chunk(b"IDAT", zlib.compress(bytes(pixels), level=9))
            + chunk(b"IEND", b""))

def item_model(base_item: str, cmd: int, target: str) -> bytes:
    return (json.dumps({
        "parent": "minecraft:item/handheld",
        "textures": {"layer0": base_item},
        "overrides": [{"predicate": {"custom_model_data": cmd}, "model": target}],
    }, ensure_ascii=False, indent=2) + "\n").encode("utf-8")

def generated_model(texture: str) -> bytes:
    return (json.dumps({
        "parent": "minecraft:item/generated",
        "textures": {"layer0": texture},
    }, ensure_ascii=False, indent=2) + "\n").encode("utf-8")


def vanilla_handheld_model(item: str) -> bytes:
    """Explicitly restore the standard Minecraft handheld model, with no CMD overrides."""
    return (json.dumps({
        "parent": "minecraft:item/handheld",
        "textures": {"layer0": f"minecraft:item/{item}"},
    }, ensure_ascii=False, indent=2) + "\n").encode("utf-8")

def main() -> None:
    if not SOURCE.is_file():
        raise SystemExit(f"Base ZIP not found: {SOURCE}")
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    pack_meta = (json.dumps({
        "pack": {
            "pack_format": 15,
            "description": "§6TerraMine V2 R9 — Medieval Gold GUI",
        },
    }, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    readme = """TERRAMINE V2 R9 — RESOURCE PACK 1.20.1

Minecraft Java 1.20.1, pack_format 15. Стиль: тёмное дерево, старинное золото, синие кристаллы и фэнтези.

R9: инструменты игрока возвращены к обычным моделям Minecraft без CustomModelData-перерисовки. Кнопки закрытия остаются обычными барьерами без CMD.

CustomModelData:
- gold_nugget 20261208 — монета TM; chest 20261213 — склад.
- wooden_shovel 20261220 — лопата Земля; iron_pickaxe 20261221 — Камень, 20261266 — кнопка Инструменты.
- netherite_pickaxe 20261222 — визуальная модель Глубин; wooden_axe 20261223 — Лесорубка; shears 20261224 — Шерсть; netherite_hoe 20261225 — Мотыга; fishing_rod 20261226 — Рыбалка.
- compass 20261230 — Магнит, 20261235 — Искатель; iron_block 20261231 — БУР; blaze_powder 20261232 — Абсолютная мощь.
- experience_bottle 20261233 — Поток опыта; emerald 20261234 — Удача шахтёра; sugar 20261236 — Скорость; clock 20261237 — Эффективность.
- paper 20261240 — пропуск Земли; amethyst_shard 20261241 — пропуск Камня; prismarine_shard 20261242 — пропуск Глубин.
- nether_star 20261243 — мифическая награда; diamond 20261244 — голубой самоцвет; redstone 20261245 — красный самоцвет; echo_shard 20261246 — фиолетовый самоцвет.
- white_dye 20261250 — обычная редкость; lime_dye 20261251 — необычная; lapis_lazuli 20261252 — редкая; light_blue_dye 20261253 — очень редкая; gold_ingot 20261254 — легендарная; red_dye 20261255 — мифическая; black_dye 20261256 — секретная.
- book 20261260 — задания; iron_ingot 20261261 — статистика; firework_star 20261262 — награды; clock 20261263 — история; comparator 20261264 — настройки; end_portal_frame 20261265 — шахты.
- bedrock 20261268 — неизвестная следующая шахта.

Ресурспак отвечает за внешний вид. Все клики, меню, склад, цены, транзакции, эффекты прокачек и авторизация реализуются серверным плагином.
""".encode("utf-8")
    additions = {
        "pack.mcmeta": pack_meta,
        "README_RU.txt": readme,
        "assets/minecraft/models/item/wooden_shovel.json": vanilla_handheld_model("wooden_shovel"),
        "assets/minecraft/models/item/iron_shovel.json": vanilla_handheld_model("iron_shovel"),
        "assets/minecraft/models/item/wooden_axe.json": vanilla_handheld_model("wooden_axe"),
        "assets/minecraft/models/item/iron_axe.json": vanilla_handheld_model("iron_axe"),
        "assets/minecraft/models/item/iron_pickaxe.json": vanilla_handheld_model("iron_pickaxe"),
        "assets/minecraft/models/item/netherite_pickaxe.json": vanilla_handheld_model("netherite_pickaxe"),
        "assets/minecraft/models/item/netherite_hoe.json": vanilla_handheld_model("netherite_hoe"),
        "assets/minecraft/models/item/diamond_hoe.json": vanilla_handheld_model("diamond_hoe"),
        "assets/minecraft/models/item/shears.json": vanilla_handheld_model("shears"),
        "assets/minecraft/models/item/fishing_rod.json": vanilla_handheld_model("fishing_rod"),
        "assets/minecraft/models/item/bedrock.json": (
            json.dumps({
                "parent": "minecraft:item/generated",
                "textures": {"layer0": "minecraft:item/bedrock"},
                "overrides": [{
                    "predicate": {"custom_model_data": 20261268},
                    "model": "terramine:item/mine_unknown",
                }],
            }, ensure_ascii=False, indent=2) + "\n"
        ).encode("utf-8"),
        "assets/terramine/models/item/mine_unknown.json": generated_model(
            "terramine:item/mine_unknown"),
        "assets/terramine/textures/item/mine_unknown.png": make_unknown_icon(),
    }
    with zipfile.ZipFile(SOURCE, "r") as original:
        bad = original.testzip()
        if bad:
            raise SystemExit(f"Base ZIP is damaged: {bad}")
        members = {
            info.filename: original.read(info.filename)
            for info in original.infolist() if not info.is_dir()
        }
    members.update(additions)
    # Do not let a previously bundled custom item texture survive under the
    # vanilla Minecraft namespace. The game now supplies the original pixels.
    for item in (
        "wooden_shovel", "iron_shovel", "wooden_axe", "iron_axe",
        "iron_pickaxe", "netherite_pickaxe", "netherite_hoe",
        "diamond_hoe", "shears", "fishing_rod",
    ):
        members.pop(f"assets/minecraft/textures/item/{item}.png", None)
    # Fixed ZIP metadata makes the archive byte-for-byte reproducible. Without
    # this, writestr() stamps the current time into every member and changes SHA-1
    # on every CI build even when the resource-pack contents are identical.
    with zipfile.ZipFile(OUTPUT, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as result:
        for name in sorted(members):
            info = zipfile.ZipInfo(name, date_time=(2020, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            info.flag_bits = 0
            result.writestr(info, members[name], compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
    with zipfile.ZipFile(OUTPUT, "r") as check:
        damaged = check.testzip()
        if damaged:
            raise SystemExit(f"R8 ZIP damaged member: {damaged}")
        metadata = json.loads(check.read("pack.mcmeta").decode("utf-8"))
        if int(metadata.get("pack", {}).get("pack_format", -1)) != 15:
            raise SystemExit("Minecraft 1.20.1 requires pack_format 15.")
        for name in check.namelist():
            if name.endswith(".json") and (
                name.startswith("assets/minecraft/models/item/")
                or name.startswith("assets/terramine/models/item/")
            ):
                json.loads(check.read(name).decode("utf-8"))
        if not check.read("assets/terramine/textures/item/mine_unknown.png").startswith(b"\x89PNG\r\n"):
            raise SystemExit("Unknown-mine icon is not a PNG.")
    print(f"Built {OUTPUT} ({OUTPUT.stat().st_size:,} bytes).")
    print(f"Verified {len(members)} ZIP entries, pack_format 15, CRC and model JSON.")

if __name__ == "__main__":
    main()
