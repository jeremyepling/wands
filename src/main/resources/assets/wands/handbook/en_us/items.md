# Items & Storage {#items}

Building Wands includes supporting items designed for complex survival and creative workflows.

- [Chalk](#chalk)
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

Hold Chalk in your main hand and right-click any block face to start. The first point sets the plane for the guide. Right-click to add corners. Aim at the first point and right-click to close the outline, then choose whether to **Extrude together** as one perimeter or **Extrude edge by edge** (press Esc to leave it open). Shift + right-click or {key:clear_wand} finishes an open guide. Aim at either end to resume it. Hold Alt to place without snapping.

Hold Alt and scroll to change the Chalk color. Middle-click an existing edge to sample its color. A new color applies to the next stroke, even in the middle of a drawing.

Left-click a guide to erase an edge. Shift + left-click erases the entire drawing. Use {key:wand_undo} to undo the latest edit.

Aim a Building Wand at a block carrying a chalk line to preview [Extrude](modes#extrude) outward from that face. Closed outlines set to **Extrude together** select the entire perimeter at once; open guides and outlines set to **Extrude edge by edge** select one edge. Right-click to lock the preview, scroll to adjust the distance, and right-click again to build. Setting the distance to one places a single row along the guide. Aim inside a closed outline with the Place action to fill it. Hold Ctrl to use your selected wand mode over a guide.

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
subtitle: Mix multiple blocks in Random, Sequential, or Gradient patterns.
```

Hold a {item:wands:palette} in your **offhand** while building with a wand. Press {key:palette_menu} to open the Palette inventory and add blocks; press {key:wand_palette_mode} to switch modes.

![Palette modes comparison](palette_modes.webp)

- **Random:** Picks randomly (add duplicate stacks to increase weight).
- **Sequential:** Cycles through slots in order.
- **Gradient:** Maps rows vertically by height (great for Fill, Sphere, Box, Rock, and vertical Lines).
- Press {key:cycle_palette} to quickly swap between palettes in your hotbar or shulker boxes!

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
