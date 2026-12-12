package net.nicguzzo.wands.chalk;

import net.minecraft.world.entity.player.Player;

/** An item that shows its wielder's construction guides while selected in the main hand. */
public interface ConstructionGuideTool {
    static boolean showsGuides(Player player) {
        return player != null && player.getMainHandItem().getItem() instanceof ConstructionGuideTool;
    }
}
