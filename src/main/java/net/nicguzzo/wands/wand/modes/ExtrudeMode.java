package net.nicguzzo.wands.wand.modes;

import net.nicguzzo.wands.wand.Wand;
import net.nicguzzo.wands.wand.WandMode;

/** Extrude has its own lock before it supplies a wall to the shared wand placement buffer. */
public final class ExtrudeMode extends WandMode {
    @Override
    public void place_in_buffer(Wand wand) {
        wand.block_buffer.reset();
    }
}
