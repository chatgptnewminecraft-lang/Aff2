#!/usr/bin/env python3
"""Build a verified TerraMine V2 R12 resource pack from the checked-in base ZIP."""
from __future__ import annotations
import json
import base64
import struct
import zlib
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "TerraMine-ResourcePack.zip"
OUTPUT = ROOT / "dist" / "TerraMine-ResourcePack-R12.zip"


# User-provided drill reference, cleaned to transparency, plus a matching TerraMine crown icon.
BUR_DRILL_PNG = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAIAAAACACAYAAADDPmHLAAADIUlEQVR42u3dP0iUcRjA8Xv9kzTlEg3NQZ4QOJk4FWIpoQhZ0NJQgUtbFLQ0NERjODQETVJYhNuRBIEUKrhKrrUUVghqZurdvY1Nz5u851V2n8/69Jpe337w8OuuQgEAAABoFImXYH8YGxtLo1lra2v43Pj4eOafcZOXtrEJQAAIAAEgABpQi5fgzxocHAzXuba2A+FzC3evhLMTNx86ARAAAkAACAABsEtuA+vg9KnT4arX3BL/nVt5ci+cHbl8J5yVSqXECYAAEAACQAAIgN1xG5jhZHd3uM41NTeHz60+u5/r9zt08VY4225qdgIgAASAABAAAsAaWLuurq5w1RsaHg6f29zcDGevzl0PZx8e3Q5nB3d2wtnbN68TJwACQAAIAAEgAGr33/yj0GJnMb65S+If8/zohXD2bX09nJXL5XCWpuG3UpidnQ1nCwsLiRMAASAABIAAEAD19VduAzs6OtK9/prXrl4LZ1k3dxMTE+Gsr68vXgN34jWwmlZyrY9OAASAABAAAkAA7OM1cGBgIFz1ukulXF9zsljM9dzmjx/hrL+/P5xNT0+Hs97e3nA2Pz8fzhYXFxMnAAJAAAgAASAA/p6aVpJ63OplWR19Gc4OPT8bzkZGRsLZxsZGONva2gpnMzMz4WxpaSlxAiAABIAAEAAC4N/029vAP32rtzL0Ipyl39fC2dfBJ+FsaupSODt75ky8IzclTgAEgAAQAAJAAPxnfrvn1OPGb7nvcbzqVeNPy0wrlYzZdsYsfj/e0bkbuX6G/XTj5wRAAAgAASAABMAvNb038GPvg3zr3NrncFYtx88VquVca2C1ku9jWdrb250ACAABIAAEgACwBv6yvbacsZZl3eplrHOZq17G16zGN4XH3j8KZ1m3ej09PakTAAEgAASAABAADbYGtrTEv2Rn/UvGylbJt+pl/GcLhbQajo5/eppr1XMCIAAEgAAQAAKgsdS0HhU7O8PbsneHR/f8m+1YntzzVS/rxm9ubi5xAiAABIAAEAACwBq4u5WtDh8tU4/36jXCqucEQAAIAAEgAAQAAAAA0Ih+AiKS0GQ62koIAAAAAElFTkSuQmCC"
)
CROWN_PNG = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAIAAAACACAYAAADDPmHLAAACRUlEQVR42u3dvy5EQRQH4PWn0kkkWoRCVCqJWryCCI1H0OgoeADeQEPhFUQt0RMFQSuR6FSETkjmyg4zu2Pu95U3a3P37s+ZM8fd1ekAAADtMlD7C5wYH3v/y88/PD5VfY0G/Q60mwAIAAJAaw238UXfX6wHj08uHKkACAACgAAgANSvccwZM0IteVxa8yg4xXukAlgCEAAEgHaqfhTcNPYNdsQTBwMqAAKAACAACAB2ASUKjUB7PbIt4RxUAAQAAUAA6EkTeHU8Ezw+t9bJ0hA1/b07dB6hc8jV7MWeQ65r0fx+3KgACAACgAAgACTaBcTsDmI64phOu2Qxu6RSroUKYAlAABAABIAWippRp+hQQ3PqnN3+yPRC148NfUNIznPLdS1Cz+uzgVgCEAAEgK96flfwfxvv1n4tVABLAAKAACAA2AWUJWaM+3J70fXxptumY7ryk8O7rh+7sjGlAiAACAACgCaw32oZRzc1szGfRVQBLAEIAAKAAGAX8DspRra9tLl9HTy+vzfb93OLGTGrAAgAAoAA0NcmsGShhm/1/Dn82MXRIhtDFQABQAAQAASA/u0CfrjRIMsXNecaG29dhset8xHPUfKdvioAAoAAIAAIAAKAACAACAACwHdJ/tlx03cIl2p56jV4/PSujvtjfDYQSwACgAAgAKTbBcR0+ztLQ65uQrtnb1l2BiqAJQABQADQBCZtAsmvqbELvU+aQCwBCAACgADwadgl+L9S7MpUAEsAAoAAAAAAAAAAAAAAFfgALgSZI/MGZUwAAAAASUVORK5CYII="
)
MAGNET_PNG = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAEAAAABACAYAAACqaXHeAAAB40lEQVR4nO2YsUoDQRCGRwmx0SaFBAsJKJjGShFsrX0A6+ALWPgUFr6BtQ9gbWEjiIJgk4BCsJBgcU0qRTirKbKXdfdmZ28MM1+XXG7nz8y/czcLYBiGZpZCP9jo7pScAT8mo2DMJuMucwZZRFq+C1iB4XjIEqjf65PuY4xfAlSdoN4BlgBpAdJUeoDbfe8enhsTMw/u+Pj/sBeod4AlQFqANJYAaQHSeN8EXW7vn0gBjg73SPc1FV+9AyoTkm8KOzk7JwW4vryY+UydBrniuzrUO6DSAzAzUucATetQ7wBvVbgyX7fyPnLpMQf4Lqx3eiUAQKu9QlqYq/IuVCfYmaCH4Jvgz/cXAABcddZmvt/f2vzzvu5klCDLz2ng+sFqGwAABsU0aj31DrAESAuQxhIgLUAaS4C0AGmiT4RcHt/eOXVEg895LtQ7wBIgLUCa4MSGUyHizgQhjl9fWKbCm+3dqCnQNwN8FmObBudBfgosCr7KI+odEL0/pXpBrr2PqHdAYz0AKxnrhNjKp6LeAbX3ZWov4Ia69xH1DkhOwKCYRp/A/kfUO4D8nu72ApdcvSHktti9j5gDuBbyOSLVCbH9pW7lEXMA94Kh3sANtfKIOSDXwrmdkFp5RL0DDMMwDM38AkirmtB2c6RvAAAAAElFTkSuQmCC"
)
CLOVER_PNG = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAEAAAABACAYAAACqaXHeAAACJklEQVR4nO2Zz0rDQBDGP4uKf4jgpS1SKgg+g4iXHuwT+BS+gS9VfAB7KIgHn0EUBJG2gh6KUhSJBzOl2SZmdpPNxu78Tm2Y6Rd2vt3uzgKCIAiCIPjKimni9kE95MS9P4yNNcrQqZkkLROruglUkY3DAACwtr+VGPf1+EEfQ0C/QmXpiAO4gVSR4LQRe948qSfGDzEGMFe5Pq9CZekQ3jsgc5TS5uL5xXFi/OX1fez78Oa3QjRXp3cTAIsVKktHxXsHsNcAqkjaXEyD4mmuUmVc6xDeO0AGwPULuEZ7J0ioq7AtbOuIA7iB9P9Kqyx3lVb/n6uiQ3jvAPbJSXuPHlWEmPRHACycBQx1CHGAboLuOV3dk+8ctVgdnu+XT+TR4eK9A7T3AXMjHALZe+60iux2GkmP8TZYmMO5dLIQB5gm5u32VkVHHGCaKPcCS4Kze4HX21GywGaxOlmIA7iBRfXrVZrdvXje1TOK0JGzAJNMB6hzkcjq18+6tNFpjfJpR1drr7Ne0FQHzDVBHMANtN2vP+u2AQC96DutBUXrqHjvABkA1y/gGrkXsPrr/4DK3QuYIvcChmQ6QO3N0X6ARpzbr1e7tkGb1x3Oq5OFOIAbOBvR6LRFe25aE1Ty9uvV37GlIw7QTSirX099AjoTTPtyL2CFyt8L2NYTB7gSngyeYmtJ749Ym4gDXL+AitoJmnOKFbx3QGUIOq0w6PDOB0UiDhA85wcQXHMTBIIMXQAAAABJRU5ErkJggg=="
)
SPEED_BOOT_PNG = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAEAAAABACAYAAACqaXHeAAAB00lEQVR4nO2ZsU7DMBCGnYA6ILaqS4SEOjAiVWJhASaYWfoYfQPGDkwsfQFGFjbEwgILYmCIxAN0Qdm6IQZUtUxGihvHdnKxje7/pjRxc6fznzufLQQAAAAAuJKYBvSz0ZrS4KLIjTZ9koZ2IDTGACyKPIlt1ihhr4Dtpn9cTqZuhmZXTU11ChRgO1DmAVkVDi4OnQzNZ07DvcFeAQhAaAdC41wFZC4YCkG6QgwFewUgAKEdCI33APSz0Zq6w2wDFODL0HIyde4ffMBeAY27wfej/VJvkN7c1o7vDfeEEEKsmhrsCPYKQABCOxAaBCC0A6H5qwLnb99Wq7On453SDrHsDgf/tDuEAuSFOrNdo/YDoc4e2CuALOqDu9wqB/zMP0u/decFvhQBBVC9SP2mdZ3fqvgisde7v659bqsg9gqwXgeoVSKmXZ0qpH8mJUAB8sK0DohtxnU5xvUUmr0CrKuASQG2+31UVSDNdmufq0rQ5QIowDSAauapSJ5frcZtfTxW3leVwF4BzrvCMe7tVyH9NFUF9grQ5oDYvn0JcgAx5FXgcnzS0qV2PJyeVd7HOkCDsQqokVMVsZFlxy8UfnmDvQIa7wjF1h2aQA4AAAAANvgFaD+DhxDJqL0AAAAASUVORK5CYII="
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
- hopper — Магнит; barrier 20261270 — БУР с пиксельной текстурой по референсу владельца; emerald 20261272 — Удача шахтёра (клевер); sugar 20261273 — Скорость (ботинок); clock — Эффективность.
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
        "assets/minecraft/models/item/barrier.json": (
            json.dumps({
                "parent": "minecraft:item/generated",
                "textures": {"layer0": "minecraft:item/barrier"},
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
        "assets/terramine/textures/item/clover.png": CLOVER_PNG,
        "assets/minecraft/models/item/sugar.json": (
            json.dumps({"parent":"minecraft:item/generated","textures":{"layer0":"minecraft:item/sugar"},
                "overrides":[{"predicate":{"custom_model_data":20261273},"model":"terramine:item/speed_boot"}]},indent=2)+"\n"
        ).encode("utf-8"),
        "assets/terramine/models/item/speed_boot.json": generated_model("terramine:item/speed_boot"),
        "assets/terramine/textures/item/speed_boot.png": SPEED_BOOT_PNG,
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
            "assets/terramine/textures/item/clover.png",
            "assets/terramine/textures/item/speed_boot.png",
        ):
            if not check.read(texture).startswith(b"\x89PNG\r\n"):
                raise SystemExit(f"Texture is not a PNG: {texture}")
    print(f"Built {OUTPUT} ({OUTPUT.stat().st_size:,} bytes).")
    print(f"Verified {len(members)} ZIP entries, pack_format 15, CRC and model JSON.")

if __name__ == "__main__":
    main()
