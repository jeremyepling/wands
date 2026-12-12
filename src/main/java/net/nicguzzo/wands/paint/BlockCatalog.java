package net.nicguzzo.wands.paint;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;

import java.util.Comparator;
import java.util.List;
import java.util.stream.StreamSupport;

/** Registry order for block pickers and inventory queries. */
public final class BlockCatalog {
    private BlockCatalog() {}

    public static final List<Item> ITEMS = StreamSupport.stream(BuiltInRegistries.ITEM.spliterator(), false)
            .filter(BlockItem.class::isInstance)
            .sorted(Comparator.comparing(item -> BuiltInRegistries.ITEM.getKey(item).toString())).toList();
}
