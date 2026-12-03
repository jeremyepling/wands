package net.nicguzzo.wands.items;

import net.nicguzzo.wands.WandsMod;

public final class PaintbrushItem extends WandItem {
    private PaintbrushItem(Properties properties) {
        super(WandTier.COPPER_WAND, WandsMod.config.copper_wand_limit, false, false, false, false, properties);
    }

    public static PaintbrushItem create() {
        Properties properties = new Properties().stacksTo(1).durability(WandsMod.config.copper_wand_durability);
        //?if >=1.21.11
        properties.setId(WandsMod.paintbrush_key);
        return new PaintbrushItem(properties);
    }
}
