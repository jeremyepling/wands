# Architect’s Camera

The Architect’s Camera works in Survival and Creative on Minecraft 26.1.2 Fabric and NeoForge. Hold the camera in your main hand to enter or reopen a view in Survival. Creative players can find the camera and both lenses in the Building Wands tab.

## Crafting

- **Clear lens** takes two copper ingots and a glass pane in one row, with the pane in the middle.
- **Architect’s Camera** takes a clear lens between two copper ingots in the top row, leather between two planks in the middle row, and sticks in the bottom corners.
- **Grayscale lens** takes a clear lens, gray dye, and an amethyst shard in any order.

Each recipe yields one item. The camera uses the clear lens as its built-in optic. Carry the grayscale lens anywhere in your inventory to switch to it in Survival. Switching lenses or taking photos keeps the lens intact. Creative players can switch optics with the camera alone.

| Action | Default control |
| --- | --- |
| Raise the handheld camera | Use the item in your main hand |
| Fly | Normal movement keys, jump to rise, sneak to descend |
| Adjust flight speed or zoom | Scroll in flight, Ctrl + scroll to zoom in flight, and scroll to zoom from a saved viewpoint |
| Save a viewpoint | Use while flying. The frame previews a tripod when the camera is within 2.4 blocks of a collision surface below, or a balloon in open air |
| Leave the detached view | Escape or tap F6. Taking damage also returns you to your player |
| Reopen or cycle views | Tap F6 to revisit the last view. Hold F6 and scroll through the plates, then release |
| Manage the current dimension’s cameras | Y opens the library while a view is active |
| Switch optics | L or the library’s Lens control |
| Capture or replace a plate | F8 from a saved view, or use Capture or Replace in the library |
| Quick compare | F9 toggles between Live and Plate |
| Split comparison | Select Split in the library and scroll to move the divider |

The library lets you rename or recolor a camera, resume flight, update a saved pose and field of view, delete the plate or camera, and change when the instruments are visible. Use **Fly**, move to the new position, then choose **Update** to change the saved pose. A captured plate keeps its own position, orientation, FOV, and aspect ratio. Plate and Split lock the live view to those values.

## Storage and permissions

Singleplayer stores a library under `wands-architects-camera` in the save directory. Multiplayer is opt-in. Set `allow_architects_camera_multiplayer` to `true` in the server’s Wands configuration before joining. The server sends a world ID on login using the existing Wands player-data channel. Each player’s remote-world library is private to their client, under `config/wands-camera/<world-id>/<player-id>`. Set `disable_architects_camera` to `true` to disable the tool.

The library holds up to 32 viewpoints per world. It stores one full-color PNG per viewpoint with a maximum edge of 1,280 pixels. Thumbnails use the same plates and load on demand. Camera models are local visual markers without block or entity persistence. The server continues to send chunks around the player’s character. Detached flight stays within the world border, build height and chunks the client has already received. With the game or server stopped, set `architects_camera_block_collision` to `false` in `config/wands.json` to let the camera pass through solid blocks. The default is `true`. For multiplayer, the server's setting applies on join.

Camera Mode leaves the player at the original viewpoint with neutral movement input. It blocks player input for combat, mining, placing and using blocks, entity interactions, inventory, dropping and swapping items, and opening gameplay chat or menus. Deploying a viewpoint only saves a camera marker. The player's body remains subject to gravity, mobs and other world effects. Turning collision off exposes views through walls into received chunks, so multiplayer operators may want to keep collision enabled or leave the complete feature disabled for worlds with hidden builds.

## Rendering limits

Clear optics use the active Minecraft renderer. When Iris is running a shader pack, Grayscale falls back to Clear on both sides of the comparison. Shader pack effects such as depth of field, animated illumination, temporal jitter, or changing weather can still alter the comparison. At a different window aspect ratio, Split uses the plate’s original perspective for both halves and stretches them together to preserve alignment. Camera availability depends on which chunks the server is sending around the player.

See the [lodge fixture](tests/architects-camera/README.md) for a repeatable build and Paintbrush comparison and the [Survival fixture](tests/architects-camera/SURVIVAL.md) for crafting, input and wall collision checks.

## Verification

The Survival fixture crafted all three items at a real table and verified that switching lenses keeps the grayscale lens in inventory. It also checked action suppression, Escape recovery, and both collision settings. A dedicated Fabric Survival server confirmed opt-in, overrode the client's opposing collision setting, and returned the player to normal view on damage or loss of the camera.

The 26.1.2 Fabric client completed the lodge workflow using the camera and Paintbrush controls. The before-and-after frames aligned across the split divider. A second launch reopened the last camera and its plate. A saved-view rotation and zoom check confirmed that updating the view leaves the plate's original framing available for comparison. A loopback Fabric server denied detached flight by default and allowed it after opt-in, with the camera stored on the client.

The workflow also completed on Sodium 0.9.2 and Iris 1.11.4 with Complementary Reimagined r5.10. With the shader pack disabled, grayscale worked with both mods present. The five-sample FPS checks covered a single lodge viewpoint at 1,440 × 900. The full library size and additional shader packs were outside those checks.

Both 26.1.2 packages built, and all eight Fabric unit tests passed. The NeoForge client was not part of the visual runs. The NeoForge unit suite's missing Minecraft `Player` class also reproduced on the unchanged Wands base.
