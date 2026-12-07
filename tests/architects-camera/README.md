# Architect’s Camera client fixture

For a separate check of Survival crafting, controls, and collision, use the [Survival camera regression](SURVIVAL.md).

Use this lodge in a disposable Minecraft 26.1.2 Fabric world with Building Wands. The data pack builds a sandstone and timber lodge with a deepslate roof, copper ridge and porch, two colors of window glass, a brick chimney, and a garden courtyard. The scene gives you roof and window details to inspect and a sandstone wall section to repaint.

## Setup

1. Launch the Wands development client from this checkout. In the shared Windows workspace, use the client lock.

   ```powershell
   & C:/code/minecraft/workspace/Invoke-MinecraftCheck.ps1 -Kind Client -Checkout (Get-Location).Path -Run {
       .\gradlew.bat :26.1.2-fabric:runClient
   }
   ```

2. Create a fresh Creative world with commands enabled. Choose the Classic Flat superflat preset and turn off Generate Structures. Open its save folder and copy the adjacent `pack` directory into `datapacks` as `architects-camera`.

   ```powershell
   Copy-Item -Recurse .\tests\architects-camera\pack '<save>\datapacks\architects-camera'
   ```

3. Enter the world and run these commands in the Overworld. The build clears the site and freezes time and weather for consistent comparison photographs.

   ```mcfunction
   /reload
   /tp @s 0.5 -60 28.5
   /function architects_camera:build
   /give @s wands:architects_camera
   /give @s wands:paintbrush
   /give @s minecraft:smooth_red_sandstone 64
   ```

   Wait for **Architect's Camera lodge ready.** The function checks the roof, two windows, the paint target, the garden path, and a lantern. Run it again to restore the scene between paint trials.

## Saved views

Start each view function from the player, then enter the Architect’s Camera and deploy from that pose. Enable Creative flight before going to the roof. Use the same window size and Clear lens for both sides of the paint comparison.

| View function | Frame and expected detail |
| --- | --- |
| `/function architects_camera:view/courtyard` | `Courtyard` shows the front and east walls, copper porch, and garden beds. |
| `/function architects_camera:view/roof` | `Roof` looks down across the front gable and west roof slope. The copper ridge and brick chimney should both be visible. |
| `/function architects_camera:view/windows` | `Windows` faces the east window bay of the front wall. The crosshair starts on smooth sandstone at `4 -57 15`, beside blue and yellow glass and a copper sill. |

Save all three views. Use the camera quick-switch and hold-to-select controls to visit each again and check that it returns to the same framing. Try the Grayscale lens on a second view, then switch back to the Clear Windows view for the comparison. Capture the unpainted Windows view as its reference, and leave the saved pose, lens, and window size in place.

## Paint comparison

1. Return to the player, use the Windows view function again, and equip the fresh Paintbrush in the main hand and smooth red sandstone in the offhand.
2. In Texture mode, right-click the targeted sandstone to lock its connected surface. Scroll to increase Amount to 100%, then right-click to apply. The beige stone around the right window should gain warm red sandstone while the glazing, timber and copper stay in place.
3. Reopen the saved Windows view and open comparison. The reference still shows the unpainted beige surround. The live scene shows the painted surround, with the window mullion and copper sill aligned. For evidence, capture the unpainted view as `windows-before.png`, the painted live view as `windows-after.png`, and the comparison as `windows-comparison.png`.

Check the surround and glass separately with `/execute if block 4 -57 15 minecraft:smooth_red_sandstone` and `/execute if block 5 -57 15 minecraft:light_blue_stained_glass_pane`.
