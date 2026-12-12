"""Verify the shipped face resources, color ranges and orientation controls."""

import argparse
from collections import defaultdict
import json
import math
from pathlib import Path
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parent.parent.parent
NORMALS = {"up", "down", "north", "south", "west", "east"}
ASSETS = "assets/wands/pigments"
SHARED = ROOT / "src/main/resources" / ASSETS


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def identifier(value):
    return value if ":" in value else "minecraft:" + value


def suggested(entry, normal, by_block, exclusions):
    block = identifier(entry["id"] if isinstance(entry, dict) else entry)
    texture = entry.get("texture") if isinstance(entry, dict) else None
    return block not in exclusions and any(
        normal in row["face"] and (texture is None or row["texture"] == identifier(texture))
        for row in by_block.get(block, [])
    )


def check(version, rows, picker, summary, palettes, exclusions):
    by_block = defaultdict(list)
    coverage = defaultdict(set)
    for row in rows:
        assert row["id"].startswith("minecraft:") and row["texture"].startswith("minecraft:"), row
        assert row["face"] and set(row["face"]) <= NORMALS, row
        assert all(isinstance(value, str) for value in row["properties"].values()), row
        assert all(math.isfinite(row[c]) for c in "lab") and 0 <= row["l"] <= 1, row
        by_block[row["id"]].append(row)
        coverage[row["id"]].update(row["face"])

    assert len(rows) == summary["rows"] and len(by_block) == summary["included"], version
    assert summary["vanilla_blockstates"] - len(summary["unsupported"]) == len(by_block), version
    assert set(summary["representative"]) <= {key.removeprefix("minecraft:") for key in by_block}, version
    assert summary["missing_directions"] == {
        key.removeprefix("minecraft:"): sorted(NORMALS - faces)
        for key, faces in coverage.items() if faces != NORMALS
    }, version

    def face(block, direction, **state):
        matches = [row for row in by_block[f"minecraft:{block}"] if direction in row["face"]
                   and all(state.get(key) == value for key, value in row["properties"].items())]
        assert matches, (version, block, direction, state)
        return max(matches, key=lambda row: len(row["properties"]))["texture"]

    sides = NORMALS - {"up", "down"}
    for facing in sides:
        for normal in sides:
            assert face("furnace", normal, facing=facing, lit="false") == (
                "minecraft:block/furnace_front" if facing == normal else "minecraft:block/furnace_side"
            ), (version, facing, normal)
            assert face("furnace", normal, facing=facing, lit="true") == (
                "minecraft:block/furnace_front_on" if facing == normal else "minecraft:block/furnace_side"
            ), (version, facing, normal)
    assert face("furnace", "up", facing="north", lit="false") == "minecraft:block/furnace_top"
    assert face("oak_log", "up", axis="x") == "minecraft:block/oak_log"
    assert face("oak_log", "east", axis="x") == "minecraft:block/oak_log_top"
    assert face("oak_log", "north", axis="z") == "minecraft:block/oak_log_top"
    assert face("grass_block", "up", snowy="false") == "minecraft:block/grass_block_top"
    assert face("grass_block", "north", snowy="true") == "minecraft:block/grass_block_snow"
    assert face("carved_pumpkin", "west", facing="west") == "minecraft:block/carved_pumpkin"
    for block in ("bedrock", "sea_lantern", "black_stained_glass", "oak_stairs", "oak_fence",
                  "acacia_sapling", "bee_nest", "command_block", "dirt_path", "water"):
        assert f"minecraft:{block}" in by_block, (version, block)
    for palette in palettes:
        assert all(isinstance(entry, (str, dict)) for entry in palette["entries"]), palette
        for normal in NORMALS:
            assert sum(suggested(entry, normal, by_block, exclusions) for entry in palette["entries"]) >= 4, (
                version, palette["id"], normal
            )

    assert set(picker) == NORMALS, version
    sides = {"north": "south", "south": "north", "west": "north", "east": "north"}
    for normal, groups in picker.items():
        assert all(group for group in groups), (version, normal)
        indices = [index for group in groups for index in group]
        assert sorted(indices) == [index for index, row in enumerate(rows) if normal in row["face"]], (
            version, normal
        )

        def group_for(texture):
            match = [group for group in groups if any(rows[index]["texture"] == "minecraft:block/" + texture
                                                       for index in group)]
            assert len(match) == 1, (version, normal, texture)
            return match[0]

        planks = group_for("oak_planks")
        assert rows[planks[0]]["id"] == "minecraft:oak_planks", (version, normal)
        assert {"minecraft:oak_stairs", "minecraft:oak_slab"} <= {rows[index]["id"] for index in planks}, (
            version, normal
        )
        if normal in sides:
            # The two vanilla textures first diverged in 26.4.
            same_texture = group_for("jukebox_side") == group_for("note_block")
            assert same_texture == (tuple(map(int, version.split("."))) < (26, 4)), (version, normal)
            furnace = group_for("furnace_side")
            assert rows[furnace[0]]["id"] == "minecraft:furnace", (version, normal)
            assert rows[furnace[0]]["properties"] == {"facing": sides[normal]}, (version, normal)
            assert sum(rows[index]["id"] == "minecraft:furnace" for index in furnace) == 3, (version, normal)
            assert group_for("furnace_front") != group_for("furnace_front_on"), (version, normal)

    group_count = sum(map(len, picker.values()))
    print(f"{version}: {len(by_block)} blocks, {len(rows)} face rows and {group_count} picker groups verified")


def face_path(version):
    return ROOT / f"src/resources_per_version/{version}/resources" / ASSETS / "faces.json"


def check_archive(path, releases):
    version = next((release for release in releases if path.stem.endswith("_" + release)), None)
    assert version is not None, f"{path}: filename does not identify a supported release"
    sources = {
        name: SHARED / name for name in (
            "palettes.json", "study_palettes.json", "survival_exclusions.json", "LICENSE-MCPalettePicker.txt"
        )
    }
    sources["faces.json"] = face_path(version)
    sources["picker.json"] = face_path(version).with_name("picker.json")
    with ZipFile(path) as jar:
        for name, source in sources.items():
            assert jar.read(f"{ASSETS}/{name}") == source.read_bytes(), f"{path}: stale or missing {name}"
    print(f"{path.name}: current palettes, face data, Survival exclusions and author license verified")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jars", nargs="+", type=Path, default=[], help="Production JARs to verify against source")
    args = parser.parse_args()
    versions = sorted({p.parent.name.rsplit("-", 1)[0] for p in (ROOT / "versions").glob("*/gradle.properties")})
    summaries = [read(ROOT / f"tools/pigments/coverage/{version}.json") for version in versions]
    families = read(SHARED / "palettes.json")
    studies = read(SHARED / "study_palettes.json")
    exclusion_ids = read(SHARED / "survival_exclusions.json")
    assert exclusion_ids == sorted(set(exclusion_ids))
    exclusions = set(exclusion_ids)
    assert {f"minecraft:{block}" for block in (
        "command_block", "bedrock", "reinforced_deepslate", "infested_stone", "budding_amethyst",
        "spawner", "suspicious_sand", "trial_spawner", "vault", "test_block", "test_instance_block",
        "frosted_ice", "petrified_oak_slab",
    )} <= exclusions
    assert exclusions.isdisjoint(f"minecraft:{block}" for block in (
        "stone", "sand", "oak_planks", "powder_snow", "ender_chest", "dragon_egg", "heavy_core",
    ))
    known_blocks = set()
    palettes = families + studies
    assert len({row["id"] for row in palettes}) == len(palettes)
    assert len({row["name"] for row in palettes}) == len(palettes)
    for family in families:
        credit = family["provenance"]
        assert family["name"] and credit["reference"] and credit["creator"] and credit["url"].startswith("https://"), family
        if credit["kind"] == "community_adaptation":
            assert credit["adaptation"], family
        else:
            assert credit["kind"] == "community_palette", family
    for summary in summaries:
        version = summary["version"]
        faces = face_path(version)
        rows = read(faces)
        known_blocks.update(row["id"] for row in rows)
        known_blocks.update(f"minecraft:{block}" for block in summary["unsupported"])
        check(version, rows, read(faces.with_name("picker.json")), summary, palettes, exclusions)
    assert exclusions <= known_blocks, exclusions - known_blocks
    for jar in args.jars:
        check_archive(jar, [summary["version"] for summary in summaries])
