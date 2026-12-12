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

Hold Chalk in your main hand and right-click any block face to start. The first point sets the plane for the guide. Right-click to add corners. Aim at the first point and right-click to close the outline. Shift + right-click or {key:clear_wand} finishes an open guide. Aim at either end to resume it. Hold Alt to place without snapping.

Hold Alt and scroll to change the Chalk color. Middle-click an existing edge to sample its color. A new color applies to the next stroke, even in the middle of a drawing.

Left-click a guide to erase an edge. Shift + left-click erases the entire drawing. Use {key:wand_undo} to undo the latest edit.

Aim a Building Wand at a block carrying a chalk line to preview [Extrude](modes#extrude) outward from that face. Press {key:wand_orientation} before locking to toggle between a single edge and connected same-color edges on the same face and plane. Right-click to lock the preview, scroll to adjust the distance, and right-click again to build. Setting the distance to one places a single row along the guide. Aim inside a closed outline with the Place action to fill it. Hold Ctrl to use your selected wand mode over a guide.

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

Hold a {item:wands:palette} in your main hand and right-click a block face to sample its color and generate swatches. Press {key:palette_menu} or right-click the air to open the current Palette.

A blank Palette shows all blocks. Pick your first swatch to see similar blocks, or select a different swatch to change the color family. Close matches from the automatic swatches appear first. Use the arrows to browse the remaining matches or search by block name. Click a block or drag it onto the outline at the end of the swatch row.

Check **Inventory** to limit matches to usable blocks in your inventory, carried containers, and reachable storage networks linked to carried wands. On an Automatic Palette this also updates unedited suggestions for the sampled surface.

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

Press {key:palette_menu} with the Paintbrush to edit the live preview. The brush uses its own mix. A Palette or block in your offhand does not select paint colors.

Automatic matching starts with up to three blocks. At 144 selected blocks it expands to five when enough close matches are available. Each row shows the block and how many you need. Click a row to swap it, + to add a block, or - to remove one. You can keep one to five blocks.

When swapping, browse one grid of shades from light to dark. A white outline marks the selected block. Other hues start with the nearest colors. A checkmark means the block is already in your mix. Remove it from the mix before adding it to a different row. Search by name to choose from all eligible blocks.

Original matches right-click and scroll. Darker favors the darkest shade in the preview sooner. Choose a pattern, then use Shuffle to move the pattern around. Choose Use mix to keep your edits. Escape discards the draft. Reset clears a saved mix and restores automatic matching.

Use Pick Block (middle-click by default) to sample a block and open the sidebar. With a surface already selected, Pick Block adds another surface instead. Press {key:palette_menu} when you are ready to edit them together.

In Survival, the brush checks your inventory, carried shulker boxes and magic bags, and supported storage such as a linked AE2 network in wireless range. Painting checks the supply again and skips changes you cannot pay for.

The brush can target a visible surface from the same distance as Chalk (40 blocks by default). It outlines connected, exposed blocks of the same type on the targeted face. Right-click to lock that area and preview its new textures. You can look away while adjusting it. Scroll to adjust Amount in steps of 5%, then right-click to paint. Use {key:clear_wand} to cancel.

Right-click a new surface to sample its colors and start with Original, Patches and the default intensity for its size. Right-click a remembered face to restore its outline and settings. Your last 100 surfaces are saved with your player in this world, including your block choices, pattern, shuffle, tone and intensity. Shift + right-click scans the surface again.

Open Depth below the pattern to add recesses without changing your color mix. Flat leaves the surface alone. Subtle, Worn and Ruined aim for 5%, 12% and 25% of eligible positions. Shift-scroll on a locked texture preview adjusts depth by one point. Normal scrolling still adjusts color intensity.

Toggle stairs, walls or slabs. Auto matches each material. Click Auto to choose a specific block, or enable Similar colors for materials without a matching shape. Thin walls only get details with a solid back. Floors skip walls, and targeting the top of a stair roof follows its slope. Corners and unsafe positions can reduce coverage.

Use mix saves the preview settings for this surface. Right-click to paint. In Survival, bring all the shapes listed in the preview. A missing material stops the whole depth pass.

A fresh brush starts in Texture. Small walls, floors and ceilings start at 20% Amount. Larger walls start lower to keep the texture subtle.

Hold Alt and scroll to cycle the standard styles. Shadow darkens blocks beneath projecting beams or eaves. Runoff leaves trails under projecting edges. Ground Weathering follows nearby outdoor terrain. These wall treatments start at 35% Amount.

Ground Weathering mixes mossy and neutral blocks near outdoor soil, leaving much of the original wall visible. A few patches of glow lichen attach to open wall faces, with occasional vines under deep overhangs. In Survival, carry the planned blocks and growth items. Placed lichen emits light and vines can spread as usual.

Use {key:wand_mode} to switch to Rectangle for small accents or sections divided by a beam. Click two opposite corners on the same plane. Air, windows and framing keep their shape.

On a small wall, automatic Shadow and Gradient use tones close to the wall color. Larger walls gradually open up the full palette range.

Carry the appropriate mining tool in Survival.

Hold Shift and Alt while scrolling to choose advanced modes, including Random speckles, Organic Patches, Gradient and Organic Blend. Alt-scroll returns to the standard modes. Gradient uses the full extent of the locked surface along the chosen direction. Neighboring tones overlap in irregular patches. Choose Vertical Gradient or Horizontal Gradient in the sidebar. Amount controls how much of the surface the brush covers.

Use Organic Blend for broad patches of related tones on walls, floors or ceilings. After locking the surface, scroll to change patch size from 6 to 18 blocks. Shift-scroll changes blend strength in steps of 5%. Each new surface starts at 9 blocks and 35%.

In advanced wall treatments, lock the surface and scroll to change how far the effect reaches. Shift-scroll adjusts its strength.

Try these dark-to-light arrangements with the vanilla textures:

* Stone brick: cracked stone bricks, stone bricks and mossy stone bricks.
* Natural stone: tuff, cobblestone, andesite.
* Deepslate: deepslate tiles, deepslate bricks, polished deepslate.
* Brick: red terracotta, terracotta, bricks.
* Sandstone: sandstone, cut sandstone, smooth sandstone.
* Wood: dark oak, spruce, oak and birch planks.

To refine a textured wall, hold Shift and press {key:wand_mode} to include blocks already present in your saved brush mix. The brush still follows the exposed plane. Toggle it again for exact source matching.
