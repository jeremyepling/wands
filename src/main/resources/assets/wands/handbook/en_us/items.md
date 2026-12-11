# Items & Storage {#items}

Building Wands includes supporting items designed for complex survival and creative workflows.

- [Chalk](#chalk)
- [Paintbrush](#paintbrush)
- [Palette](#palette) — multi-block patterns & vertical gradients
- [Blueprints](#blueprints) — save, share, and remap copied builds
- [Magic Bags & Shulkers](#magic-bags) — portable bulk storage

---

## Chalk {#chalk}

```spotlight
item: wands:chalk
title: Chalk
subtitle: Sketch level foundations, paths, and walls directly in the world.
```

Hold Chalk in your main hand and right-click a surface to start. Right-click to add corners. Aim at the first point and right-click to close the outline. Shift + right-click or {key:clear_wand} finishes an open guide. Aim at either end to resume it. Hold Alt to place without snapping.

Hold Alt and scroll to change the Chalk color. Middle-click an existing edge to sample its color. A new color applies to the next stroke, even in the middle of a drawing.

Left-click a guide to erase an edge. Shift + left-click erases the entire drawing. Use {key:wand_undo} to undo the latest edit.

Aim a Building Wand at a block carrying a chalk line to preview a wall in [Extrude](modes#extrude). Right-click to lock the wall, scroll to adjust its height, and right-click again to build. A height of one builds a foundation line. Aim inside a closed outline with the Place action to fill it. Hold Ctrl to use your selected wand mode over a guide.

Each committed stroke uses one of Chalk’s 4,096 durability points in Survival. Your private guides stay saved when you switch tools. Only Chalk and compatible building tools show them.

```recipe
id: wands:chalk
title: Chalk Recipe
```

---

## Palette {#palette}

```spotlight
item: wands:palette
title: Palette
subtitle: Sample and save block combinations for building or painting.
```

Hold a {item:wands:palette} in your main hand and right-click a block face to suggest swatches from its colors. **Inventory only** draws suggestions from usable stock in your inventory, carried containers, and reachable networks linked to carried wands. Uncheck it to suggest from the full atlas. Press {key:palette_menu} or right-click the air to open the current palette.

Use **Inventory** to move real stacks or search available stock. Use **All Blocks** to search the full block list. Click a search result to add it as a swatch. You can also pick up a block and click **Add block** to add a swatch, or click a swatch to replace it. Hover over a swatch to see how many blocks you can use.

The sparkle identifies an **Automatic** Palette. It keeps the last sample you chose, and its history lets you return to a recent sample. **Save as New Palette** creates a separate item with the chosen swatches and placement settings. Saved items show their swatch colors in the hotbar. Hover over a Palette in your inventory to see its blocks. Edit a saved Palette and choose **Save** to update it, or save a separate copy. Swatches are material choices. The wand still draws blocks from your supplies when building.

Hold the Palette in your offhand while using a wand. Press {key:wand_palette_mode} to cycle patterns or {key:cycle_palette} to swap between carried palettes.

- **Random** picks a material for each block.
- **Sequential** repeats the swatches in order.
- **Organic Patches** groups materials in clusters that can continue across nearby builds.
- **Vertical gradient** and **Horizontal gradient** blend neighboring swatches across the selected area. Horizontal follows the face where you start on a wall and runs west to east on a floor. Click the reverse icon to swap the ends. Older row-based gradient palettes open with their saved height bands.

```recipe
id: wands:palette
title: Palette Recipe
```

---

## Blueprints {#blueprints}

```spotlight
item: wands:blueprint
title: Blueprint
subtitle: Save copied structures as reusable items with live block swapping.
```

![Blueprint workflow](blueprint_workflow.webp)

1. Copy a structure with [Copy Mode](modes#copy).
2. Right-click a {item:wands:blueprint} (or press **Shift** + {key:blueprint}) to name it and click **Save Copy**.
3. Inside the Blueprint menu, inspect block counts and drop replacement blocks into any row to swap materials before pasting!

### Quick Blueprint Controls
- **Tap** {key:blueprint}: Cycle active blueprint (includes blueprints inside shulker boxes!)
- **Hold** {key:blueprint}: Open the visual Blueprint Carousel
- **Shift** + {key:blueprint}: Open the Blueprint Selector screen

> **Incremental Pinned Pasting:** If a blueprint exceeds your wand's block limit, pin it with {key:pin} and click repeatedly — Paste skips already-placed blocks automatically!

```recipe
id: wands:blueprint
title: Blueprint Recipe
```

---

## Magic Bags & Shulkers {#magic-bags}

**Magic Bags** and vanilla **Shulker Boxes** integrate seamlessly with wands:

- **Building:** Wands automatically pull matching blocks from shulker boxes and magic bags in your inventory.
- **Mining:** Mined drops route automatically into your bags/shulkers instead of filling your inventory.
- **Offhand Priority:** A bag or shulker in your offhand is checked first.

| Bag | Capacity | Core Item |
|---|---|---|
| Tier 1 | ~17,280 | Ender Pearl |
| Tier 2 | ~172,800 | Eye of Ender |
| Tier 3 | Unlimited | Nether Star |

```recipe
id: wands:magic_bag_1
title: Magic Bag Tier 1
```

```recipe
id: wands:magic_bag_2
title: Magic Bag Tier 2
```

```recipe
id: wands:magic_bag_3
title: Magic Bag Tier 3
```

## Paintbrush {#paintbrush}

```spotlight
item: wands:paintbrush
title: Paintbrush
subtitle: Refinish walls, floors and ceilings.
```

```recipe
id: wands:paintbrush
title: Paintbrush Recipe
```

Equip a fresh brush and aim at a wall with your offhand empty. The brush builds a palette around the color of the face you see. Aim at the top of a block to use its floor color. For an explicit material, hold a replacement block or a Palette in your offhand.

Press {key:palette_menu} to inspect the tones. Select a tone to see its ten closest face colors, or open the atlas to browse by hue, from dark to light. Suggestions include full blocks (including workstations), stairs, slabs and trapdoors. Click an atlas face to replace the selected tone, then save your palette.

With the brush in hand, use Pick Block (middle-click by default) or Shift + {key:palette_menu} to open the brush editor. Choose Automatic for built-in colors matched to each surface, or choose a personal palette from your inventory. Equipping a palette in your offhand temporarily overrides the brush's choice. With the wall locked, editing a swatch updates the preview. Choose **Preview on Wall** to walk around and inspect your edits. Reopen the editor to adjust the tones or save them to a palette before painting. Escape discards edits made since your last preview. Press {key:clear_wand} outside the editor to clear the wall and its draft.

In Survival, the Automatic editor marks each swatch with a plus when material is available and a minus when it is missing. Hover over a swatch to see its count. The brush checks your inventory, carried shulker boxes and magic bags, and supported storage such as a linked AE2 network in wireless range. Painting checks the supply again and skips changes you cannot pay for.

Automatic Texture starts with up to three close colors. Expand the swatch window to allow more of the palette on the wall. Amount controls how much of the wall receives texture.

The brush can target a visible surface from the same distance as Chalk (40 blocks by default). It outlines connected, exposed blocks of the same type on the targeted face. Right-click to lock that area and preview its new textures. You can look away while adjusting it. Scroll to adjust Amount in steps of 5%, then right-click to paint. Use {key:clear_wand} to cancel.

Aim at the same face of your last surface and right-click to reuse its outline, even after painting it with several materials. Shift + right-click finds a fresh surface from the block under your crosshair.

The atlas heading shows which face you sampled. A barrel lid can turn to face a wall. A smithing table's bottom can only face down, so aim at a ceiling from below to choose that texture. When painting another side with a saved palette, the brush skips swatches it cannot turn toward that side.

A fresh brush starts in Texture. Small walls, floors and ceilings start at 20% Amount. Larger walls start lower to keep the texture subtle. Once you adjust Amount on a locked surface, the brush remembers your setting for later surfaces.

Hold Alt and scroll to cycle the standard styles. Shadow darkens blocks beneath projecting beams or eaves. Runoff leaves trails under projecting edges. Ground Weathering follows nearby outdoor terrain. These wall treatments start at 35% Amount.

Ground Weathering mixes mossy and neutral blocks near outdoor soil, leaving much of the original wall visible. A few patches of glow lichen attach to open wall faces, with occasional vines under deep overhangs. A chosen block or Palette sets the pigment materials. In Survival, carry the planned blocks and growth items. Placed lichen emits light and vines can spread as usual.

Use {key:wand_mode} to switch to Rectangle for small accents or sections divided by a beam. Click two opposite corners on the same plane. Air, windows and framing keep their shape.

On a small wall, automatic Shadow and Gradient use tones close to the wall color. Larger walls gradually open up the full palette range. A hand-picked palette keeps its chosen range.

Press {key:cycle_palette} to choose a carried palette for this brush. Press {key:palette_menu} to edit that palette. To change to a single material, equip the replacement block in your offhand.

Carry the appropriate mining tool in Survival or select specific tool slots with {key:wand_menu}.

Hold Shift and Alt while scrolling to choose advanced modes, including Random speckles, Organic Patches, Gradient and Organic Blend. Alt-scroll returns to the standard modes. Gradient uses the full extent of the locked surface along the chosen direction. Neighboring tones overlap in irregular patches, and larger weights give a material more room. Set the direction and swatch order in the Palette editor. Amount controls how much of the surface the brush covers.

Use Organic Blend for broad patches of related tones on walls, floors or ceilings. After locking the surface, scroll to change patch size from 6 to 18 blocks. Shift-scroll changes blend strength in steps of 5%. Each brush starts at 9 blocks and 35% and remembers both settings.

In advanced wall treatments, lock the surface and scroll to change how far the effect reaches. Shift-scroll adjusts its strength.

Arrange the palette from dark to light, reading across each row. Include the wall's original block where it belongs in that order. If it is absent, the brush treats it as lighter than the listed tones. The bottom-right slot can hold an optional accent for runoff and ground weathering. The brush reads the same order on the server, including when players use different resource packs.

Try these dark-to-light arrangements with the vanilla textures:

* Stone brick: cracked stone bricks, stone bricks. Put mossy stone bricks in the accent slot.
* Natural stone: tuff, cobblestone, andesite.
* Deepslate: deepslate tiles, deepslate bricks, polished deepslate.
* Brick: red terracotta, terracotta, bricks.
* Sandstone: sandstone, cut sandstone, smooth sandstone.
* Wood: dark oak, spruce, oak and birch planks.

To refine a textured wall, hold Shift and press {key:wand_mode} to include blocks already present in your palette. The brush still follows the exposed plane. Toggle it again for exact source matching.
