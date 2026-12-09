# Extrude {#extrude}

Build outward from a Chalk edge or connected same-color Chalk edges. Floor guides build upward, wall guides build away from the wall, and ceiling guides build downward.

1. Aim your wand at a block carrying a Chalk line. Extrude previews a single edge by default. Use the wand’s normal offhand block, bag, or palette to choose material.
2. Before locking, press {key:wand_orientation} to toggle between **Single edge** and **Connected edges**. Connected scope follows touching same-color edges on the same face and plane—including across drawings, open outlines, shared endpoints, and T-joins—and stops at color changes, gaps, plain crossings, and other faces or planes.
3. Right-click to lock the preview. Walk around to inspect it.
4. Scroll to change the height or depth. Right-click again to build, or use {key:clear_wand} to cancel.

The wand remembers the extrusion distance and last building material, while scope resets to Single edge when finished, canceled, or switching tools. Green outlines mark matching blocks, and crossed orange outlines mark obstructions. You can confirm from anywhere while the site is loaded. Build again when the extrusion exceeds the placement limit.

Aim away before locking to return to your selected mode. You can also choose Extrude from {key:wand_mode} to target an edge on a partially built extrusion.
