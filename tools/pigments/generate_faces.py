"""Generate Building Wands' pigment data from local vanilla client jars."""

import argparse
from collections import Counter, defaultdict
from functools import lru_cache
import hashlib
from io import BytesIO
from itertools import product
import json
import math
from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.request import urlopen
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parent.parent
DIRECTIONS = {
    "down": (0, -1, 0), "up": (0, 1, 0), "north": (0, 0, -1),
    "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0),
}
SIDE = set(DIRECTIONS) - {"up", "down"}
PICKER_DEFAULTS = {
    "axis": "y", "face": "floor", "facing": "north", "half": "bottom", "hinge": "left",
    "shape": "straight", "type": "bottom",
}
REFERENCE = json.loads((HERE / "mcpalettepicker-colors.json").read_text(encoding="utf-8"))
LINEAR = [v / 12.92 if v <= .04045 else ((v + .055) / 1.055) ** 2.4
          for v in (i / 255 for i in range(256))]
INVISIBLE = {"air", "cave_air", "void_air", "barrier", "light", "structure_void", "moving_piston",
             "end_gateway", "end_portal", "nether_portal"}


def resource(value):
    return value if ":" in value else "minecraft:" + value


def asset(category, key, suffix):
    namespace, path = key.split(":", 1)
    return f"assets/{namespace}/{category}/{path}{suffix}"


def rgba_to_oklab(image):
    channels = [0.0, 0.0, 0.0]
    weight = 0
    for red, green, blue, alpha in getattr(image, "get_flattened_data", image.getdata)():
        if not alpha:
            continue
        channels[0] += LINEAR[red] * alpha
        channels[1] += LINEAR[green] * alpha
        channels[2] += LINEAR[blue] * alpha
        weight += alpha
    if not weight:
        return None
    r, g, b = [channel / weight for channel in channels]
    x = math.cbrt(.4122214708*r + .5363325363*g + .0514459929*b)
    y = math.cbrt(.2119034982*r + .6806995451*g + .1073969566*b)
    z = math.cbrt(.0883024619*r + .2817188376*g + .6299787005*b)
    return (.2104542553*x + .7936177850*y - .0040720468*z,
            1.9779984951*x - 2.4285922050*y + .4505937099*z,
            .0259040371*x + .7827717662*y - .8086757660*z)


def resolve_texture(key, variables):
    seen = set()
    while True:
        if isinstance(key, dict):
            key = key.get("sprite")
        if not isinstance(key, str):
            return None
        if not key.startswith("#"):
            return resource(key)
        if key in seen:
            return None
        seen.add(key)
        key = variables.get(key[1:])


def dot(a, b):
    return sum(x*y for x, y in zip(a, b))


def rotate_axis(vector, axis, sin, cos):
    x, y, z = vector
    if axis == "x":
        return x, y*cos - z*sin, y*sin + z*cos
    if axis == "y":
        return x*cos + z*sin, y, -x*sin + z*cos
    return x*cos - y*sin, x*sin + y*cos, z


def world_normal(face, element, x, y):
    direction = DIRECTIONS[face]
    rotation = element.get("rotation")
    if rotation and rotation.get("axis") and rotation.get("angle"):
        angle = math.radians(rotation["angle"])
        direction = rotate_axis(direction, rotation["axis"], math.sin(angle), math.cos(angle))
    for axis, degrees in (("x", -x), ("y", -y)):
        if degrees:
            angle = math.radians(degrees)
            direction = rotate_axis(direction, axis, math.sin(angle), math.cos(angle))
    return direction


def shape_face(element, face):
    x1, y1, z1 = element["from"]
    x2, y2, z2 = element["to"]
    return {
        "down": ((x2-x1)*(z2-z1), -y1, (x1, 16-z2, x2, 16-z1)),
        "up": ((x2-x1)*(z2-z1), y2, (x1, z1, x2, z2)),
        "north": ((x2-x1)*(y2-y1), -z1, (16-x2, 16-y2, 16-x1, 16-y1)),
        "south": ((x2-x1)*(y2-y1), z2, (x1, 16-y2, x2, 16-y1)),
        "west": ((z2-z1)*(y2-y1), -x1, (z1, 16-y2, z2, 16-y1)),
        "east": ((z2-z1)*(y2-y1), x2, (16-z2, 16-y2, 16-z1, 16-y1)),
    }[face]


def tint(block, texture):
    for species, color in {"spruce": "619961", "birch": "80a755", "mangrove": "8db127"}.items():
        if species + "_leaves" in block:
            return color
    if "redstone" in texture:
        return "4c0000"
    if texture.endswith(("water_flow", "water_still")):
        return "3f76e4"
    return "77ab2f" if "leaves" in texture or "vine" in texture else "91bd59"


def animation_frame(image, animation):
    width, height = image.size
    w, h = animation.get("width"), animation.get("height")
    if w is None and h is None:
        w = h = min(width, height)
    else:
        w, h = w or width, h or height
    first = (animation.get("frames") or [0])[0]
    if isinstance(first, dict):
        first = first["index"]
    if w <= 0 or h <= 0 or width % w or height % h or first < 0 or first >= (width // w) * (height // h):
        return image
    x, y = first % (width // w) * w, first // (width // w) * h
    return image.crop((x, y, x+w, y+h))


def alternatives(condition):
    """Expand multipart predicates into compatible property maps."""
    if not condition:
        return [{}]
    paths = [{}]
    for key, value in condition.items():
        if key == "OR":
            options = [path for child in value for path in alternatives(child)]
        elif key == "AND":
            options = [{}]
            for child in value:
                options = intersect(options, alternatives(child))
        else:
            options = [{key: choice} for choice in str(value).split("|")]
        paths = intersect(paths, options)
    return paths


def intersect(left, right):
    return [{**a, **b} for a in left for b in right if all(k not in a or a[k] == v for k, v in b.items())]


def state_models(state):
    for selector, models in state.get("variants", {}).items():
        properties = dict(pair.split("=", 1) for pair in selector.split(",") if pair)
        yield properties, models if isinstance(models, list) else [models]
    for part in state.get("multipart", []):
        models = part["apply"]
        for properties in alternatives(part.get("when")):
            yield properties, models if isinstance(models, list) else [models]


def special_texture(block):
    if block in ("water", "lava"):
        return f"block/{block}_still"
    if block in ("chest", "trapped_chest", "ender_chest"):
        color = {"chest": "normal", "trapped_chest": "trapped", "ender_chest": "ender"}[block]
        return f"entity/chest/{color}"
    if block.endswith("_chest") and "copper" in block:
        variant = block.removesuffix("_chest").removeprefix("waxed_")
        name = "copper" if variant == "copper" else "copper_" + variant.removesuffix("_copper")
        return "entity/chest/" + name
    if block.endswith("_bed"):
        return "entity/bed/" + block.removesuffix("_bed")
    if block.endswith("shulker_box"):
        color = block.removesuffix("shulker_box").rstrip("_")
        return "entity/shulker/shulker" + (f"_{color}" if color else "")
    if block.endswith(("_sign", "_wall_sign")):
        wood = block.removesuffix("_sign").removesuffix("_wall").removesuffix("_hanging")
        return "block/" + wood + "_planks"
    if block.endswith(("_banner", "_wall_banner")):
        return "block/" + block.removesuffix("_banner").removesuffix("_wall") + "_wool"
    if block.endswith(("head", "skull")):
        texture = {"dragon_head": "entity/enderdragon/dragon", "piglin_head": "entity/piglin/piglin",
                   "player_head": "entity/player/wide/steve", "zombie_head": "entity/zombie/zombie",
                   "creeper_head": "entity/creeper/creeper", "skeleton_skull": "entity/skeleton/skeleton",
                   "wither_skeleton_skull": "entity/skeleton/wither_skeleton"}
        return texture.get(block.replace("_wall_", "_"))
    return {"conduit": "entity/conduit/base", "bell": "entity/bell/bell_body",
            "decorated_pot": "entity/decorated_pot/decorated_pot_side"}.get(block)


class Assets:
    def __init__(self, jar, version):
        self.jar = jar
        self.names = set(jar.namelist())
        self.version = version
        self.reference = {}
        if version == "26.3":
            for row in REFERENCE:
                self.reference[row["id"], tuple(row["textures"])] = tuple(row[c] for c in "lab")

    def json(self, path):
        return json.loads(self.jar.read(path))

    @lru_cache(maxsize=None)
    def model(self, model_id):
        path = asset("models", model_id, ".json")
        if path not in self.names:
            return {}, []
        model = self.json(path)
        variables, elements = self.model(resource(model["parent"])) if "parent" in model else ({}, [])
        return {**variables, **model.get("textures", {})}, model.get("elements", elements)

    @lru_cache(maxsize=None)
    def full_cube_model(self, model_id):
        variables, elements = self.model(model_id)
        exterior = set()
        for element in elements:
            if (element.get("rotation") or {}).get("angle", 0) != 0:
                continue
            for direction, face in element.get("faces", {}).items():
                _, depth, bounds = shape_face(element, direction)
                edge = 0 if direction in ("down", "north", "west") else 16
                if depth != edge or bounds != (0, 0, 16, 16):
                    continue
                texture = resolve_texture(face.get("texture"), variables)
                if texture and asset("textures", texture, ".png") in self.names:
                    exterior.add(direction)
        return exterior == DIRECTIONS.keys()

    @lru_cache(maxsize=4096)
    def open_texture(self, texture):
        image = self.read_texture(texture)
        if image is None:
            return None
        path = asset("textures", texture, ".png")
        if path + ".mcmeta" in self.names:
            animation = self.json(path + ".mcmeta").get("animation")
            if animation is not None:
                image = animation_frame(image, animation)
        return image

    def read_texture(self, texture):
        from PIL import Image

        path = asset("textures", texture, ".png")
        if path not in self.names:
            return None
        with Image.open(BytesIO(self.jar.read(path))) as raw:
            return raw.convert("RGBA")

    @lru_cache(maxsize=4096)
    def picker_texture(self, texture):
        image = self.read_texture(texture)
        if image is None:
            return texture
        # Hidden RGB values under fully transparent pixels do not affect the swatch.
        alpha = image.getchannel("A")
        image.paste((0, 0, 0, 0), mask=alpha.point([255] + [0] * 255))
        path = asset("textures", texture, ".png") + ".mcmeta"
        animation = self.json(path).get("animation") if path in self.names else None
        # Keep distinct animation sheets and playback metadata even when frame zero matches.
        return image.size, hashlib.sha256(image.tobytes()).digest(), json.dumps(animation, sort_keys=True)

    @lru_cache(maxsize=8192)
    def tile(self, texture, uv, color):
        from PIL import Image, ImageChops

        image = self.open_texture(texture)
        if image is None:
            return None
        if uv is not None:
            a, b, c, d = uv
            w, h = image.size
            left, right = sorted((round(a*w/16), round(c*w/16)))
            top, bottom = sorted((round(b*h/16), round(d*h/16)))
            image = image.crop((left, top, max(left+1, right), max(top+1, bottom)))
        if color:
            tint_rgb = tuple(bytes.fromhex(color))
            rgb = ImageChops.multiply(image.convert("RGB"), Image.new("RGB", image.size, tint_rgb))
            rgb.putalpha(image.getchannel("A"))
            image = rgb
        return image

    @lru_cache(maxsize=16_384)
    def measure(self, block, groups):
        from PIL import Image

        textures = tuple(dict.fromkeys(layer[0] for layer in groups))
        primary = self.reference.get((block, textures))
        if primary is not None and all(layer[1] == (0, 0, 16, 16) for layer in groups):
            return textures[0], primary, "mcpalettepicker"
        composed = None
        for texture, uv, color in groups:
            rendered = self.tile(texture, uv, color)
            if rendered is None:
                continue
            if composed is None:
                composed = rendered
            else:
                composed = Image.alpha_composite(composed, rendered.resize(composed.size, Image.Resampling.NEAREST))
        lab = rgba_to_oklab(composed) if composed else None
        return (textures[0], lab, "vanilla_model") if lab is not None else None

    @lru_cache(maxsize=16_384)
    def faces(self, block, model, x, y):
        variables, elements = self.model(model)
        planes = defaultdict(list)
        for element in elements:
            for local, face in element.get("faces", {}).items():
                texture = resolve_texture(face.get("texture"), variables)
                if not texture or self.open_texture(texture) is None:
                    continue
                area, depth, uv = shape_face(element, local)
                normal = world_normal(local, element, x, y)
                for outward, look in DIRECTIONS.items():
                    projection = dot(normal, look)
                    if area > 0 and projection > 1e-6:
                        score = round(area * projection, 5), depth
                        color = tint(block, texture) if face.get("tintindex", -1) >= 0 else None
                        planes[outward].append((score, (texture, tuple(face.get("uv", uv)), color)))
        found = {}
        for face, entries in planes.items():
            score = max(score for score, _ in entries)
            layers = tuple(layer for rank, layer in entries if rank == score)
            measured = self.measure(block, layers)
            if measured is not None:
                found[face] = score, measured
        return found

    def fallback(self, block, model_ids):
        short = block.split(":", 1)[1]
        if short in INVISIBLE:
            return None
        special = special_texture(short)
        candidates = [special] if special else []
        candidates.append(f"block/{short}")
        for model in model_ids:
            variables, _ = self.model(model)
            particle = resolve_texture(variables.get("particle"), variables)
            if particle is not None:
                candidates.append(particle)
        candidates.append(f"item/{short}")
        for value in candidates:
            texture = resource(value)
            color = tint(block, texture) if short == "water" else None
            image = self.tile(texture, None, color)
            lab = rgba_to_oklab(image) if image else None
            if lab is not None:
                return texture, lab, "vanilla_representative"
        return None


def compact(cases):
    """Drop a property only if every value represented by the block has the same result."""
    domains = defaultdict(set)
    indexed = {}
    for properties, face, rank, measurement in cases:
        selector = tuple(sorted(properties.items()))
        for prop, value in selector:
            domains[prop].add(value)
        key = selector, face
        if key not in indexed or indexed[key][0] < rank:
            indexed[key] = rank, measurement
    for prop, domain in sorted(domains.items()):
        if len(domain) < 2:
            continue
        groups = defaultdict(dict)
        for (selector, face), (_, measurement) in indexed.items():
            found = dict(selector)
            if prop not in found:
                continue
            value = found.pop(prop)
            groups[tuple(found.items()), face, measurement][value] = selector
        for (remaining, face, measurement), matches in groups.items():
            if domain != matches.keys():
                continue
            for selector in matches.values():
                del indexed[selector, face]
            indexed[remaining, face] = (0, 0), measurement
    rows = defaultdict(list)
    for (selector, face), (_, measurement) in indexed.items():
        rows[selector, measurement].append(face)
    return rows


def blockstate_files(assets):
    prefix = "assets/minecraft/blockstates/"
    return sorted(name for name in assets.names if name.startswith(prefix) and name.endswith(".json"))


def full_cube_state(assets, state):
    def all_choices_full_cube(models):
        if not isinstance(models, list):
            models = [models]
        return bool(models) and all(
            "model" in variant and variant.get("x", 0) % 90 == 0 and variant.get("y", 0) % 90 == 0
            and assets.full_cube_model(resource(variant["model"]))
            for variant in models
        )

    variants = state.get("variants", {})
    if variants:
        return all(all_choices_full_cube(models) for models in variants.values())
    # A multipart block needs a full shell that is present regardless of its properties.
    return any(not part.get("when") and all_choices_full_cube(part["apply"])
               for part in state.get("multipart", []))


def picker_rank(row, normal, full_cube, unrotated):
    block = row["id"].split(":", 1)[1]
    texture = row["texture"].rsplit("/", 1)[-1]
    owner = texture == block or texture.startswith(block + "_")
    properties = row["properties"]
    default_changes = sum(
        value != PICKER_DEFAULTS.get(key, "false") for key, value in properties.items()
        if key in PICKER_DEFAULTS or value in {"false", "true"}
    )
    # After the default or unrotated state, prefer showing the back, left, then right.
    relative = 0
    if normal in SIDE and properties.get("facing") in SIDE:
        clockwise = ("north", "east", "south", "west")
        relative = (clockwise.index(properties["facing"]) - clockwise.index(normal)) % 4
        relative = {2: 0, 1: 1, 3: 2, 0: 3}[relative]
    return (not full_cube, not owner, default_changes, not unrotated, relative,
            len(properties), row["id"], row["texture"], tuple(properties.items()))


def picker_groups(entries):
    return {
        normal: [[index for _, index in sorted(group)] for group in groups.values()]
        for normal, groups in entries.items()
    }


def build_full_cube_models(jar_path, destination, version):
    with ZipFile(jar_path) as jar:
        assets = Assets(jar, version)
        blocks = [
            resource(Path(path).stem) for path in blockstate_files(assets)
            if Path(path).stem not in INVISIBLE and full_cube_state(assets, assets.json(path))
        ]
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(json.dumps(blocks, indent=2) + "\n", encoding="utf-8", newline="\n")
    print(f"{version}: {len(blocks)} blocks with full cube models")


def build(jar_path, destination, picker, version):
    with ZipFile(jar_path) as jar:
        assets = Assets(jar, version)
        prefix = "assets/minecraft/blockstates/"
        files = blockstate_files(assets)
        output = []
        totals = Counter()
        source_blocks = defaultdict(set)
        representative = []
        unsupported = []
        partial = {}
        picker_entries = {normal: defaultdict(list) for normal in DIRECTIONS}
        for path in files:
            short = path.removeprefix(prefix).removesuffix(".json")
            block = resource(short)
            cases = []
            models_seen = []
            unrotated = set()
            state = assets.json(path)
            full_cube = full_cube_state(assets, state)
            for properties, models in state_models(state):
                for variant in models:
                    if "model" not in variant:
                        continue
                    model = resource(variant["model"])
                    if model not in models_seen:
                        models_seen.append(model)
                    x, y = variant.get("x", 0), variant.get("y", 0)
                    if not x and not y:
                        unrotated.add(frozenset(properties.items()))
                    for face, (rank, measurement) in assets.faces(block, model, x, y).items():
                        cases.append((properties, face, rank, measurement))
            if not cases:
                fallback = assets.fallback(block, models_seen)
                if fallback is None:
                    unsupported.append(short)
                    continue
                representative.append(short)
                cases = [({}, face, (0, 0), fallback) for face in DIRECTIONS]
            rows = compact(cases)
            missing = set(DIRECTIONS) - {face for faces in rows.values() for face in faces}
            if missing:
                partial[short] = sorted(missing)
            for (properties, (texture, lab, source)), faces in rows.items():
                faces.sort(key=list(DIRECTIONS).index)
                l, a, b = (round(channel, 5) for channel in lab)
                row = dict(id=block, texture=texture, face=faces, properties=dict(properties), l=l, a=a, b=b)
                identity = assets.picker_texture(texture)
                base_orientation = any(state >= set(properties) for state in unrotated)
                for normal in faces:
                    rank = picker_rank(row, normal, full_cube, base_orientation)
                    picker_entries[normal][identity].append((rank, len(output)))
                output.append(row)
                totals[source] += 1
                source_blocks[source].add(block)

    destination.parent.mkdir(parents=True, exist_ok=True)
    with destination.open("w", encoding="utf-8", newline="\n") as handle:
        handle.write("[\n" + ",\n".join("  " + json.dumps(row, separators=(",", ":")) for row in output) + "\n]\n")
    with picker.open("w", encoding="utf-8", newline="\n") as handle:
        groups = picker_groups(picker_entries)
        handle.write("{\n" + ",\n".join(
            f'  "{normal}":[\n' + ",\n".join("    " + json.dumps(group, separators=(",", ":")) for group in entries)
            + "\n  ]" for normal, entries in groups.items()
        ) + "\n}\n")
    digest = hashlib.sha256(jar_path.read_bytes()).hexdigest()
    summary = dict(version=version, jar_sha256=digest, vanilla_blockstates=len(files),
                   included=len(files)-len(unsupported), rows=len(output), by_source=dict(totals),
                   blocks_by_source={key: len(blocks) for key, blocks in source_blocks.items()},
                   representative=representative, missing_directions=partial, unsupported=unsupported)
    print(f"{version}: {summary['included']}/{len(files)} blocks, {len(output)} grouped face rows, "
          f"{len(representative)} renderer references, {len(unsupported)} unavailable")
    return summary


def client_jar(cache, version, offline):
    candidates = [
        cache / "fabric-loom" / version / "minecraft-client.jar",
        cache / "neoformruntime/artifacts" / f"minecraft_{version}_client.jar",
        cache / "forge_gradle/minecraft_repo/versions" / version / "client.jar",
        cache / "wands-pigments" / version / "client.jar",
    ]
    for candidate in candidates:
        if candidate.is_file():
            return candidate
    if offline:
        raise SystemExit(f"Missing vanilla client for {version} in {cache}. Run once online.")
    url = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
    with urlopen(url, timeout=60) as response:
        versions = json.load(response)["versions"]
    entry = next((item for item in versions if item["id"] == version), None)
    if entry is None:
        raise SystemExit(f"No vanilla client published for {version}")
    with urlopen(entry["url"], timeout=60) as response:
        client = json.load(response)["downloads"]["client"]
    target = candidates[-1]
    target.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=target.parent) as tmp:
        partial = Path(tmp) / "client.jar"
        with urlopen(client["url"], timeout=120) as response, partial.open("wb") as output:
            import shutil
            shutil.copyfileobj(response, output)
        if hashlib.sha1(partial.read_bytes()).hexdigest() != client["sha1"]:
            raise SystemExit(f"Downloaded client checksum mismatch for {version}")
        partial.replace(target)
    return target


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--clients", type=Path, help="Directory containing <version>/minecraft-client.jar")
    source.add_argument("--gradle-cache", type=Path, help="Gradle caches directory")
    parser.add_argument("--offline", action="store_true")
    parser.add_argument("--version", nargs="+")
    parser.add_argument("--project", type=Path, default=PROJECT)
    parser.add_argument("--full-cube-models-only", action="store_true",
                        help="Refresh the full-cube model lists without regenerating face colors")
    args = parser.parse_args()
    versions = args.version or sorted({path.parent.name.rsplit("-", 1)[0]
                                       for path in (args.project / "versions").glob("*/gradle.properties")})
    for version in versions:
        destination = (args.project / "src/resources_per_version" / version
                       / "resources/assets/wands/pigments")
        jar_path = (args.clients / version / "minecraft-client.jar" if args.clients
                    else client_jar(args.gradle_cache, version, args.offline))
        destination.mkdir(parents=True, exist_ok=True)
        with TemporaryDirectory(dir=destination.parent) as tmp:
            stage = Path(tmp)
            build_full_cube_models(jar_path, stage / "full_cube_models.json", version)
            if not args.full_cube_models_only:
                summary = build(jar_path, stage / "faces.json", stage / "picker.json", version)
                report = args.project / "tools/pigments/coverage" / f"{version}.json"
                report.parent.mkdir(parents=True, exist_ok=True)
                report.write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8", newline="\n")
            for output in stage.iterdir():
                output.replace(destination / output.name)
        for fn in (Assets.model, Assets.full_cube_model, Assets.open_texture, Assets.picker_texture,
                   Assets.tile, Assets.measure, Assets.faces):
            fn.cache_clear()


if __name__ == "__main__":
    main()
