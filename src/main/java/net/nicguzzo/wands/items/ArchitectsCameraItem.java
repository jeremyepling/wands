//?if = 26.1.2 {
package net.nicguzzo.wands.items;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.nicguzzo.wands.chalk.ConstructionGuideTool;
import net.nicguzzo.wands.compat.RcId;

public final class ArchitectsCameraItem extends Item implements ConstructionGuideTool {
    public static final String NAME = "architects_camera";
    public static final RcId ID = RcId.fromNamespaceAndPath("wands", NAME);

    private ArchitectsCameraItem(Properties properties) {
        super(properties);
    }

    public static ArchitectsCameraItem create() {
        return new ArchitectsCameraItem(new Properties().stacksTo(1)
                .setId(ResourceKey.create(Registries.ITEM, ID.id())));
    }
}
//?}
