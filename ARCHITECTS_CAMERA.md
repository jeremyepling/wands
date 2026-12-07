# Architect’s Camera

The Architect’s Camera is a Creative tool for Minecraft 26.1.2 Fabric and NeoForge. Find it in the Building Wands Creative tab or use `/give @s wands:architects_camera`.

| Action | Default control |
| --- | --- |
| Raise the handheld camera | Use the item in your main hand |
| Fly | Normal movement keys, jump to rise, sneak to descend |
| Adjust flight speed or zoom | Scroll in flight, Ctrl + scroll to zoom in flight, and scroll to zoom from a saved viewpoint |
| Save a viewpoint | Use while flying. The frame previews a tripod when the camera is within 2.4 blocks of a collision surface below, or a balloon in open air |
| Leave the detached view | Escape or tap F6 |
| Reopen or cycle views | Tap F6 to revisit the last view. Hold F6 and scroll through the plates, then release |
| Manage the current dimension’s cameras | Y opens the library while a view is active |
| Switch optics | L or the library’s Lens control |
| Capture or replace a plate | F8 from a saved view, or use Capture or Replace in the library |
| Quick compare | F9 toggles between Live and Plate |
| Split comparison | Select Split in the library and scroll to move the divider |

The library lets you rename or recolor a camera, resume flight, update a saved pose and field of view, delete the plate or camera, and change when the instruments are visible. Use **Fly**, move to the new position, then choose **Update** to change the saved pose. A captured plate keeps its own position, orientation, FOV, and aspect ratio. Plate and Split lock the live view to those values.

## Storage and permissions

Singleplayer stores a library under `wands-architects-camera` in the save directory. Multiplayer is opt-in. Set `allow_architects_camera_multiplayer` to `true` in the server’s Wands configuration before joining. The server sends a world ID on login using the existing Wands player-data channel. Each player’s remote-world library is private to their client, under `config/wands-camera/<world-id>/<player-id>`. Set `disable_architects_camera` to `true` to disable the tool.

The library holds up to 32 viewpoints per world. It stores one full-color PNG per viewpoint with a maximum edge of 1,280 pixels. Thumbnails use the same plates and load on demand. Camera models are local visual markers without block or entity persistence. The server continues to send chunks around the player’s character, and the detached view stops at unavailable client chunks and collision shapes.

## Rendering limits

Clear optics use the active Minecraft renderer. When Iris is running a shader pack, Grayscale falls back to Clear on both sides of the comparison. Shader pack effects such as depth of field, animated illumination, temporal jitter, or changing weather can still alter the comparison. At a different window aspect ratio, Split uses the plate’s original perspective for both halves and stretches them together to preserve alignment. Camera availability depends on which chunks the server is sending around the player.

See the [lodge fixture](tests/architects-camera/README.md) for a repeatable build and Paintbrush comparison.

## Verification

The 26.1.2 Fabric client completed the lodge workflow using the camera and Paintbrush controls. The before-and-after frames aligned across the split divider. A second launch reopened the last camera and its plate. A saved-view rotation and zoom check confirmed that updating the view leaves the plate's original framing available for comparison. A loopback Fabric server denied detached flight by default and allowed it after opt-in, with the camera stored on the client.

The workflow also completed on Sodium 0.9.2 and Iris 1.11.4 with Complementary Reimagined r5.10. With the shader pack disabled, grayscale worked with both mods present. The five-sample FPS checks covered a single lodge viewpoint at 1,440 × 900. The full library size and additional shader packs were outside those checks.

Both 26.1.2 packages built, and all eight Fabric unit tests passed. The NeoForge client was not part of the visual runs. The NeoForge unit suite's missing Minecraft `Player` class also reproduced on the unchanged Wands base.
