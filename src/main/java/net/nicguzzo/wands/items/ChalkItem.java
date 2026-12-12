package net.nicguzzo.wands.items;

//?if >=1.20.5 {
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomModelData;
//?}else{
/*import net.minecraft.nbt.CompoundTag;
*///?}
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.chalk.ChalkColor;
import net.nicguzzo.wands.chalk.ConstructionGuideTool;

//?if >=1.21.11 {
import java.util.ArrayList;
import java.util.List;
//?}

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

    public static ChalkColor color(ItemStack stack) {
        // The first custom model value is shared with the item renderer and survives
        // vanilla's conversion from integer custom model data to the modern float list.
        //?if >=1.21.11 {
        CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        Float color = data == null ? null : data.getFloat(0);
        return color == null ? ChalkColor.WHITE : ChalkColor.fromId((int) Math.floor(color));
        //?}else if >=1.20.5 {
        /*CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        return data == null ? ChalkColor.WHITE : ChalkColor.fromId(data.value());
        *///?}else{
        /*CompoundTag tag = stack.getTag();
        return tag == null ? ChalkColor.WHITE : ChalkColor.fromId(tag.getInt("CustomModelData"));
        *///?}
    }

    public static void setColor(ItemStack stack, ChalkColor color) {
        if (!(stack.getItem() instanceof ChalkItem) || color(stack) == color) return;
        //?if >=1.21.11 {
        CustomModelData data = stack.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY);
        List<Float> floats = new ArrayList<>(data.floats());
        if (floats.isEmpty()) floats.add((float) color.id());
        else floats.set(0, (float) color.id());
        if (color == ChalkColor.WHITE && floats.size() == 1
                && data.flags().isEmpty() && data.strings().isEmpty() && data.colors().isEmpty()) {
            stack.remove(DataComponents.CUSTOM_MODEL_DATA);
        } else {
            stack.set(DataComponents.CUSTOM_MODEL_DATA,
                    new CustomModelData(floats, data.flags(), data.strings(), data.colors()));
        }
        //?}else if >=1.20.5 {
        /*if (color == ChalkColor.WHITE) stack.remove(DataComponents.CUSTOM_MODEL_DATA);
        else stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(color.id()));
        *///?}else{
        /*if (color == ChalkColor.WHITE) stack.removeTagKey("CustomModelData");
        else stack.getOrCreateTag().putInt("CustomModelData", color.id());
        *///?}
    }
}
