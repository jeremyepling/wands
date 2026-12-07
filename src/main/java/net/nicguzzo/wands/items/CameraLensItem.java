//?if = 26.1.2 {
package net.nicguzzo.wands.items;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.compat.RcId;

public final class CameraLensItem extends Item {
    public static final String CLEAR = "camera_clear_lens";
    public static final String GRAYSCALE = "camera_grayscale_lens";
    public static final RcId CLEAR_ID = RcId.fromNamespaceAndPath("wands", CLEAR);
    public static final RcId GRAYSCALE_ID = RcId.fromNamespaceAndPath("wands", GRAYSCALE);
    private static final ResourceKey<Item> GRAYSCALE_KEY = key(GRAYSCALE_ID);

    private CameraLensItem(Properties properties) {
        super(properties);
    }

    public static CameraLensItem create(RcId id) {
        return new CameraLensItem(new Properties().stacksTo(16).setId(key(id)));
    }

    public static boolean isGrayscale(ItemStack stack) {
        return stack.typeHolder().is(GRAYSCALE_KEY);
    }

    private static ResourceKey<Item> key(RcId id) {
        return ResourceKey.create(Registries.ITEM, id.id());
    }
}
//?}
