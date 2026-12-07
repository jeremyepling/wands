# Survival camera regression

Use two disposable Minecraft 26.1.2 Fabric runs with Building Wands. Start each with its own game directory and a clean Classic Flat Creative save with commands enabled and structures disabled. Install the [lodge data pack](README.md#setup) in each save. In the second game's `config/wands.json`, set `"architects_camera_block_collision": false` while the client is closed. Leave the first game's config at its default.

## Set up the lane

Run these commands from inside the disposable world.

```mcfunction
/tp @s 22.5 -60 22.5
/function architects_camera:build
/function architects_camera:survival/build
/clear @s
/recipe give @s wands:architects_camera
/recipe give @s wands:camera_clear_lens
/recipe give @s wands:camera_grayscale_lens
/give @s minecraft:copper_ingot 6
/give @s minecraft:glass_pane 2
/give @s minecraft:oak_planks 2
/give @s minecraft:leather
/give @s minecraft:stick 2
/give @s minecraft:gray_dye
/give @s minecraft:amethyst_shard
/gamemode survival
```

Wait for **Architect's Camera Survival lane ready.** The yellow approach ends at a brick wall. Emerald blocks mark the far side. The lane also contains a chest, a crafting table, and a dirt block. Commands place the fixture and supply raw ingredients. Use the crafting table to produce the items. Use `/function architects_camera:survival/craft` to aim at the table. Select a hotbar slot without the camera before opening the table a second time.

## Survival camera and lenses

1. Without a camera, use right-click from the wall approach. The camera should stay closed. Craft a Clear lens and use it to craft an Architect’s Camera at the table. Put the camera in your offhand and use right-click from the wall approach. The camera should stay closed there too.
2. Equip the camera in your main hand and use right-click. The view should open with Clear optics. Press **L** with no lenses carried. Check that the view stays in color.
3. Press **Escape**. Craft a second Clear lens and use it to craft the Grayscale lens. Keep it in your inventory. Reopen with the camera in your main hand, then press **L**. The wall should become grayscale. Press **L** again to restore color. The default Clear view requires no item.
4. Repeat the lens check from a saved view. Exit with Escape, remove the Grayscale lens from your inventory, and reopen it. The view should use Clear optics, and **L** should leave it in color.

## Gameplay input while viewing

1. Put the camera in hotbar slot 1 and a distinct stack in slot 2. Keep a distinct item in the offhand. Run `/function architects_camera:survival/chest` and raise the camera. Right-click once to deploy a saved view. Press **Escape**, then tap **F6** to enter the saved view.
2. While looking through the saved view, right-click again. The chest must stay closed. Press **2**, **Q**, **F**, **E**, and **T** individually. The selected slot and both hands should stay the same, no item should drop, and neither inventory nor chat should open.
3. Press **Escape**. Right-click again with the camera still selected to check that the camera can be raised again. Exit, select the non-camera slot, and right-click. The chest should open. Close the chest and verify **E** opens inventory.
4. Run `/function architects_camera:survival/dirt`, select the camera, and raise and deploy a camera. Press **Escape**, tap **F6**, and hold attack for one second. The dirt should stay in place. Exit, select the non-camera hotbar slot, and hold attack again. The dirt should break.

## Wall collision and player anchor

In each run, use `/function architects_camera:survival/wall`, hold the camera in the main hand, raise it, and hold **W** for about one second. The default run should approach the brick wall and stop before entering it. With collision disabled, the camera should reach the far side. The player's physical position remains on the approach in both cases. After Escape, normal movement should work and the wall should still stop the player.

Finish with a Creative check in a disposable run. Carry only the camera, switch to Creative, raise it, and press **L**. Clear and Grayscale should remain available without lens items.
