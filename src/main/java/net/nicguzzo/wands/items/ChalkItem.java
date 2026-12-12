package net.nicguzzo.wands.items;

import net.minecraft.world.item.Item;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.chalk.ConstructionGuideTool;

public final class ChalkItem extends Item implements ConstructionGuideTool {
    public static final int DURABILITY = 4096;

    private ChalkItem(Properties properties) {
        super(properties);
    }

    public static ChalkItem create() {
        Properties properties = new Properties().durability(DURABILITY);
        //?if >=1.21.11 {
        properties.setId(WandsMod.chalk_key);
        //?}
        return new ChalkItem(properties);
    }
}
