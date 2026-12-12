# Pigment face data

Building Wands ships one numeric face catalog per Minecraft release. Fabric, Forge and NeoForge builds on the same release use the same catalog. The 16 community color families include separate light and dark variants for gray, warm red, golden brown, turquoise, dusty pink and purple. Four additional studies use the same approach. Each palette records the builder, published palette title, individual source page, and block adaptations in [palettes.json](../../src/main/resources/assets/wands/pigments/palettes.json). The brush orders each combination by the measured lightness of the exposed face.

The generator reads the blockstates, model parents, texture aliases, element faces, UV regions and animation metadata from each local vanilla client JAR. It applies blockstate rotations to determine outward-facing normals and retains state properties when they affect the result. Equivalent normals share a record. Colors use alpha-weighted linear RGB converted to OKLab. Alpha and local UV crops preserve useful measurements for cutouts, slabs, stairs, plants and other partial models. A representative biome tint and animation frame provide a fixed reference where the live game varies.

The catalog includes rare, transparent, decorative, luminous, technical and irregularly shaped blocks. A renderer-only block can use a representative texture when the client JAR exposes its appearance outside normal model elements. Such references are listed separately in the coverage report and may not reproduce a custom face, a player skin, an entity-model pose or a block-entity animation exactly. Plant cards and other geometry may have no nonzero surface projected onto particular outward normals. The coverage report lists every such block and direction, along with blocks that have no stable visible reference.

The atlas, closest colors and automatic palettes suggest Survival materials among full blocks, stairs, slabs and trapdoors. The generator identifies cube exteriors in each release's vanilla models, including soft blocks such as powder snow, which players can place from a bucket. Use `generate_faces.py --full-cube-models-only` to rebuild just those lists. The runtime also recognizes full collision and selection shapes for blocks with custom renderers. Full-block workstations are eligible. The complete measured catalog remains available for sampling surfaces and reading saved swatches.

Review [survival_exclusions.json](../../src/main/resources/assets/wands/pigments/survival_exclusions.json) when adding a Minecraft release. Compare the vanilla `CreativeModeTabs` Operator Utilities entries and check unusual blocks for Survival acquisition through drops, crafting, loot, trades or an equivalent placement item. Infested blocks, budding amethyst and spawners are examples of blocks Survival players can find in the world without being able to collect them as building materials. Farmland and dirt paths require modifying a placed block. Model geometry and the existence of a Creative item alone do not establish Survival availability.

Each outward face has its own list of swatch groups in `picker.json`. A group references every measured entry with the same vanilla sprite pixels, including rotated states and different blocks that reuse an image. Animation sheets and playback metadata distinguish animated sprites. Full blocks and blocks that own the sprite come first, followed by default and unrotated states where available. For side faces with no default orientation available, the generator prefers the back, left and right in that order. The picker uses the first eligible entry in each group. The full face catalog still describes the exact state available to sampling and saved swatches.

## Sources

- The primary reference is Paulprints' MC Palette Picker. The checked-in projection contains 520 measurements of 410 block records from its Minecraft 26.3 data. Generation uses a reference measurement when the local model resolves the same complete texture layers at full UV. The original data blob is `0783e9301a31e222d26a958767850a9bb93ee751`. The MIT notice accompanies the imported measurements. [Pinned source data](https://github.com/paulprints/MCPalletePicker/blob/5e4c6cde24e11fd3f40b0bf5ffe34976b19c1efc/src/data/blocks.json) · [MIT license](../../src/main/resources/assets/wands/pigments/LICENSE-MCPalettePicker.txt)
- Pikacnu's MC Color Data publishes versioned block-level map colors at four brightness levels. Those values cannot distinguish a furnace front from its side or model UV crops, so the implementation checked the format without bundling its data. [Versioned data](https://github.com/Pikacnu/mc-color-data/blob/v1/1.21.7/blocks/data.min.json) · [MPL-2.0 license](https://github.com/Pikacnu/mc-color-data/blob/v1/LICENSE)
- HueBlocks shows an OKLab gradient workflow with texture-facing filters. Its default catalog excludes some cutout and biome-tinted textures. No license granting code or dataset reuse was located, so the implementation used it as a design reference. [Project README](https://github.com/1280px/hueblocks/blob/master/README.MD)

The generated JSON stores resource identifiers, state properties and numerical color measurements. Minecraft models and texture images remain in the local game installation.

## Surface studies and limitations

Four additional ramps record their references in [study_palettes.json](../../src/main/resources/assets/wands/pigments/study_palettes.json). Cast concrete and Graphite to chalk draw on cole00cole00's Weathered Brutalist and AilurusHush's Noir Walk. Dust and shale draws on obsesseddeer's Dripstone to Stone. Umber wash draws on a Hermitcraft community mud-brick experiment. Each is a Building Wands arrangement with its own entries. [Palettinator gallery](https://palettinator.com/palettes/trending) · [Dripstone to Stone](https://palettinator.com/palette/1554) · [Community mud-brick experiment](https://www.reddit.com/r/HermitCraft/comments/w9lqla/)

BdoubleO100's mountain-build texture breakdown and Calven's analysis of his building informed the visual review. The shipped ramps carry attribution only for documented references. [Build Texture Breakdown](https://www.youtube.com/watch?v=EHRCJM3hiZI) · [Calven's Builders Research](https://www.youtube.com/watch?v=P-OVm6othiM)

An exposed face anchors the brush's ramp. Matching uses Euclidean OKLab distance and prefers nearby colors within a narrow lightness band. When no published palette fits, the generated fallback also stays near the anchor's lightness. The editor ranks its ten alternatives by color distance alone.

The catalog measures vanilla assets. The game draws the installed textures, so resource packs can change how closely two faces appear to match. Vanilla placement still determines which candidate states can survive at the target. Redstone and other neighbor updates can change a placed block's appearance. An unmeasured face can still use an explicitly chosen material or weighted palette.

## Rebuild and check

Gradle checks the saved atlas before processing resources. Each game release has one generation task shared by its loaders. A new target, changed generator or reference data, or missing or modified output triggers a refresh. Commit the refreshed resources, coverage report and stamp so clean checkouts reuse them. Regeneration needs Python 3.11 or newer and Pillow (use `-PpigmentPython=/path/to/python` to select an interpreter). Gradle uses a cached vanilla client when available and can fetch the official client on an online build.

For a manual refresh, use the commands below. Pass the directory that contains each version's `minecraft-client.jar`, such as a populated Loom cache. The coverage report records the SHA-256 of each input. Use `--version 26.3` to refresh one release.

```powershell
python tools/pigments/generate_faces.py --clients "$env:USERPROFILE/.gradle/caches/fabric-loom"
python tools/pigments/check_faces.py
```

After building, pass the production JAR files to `check_faces.py --jars` to compare the packaged catalog, picker groups, Survival exclusions, library, studies and MIT notice with source.

The coverage report records generated rows, cataloged block IDs, representative renderer references and unavailable directions separately for every version. [Coverage report](coverage/)
