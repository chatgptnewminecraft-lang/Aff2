#!/usr/bin/env python3
"""Build a verified TerraMine V2 R10 resource pack from the checked-in base ZIP."""
from __future__ import annotations
import json
import base64
import struct
import zlib
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "TerraMine-ResourcePack.zip"
OUTPUT = ROOT / "dist" / "TerraMine-ResourcePack-R10.zip"


# User-provided drill reference, cleaned to transparency, plus a matching TerraMine crown icon.
BUR_DRILL_PNG = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAIAAAACACAYAAADDPmHLAAADIUlEQVR42u3dP0iUcRjA8Xv9kzTlEg3NQZ4QOJk4FWIpoQhZ0NJQgUtbFLQ0NERjODQETVJYhNuRBIEUKrhKrrUUVghqZurdvY1Nz5u851V2n8/69Jpe337w8OuuQgEAAABoFImXYH8YGxtLo1lra2v43Pj4eOafcZOXtrEJQAAIAAEgABpQi5fgzxocHAzXuba2A+FzC3evhLMTNx86ARAAAkAACAABsEtuA+vg9KnT4arX3BL/nVt5ci+cHbl8J5yVSqXECYAAEAACQAAIgN1xG5jhZHd3uM41NTeHz60+u5/r9zt08VY4225qdgIgAASAABAAAsAaWLuurq5w1RsaHg6f29zcDGevzl0PZx8e3Q5nB3d2wtnbN68TJwACQAAIAAEgAGr33/yj0GJnMb65S+If8/zohXD2bX09nJXL5XCWpuG3UpidnQ1nCwsLiRMAASAABIAAEAD19VduAzs6OtK9/prXrl4LZ1k3dxMTE+Gsr68vXgN34jWwmlZyrY9OAASAABAAAkAA7OM1cGBgIFz1ukulXF9zsljM9dzmjx/hrL+/P5xNT0+Hs97e3nA2Pz8fzhYXFxMnAAJAAAgAASAA/p6aVpJ63OplWR19Gc4OPT8bzkZGRsLZxsZGONva2gpnMzMz4WxpaSlxAiAABIAAEAAC4N/029vAP32rtzL0Ipyl39fC2dfBJ+FsaupSODt75ky8IzclTgAEgAAQAAJAAPxnfrvn1OPGb7nvcbzqVeNPy0wrlYzZdsYsfj/e0bkbuX6G/XTj5wRAAAgAASAABMAvNb038GPvg3zr3NrncFYtx88VquVca2C1ku9jWdrb250ACAABIAAEgACwBv6yvbacsZZl3eplrHOZq17G16zGN4XH3j8KZ1m3ej09PakTAAEgAASAABAADbYGtrTEv2Rn/UvGylbJt+pl/GcLhbQajo5/eppr1XMCIAAEgAAQAAKgsdS0HhU7O8PbsneHR/f8m+1YntzzVS/rxm9ubi5xAiAABIAAEAACwBq4u5WtDh8tU4/36jXCqucEQAAIAAEgAAQAAAAA0Ih+AiKS0GQ62koIAAAAAElFTkSuQmCC"
)
CROWN_PNG = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAIAAAACACAYAAADDPmHLAAACRUlEQVR42u3dvy5EQRQH4PWn0kkkWoRCVCqJWryCCI1H0OgoeADeQEPhFUQt0RMFQSuR6FSETkjmyg4zu2Pu95U3a3P37s+ZM8fd1ekAAADtMlD7C5wYH3v/y88/PD5VfY0G/Q60mwAIAAJAaw238UXfX6wHj08uHKkACAACgAAgANSvccwZM0IteVxa8yg4xXukAlgCEAAEgHaqfhTcNPYNdsQTBwMqAAKAACAACAB2ASUKjUB7PbIt4RxUAAQAAUAA6EkTeHU8Ezw+t9bJ0hA1/b07dB6hc8jV7MWeQ65r0fx+3KgACAACgAAgACTaBcTsDmI64phOu2Qxu6RSroUKYAlAABAABIAWippRp+hQQ3PqnN3+yPRC148NfUNIznPLdS1Cz+uzgVgCEAAEgK96flfwfxvv1n4tVABLAAKAACAA2AWUJWaM+3J70fXxptumY7ryk8O7rh+7sjGlAiAACAACgCaw32oZRzc1szGfRVQBLAEIAAKAAGAX8DspRra9tLl9HTy+vzfb93OLGTGrAAgAAoAA0NcmsGShhm/1/Dn82MXRIhtDFQABQAAQAASA/u0CfrjRIMsXNecaG29dhset8xHPUfKdvioAAoAAIAAIAAKAACAACAACwHdJ/tlx03cIl2p56jV4/PSujvtjfDYQSwACgAAgAKTbBcR0+ztLQ65uQrtnb1l2BiqAJQABQADQBCZtAsmvqbELvU+aQCwBCAACgADwadgl+L9S7MpUAEsAAoAAAAAAAAAAAAAAFfgALgSZI/MGZUwAAAAASUVORK5CYII="
)
MAGNET_PNG = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAIAAAACACAYAAADDPmHLAAACN0lEQVR42u3dPy/1UADA4V4xkZhJJBYWE2aLQSLCJGGz+A4mo8mnwCBxE5tYRGwWCRZEJEIIZsNdGSyS28qt29M/+jxj0/Stk9977mm1VxQBAAD10kiz8/DQyGcZTvrl7alR9DmUYSyyGIce/wfqTQACQADUVm8WB9k9Om7bNjMxFrvv6dV9x8ddnZ8tfIDSLPbixqHsY2EG8BGAABAAAqCG3AquyM8cahzMAD4CEAACoJ56Qx34eW26432vz15jt8/dPlRqMBe3H1Ptf35607btfWfeDIAAEAACQAAIAAEgAASAABAAAkAACAABIAAEgAAQAAJAAAgAASAABIAAEAC/CfZuYNL7fv9Z3Lt+ZgAEgAAQAAKgdCr5NXF88zVx+AhAAAiAv8rkVnDf+HKQk2vdNGO3Dx4eFD5w7wtLuY3Db2NhBkAACAABIACKuQr4z6t9MwACQAAIAIvAkvhY32/bNrC10vG+aSQd1wyAABAAAkAAuAoo45UBZgAEgAAQAPEyeTUs76eCQz59W/Q5JP17WbwGZgZAAAgAASAAoihKeSs4aSU6HDU/81yp5/mQRmuhaQZAAAgAASAAanwVkLekK4m4b+dIkub9wjJ860eoe/5mAASAABAAPwVbcCQ9PHK3N9r1sSc3p7paaKVddHbqcuOi65+tf+bEIhABIAAEgAAIK9it4ORbmqO5/tWRPB8hNwMgAASAAKiKRhVPuqx/vi7v3+WbARAAAkAACAAAAAAAAIjzBXkFehBuW8/TAAAAAElFTkSuQmCC"
)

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

def clover_png() -> bytes:
    """Original four-leaf clover GUI sprite, 32x32 transparent."""
    size = 32
    pixels = [[(0, 0, 0, 0) for _ in range(size)] for _ in range(size)]
    for y in range(size):
        for x in range(size):
            stem = 15 <= y <= 28 and abs(x - (16 + (y-15)//3)) <= 1
            leaf = any(((x-cx)/5.5)**2 + ((y-cy)/5.5)**2 <= 1 for cx,cy in [(10,10),(21,10),(10,20),(21,20)])
            if stem or leaf:
                pixels[y][x] = (34, 105, 50, 255) if stem or x > 17 else (76, 195, 91, 255)
                if leaf and (x+y)%7==0: pixels[y][x]=(135, 225, 119, 255)
    def chunk(t, data):
        return struct.pack(">I",len(data))+t+data+struct.pack(">I",zlib.crc32(t+data)&0xffffffff)
    raw=b"".join(b"\x00"+bytes(c for px in row for c in px) for row in pixels)
    return b"\x89PNG\\r\\n\x1a\\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",size,size,8,6,0,0,0))+chunk(b"IDAT",zlib.compress(raw))+chunk(b"IEND",b"")

def main() -> None:
    if not SOURCE.is_file():
        raise SystemExit(f"Base ZIP not found: {SOURCE}")
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    pack_meta = (json.dumps({
        "pack": {
            "pack_format": 15,
            "description": "§6TerraMine V2 R10 — Medieval Gold GUI",
        },
    }, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    readme = """TERRAMINE V2 R10 — RESOURCE PACK 1.20.1

Minecraft Java 1.20.1, pack_format 15. Стиль: тёмное дерево, старинное золото, синие кристаллы и фэнтези.

R10: инструменты игрока возвращены к обычным моделям Minecraft без CustomModelData-перерисовки. Кнопки закрытия остаются обычными барьерами без CMD.

CustomModelData:
- gold_nugget 20261208 — монета TM; chest 20261213 — склад.
- Инструменты игроков (лопаты, кирки, топоры, ножницы, мотыги и удочки) и кнопка «Инструменты» в /menu используют стандартные модели Minecraft; CustomModelData и пользовательские текстуры инструментов удалены.
- hopper — Магнит; piston 20261270 — БУР с пиксельной текстурой по референсу владельца; rabbit_foot — Удача шахтёра; feather — Скорость; enchanted_book — Эффективность.
- golden_helmet 20261269 — корона таблицы лидеров; crown и bur_drill — прозрачные PNG-текстуры TerraMine.
- compass 20261235 — Искатель; blaze_powder 20261232 — Абсолютная мощь.
- experience_bottle 20261233 — Поток опыта.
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
        "assets/minecraft/models/item/piston.json": (
            json.dumps({
                "parent": "minecraft:item/generated",
                "textures": {"layer0": "minecraft:item/piston"},
                "overrides": [{
                    "predicate": {"custom_model_data": 20261270},
                    "model": "terramine:item/bur_drill",
                }],
            }, ensure_ascii=False, indent=2) + "\n"
        ).encode("utf-8"),
        "assets/terramine/models/item/bur_drill.json": generated_model(
            "terramine:item/bur_drill"),
        "assets/terramine/textures/item/bur_drill.png": BUR_DRILL_PNG,
        "assets/minecraft/models/item/golden_helmet.json": (
            json.dumps({
                "parent": "minecraft:item/generated",
                "textures": {"layer0": "minecraft:item/golden_helmet"},
                "overrides": [{
                    "predicate": {"custom_model_data": 20261269},
                    "model": "terramine:item/crown",
                }],
            }, ensure_ascii=False, indent=2) + "\n"
        ).encode("utf-8"),
        "assets/terramine/models/item/crown.json": generated_model(
            "terramine:item/crown"),
        "assets/terramine/textures/item/crown.png": CROWN_PNG,
        "assets/minecraft/models/item/lime_dye.json": (
            json.dumps({"parent":"minecraft:item/generated","textures":{"layer0":"minecraft:item/lime_dye"},
                "overrides":[{"predicate":{"custom_model_data":20261272},"model":"terramine:item/clover"}]},indent=2)+"\n"
        ).encode("utf-8"),
        "assets/terramine/models/item/clover.json": generated_model("terramine:item/clover"),
        "assets/terramine/textures/item/clover.png": clover_png(),
        "assets/minecraft/models/item/emerald.json": (
            json.dumps({"parent":"minecraft:item/generated","textures":{"layer0":"minecraft:item/emerald"},
                "overrides":[{"predicate":{"custom_model_data":20261272},"model":"terramine:item/clover"}]},indent=2)+"\n"
        ).encode("utf-8"),
        "assets/minecraft/models/item/iron_nugget.json": (
            json.dumps({
                "parent": "minecraft:item/generated",
                "textures": {"layer0": "minecraft:item/iron_nugget"},
                "overrides": [{
                    "predicate": {"custom_model_data": 20261271},
                    "model": "terramine:item/magnet",
                }],
            }, ensure_ascii=False, indent=2) + "\n"
        ).encode("utf-8"),
        "assets/terramine/models/item/magnet.json": generated_model(
            "terramine:item/magnet"),
        "assets/terramine/textures/item/magnet.png": MAGNET_PNG,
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
        for texture in (
            "assets/terramine/textures/item/mine_unknown.png",
            "assets/terramine/textures/item/bur_drill.png",
            "assets/terramine/textures/item/crown.png",
            "assets/terramine/textures/item/magnet.png",
        ):
            if not check.read(texture).startswith(b"\x89PNG\r\n"):
                raise SystemExit(f"Texture is not a PNG: {texture}")
    print(f"Built {OUTPUT} ({OUTPUT.stat().st_size:,} bytes).")
    print(f"Verified {len(members)} ZIP entries, pack_format 15, CRC and model JSON.")

if __name__ == "__main__":
    main()
