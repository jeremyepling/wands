package net.nicguzzo.wands.items;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
//?if >= 1.21.11 {
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
//?}
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
//? if < 1.21.11 {

/*import net.minecraft.world.InteractionResultHolder;

*///? } else {
import net.minecraft.world.item.component.TooltipDisplay;
//? }
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
//? if >= 1.20.5 {
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
//? }
import net.minecraft.world.level.Level;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.utils.WandUtils;

import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

public class PaletteItem extends Item {
    private static final String SCOPED_OFFHAND = "PigmentScopedOffhand";

    public enum PaletteMode {
        RANDOM("item.wands.random", "random"),
        ROUND_ROBIN("item.wands.round_robin", "round_robin"),
        GRADIENT("item.wands.gradient", "gradient"),
        ORGANIC_PATCHES("item.wands.organic_patches", "organic_patches"),
        VERTICAL_GRADIENT("item.wands.gradient", "vertical_gradient");

        private final String labelKey;
        private final String helpKey;

        PaletteMode(String labelKey, String helpName) {
            this.labelKey = labelKey;
            this.helpKey = "tooltip.wands.palette.mode." + helpName + "_desc";
        }

        public Component label() { return Compat.translatable(labelKey); }
        public Component help() { return Compat.translatable(helpKey); }
    }

    /** Get the display name Component for the current palette mode */
    static public Component getModeName(ItemStack stack) {
        return getMode(stack).label();
    }

    public PaletteItem(Properties properties) {
        super(properties);
    }

    public static boolean scopedOffhand(ItemStack stack) {
        return stack.getItem() instanceof PaletteItem && Compat.getTags(stack).contains(SCOPED_OFFHAND);
    }

    public static void setScopedOffhand(ItemStack stack, boolean scoped) {
        CompoundTag data = Compat.getTags(stack);
        if (scoped) data.putBoolean(SCOPED_OFFHAND, true);
        else if (data.contains(SCOPED_OFFHAND)) data.remove(SCOPED_OFFHAND);
        else return;
        Compat.saveCustomData(stack, data);
    }

    @Override
    //?if >= 1.21.11 {
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
    //?} else {
    /*public void inventoryTick(ItemStack stack, Level level, Entity owner, int slot, boolean selected) {
        if (level.isClientSide()) return;
    *///?}
        if (!isAutomatic(stack) && !Compat.getTags(stack).contains("PaletteColors")) {
            var grid = getInventory(stack, level);
            var items = new ArrayList<ItemStack>();
            for (int i = 0; i < grid.getContainerSize(); i++) if (!grid.getItem(i).isEmpty()) items.add(grid.getItem(i));
            updateAppearance(stack, items, level);
        }
        if (owner instanceof Player player && player.getOffhandItem() != stack) {
            setScopedOffhand(stack, false);
        }
    }

    public static PaletteItem create(){
        return new PaletteItem(new Item.Properties().stacksTo(1)
                //?if >=1.21.11
                .setId(WandsMod.palette_key)
        );
    }

    //? if >= 1.21.11 {
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext tooltipContext, TooltipDisplay tooltipDisplay, Consumer<Component> consumer, TooltipFlag tooltipFlag) {
        consumer.accept(status(stack));
    //? } else {
    /*//? if >= 1.21.1 {
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
    //? } else {
    /^@Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
    ^///? }
        lines.add(status(stack));
    *///? }
    }

    private static Component status(ItemStack stack) {
        var source = Compat.getCompound(Compat.getTags(stack), "PigmentSource")
                .map(net.nicguzzo.wands.paint.PigmentPalette::read).orElse(null);
        var text = Compat.translatable(isAutomatic(stack) ? "palette.wands.automatic" : "palette.wands.saved")
                .append(" · ").append(getModeName(stack));
        if (source != null) text.append(" · ").append(net.nicguzzo.wands.paint.Pigments.state(source).getBlock().getName());
        return text.withStyle(ChatFormatting.GRAY);
    }

    @Override
    public boolean isFoil(ItemStack stack) { return isAutomatic(stack) || super.isFoil(stack); }

    public static boolean isAutomatic(ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof PaletteItem)) return false;
        CompoundTag tag = Compat.getTags(stack);
        return tag.contains("PaletteAutomatic") || !tag.contains("Palette") && !tag.contains("PigmentSource");
    }

    public static boolean horizontal(ItemStack stack) { return flag(stack, "PaletteHorizontal"); }
    public static boolean reversed(ItemStack stack) { return flag(stack, "PaletteReverse"); }
    private static boolean flag(ItemStack stack, String key) {
        return Compat.getBoolean(Compat.getTags(stack), key).orElse(false);
    }
    public static void setHorizontal(ItemStack stack, boolean value) { setFlag(stack, "PaletteHorizontal", value); }
    public static void setReverse(ItemStack stack, boolean value) { setFlag(stack, "PaletteReverse", value); }
    private static void setFlag(ItemStack stack, String key, boolean value) {
        var tag = Compat.getTags(stack);
        tag.putBoolean(key, value);
        Compat.saveCustomData(stack, tag);
    }

    public static java.util.function.Supplier<Level> tooltipLevel = () -> null;

    public static void updateAppearance(ItemStack stack, List<ItemStack> entries, Level level) {
        var colors = new ArrayList<Integer>();
        var tones = net.nicguzzo.wands.paint.PigmentPalette.tones(stack);
        for (int i = 0; i < Math.min(3, entries.size()); i++) {
            int index = entries.size() < 4 ? i : i * (entries.size() - 1) / 2;
            var state = net.minecraft.world.level.block.Block.byItem(entries.get(index).getItem()).defaultBlockState();
            var face = index < tones.size() ? tones.get(index)
                    : net.nicguzzo.wands.paint.Pigments.appearance(state, net.minecraft.core.Direction.NORTH);
            int rgb = face == null ? state.getMapColor(level, net.minecraft.core.BlockPos.ZERO).col
                    : net.nicguzzo.wands.paint.Pigments.rgb(face);
            colors.add(0xFF000000 | rgb);
        }
        var tag = Compat.getTags(stack);
        tag.putIntArray("PaletteColors", colors.stream().mapToInt(Integer::intValue).toArray());
        Compat.saveCustomData(stack, tag);
        //?if >=1.21.11 {
        var model = stack.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, net.minecraft.world.item.component.CustomModelData.EMPTY);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new net.minecraft.world.item.component.CustomModelData(
                java.util.List.of((float)colors.size()), model.flags(), model.strings(), colors));
        //?}
    }

    @Override
    public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
        Level level = tooltipLevel.get();
        if (level == null) return Optional.empty();
        SimpleContainer inv = getInventory(stack, level);
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack swatch = inv.getItem(i);
            if (!swatch.isEmpty()) items.add(swatch);
        }
        if (items.isEmpty()) return Optional.empty();
        return Optional.of(new PaletteTooltip(items));
    }

    static public PaletteMode getMode(ItemStack stack) {
        if (stack != null && !stack.isEmpty()) {
            CompoundTag tag = Compat.getTags(stack);
            int mode = Compat.getInt(tag,"mode").orElse(0);
            if (mode >= 0 && mode < PaletteMode.values().length)
                return PaletteMode.values()[mode];
        }
        return PaletteMode.RANDOM;
    }

    static public boolean getRotate(ItemStack stack) {
        if (stack != null && !stack.isEmpty()) {
            CompoundTag tag = Compat.getTags(stack);
            return Compat.getBoolean(tag,"rotate").orElse(false);
        }
        return false;
    }
    static public int getGradientHeight(ItemStack stack) {
        int v=0;
        if (stack != null && !stack.isEmpty()) {
            CompoundTag tag = Compat.getTags(stack);
            v=Compat.getInt(tag,"gradient_height").orElse(6);
        }
        if(v==0) {
            return 6;
        }else{
            return v;
        }
    }
    static public void setGradientHeight(ItemStack stack,int height) {
        if (stack != null && !stack.isEmpty()) {
            CompoundTag tag = Compat.getTags(stack);
            if(height>0) {
                tag.putInt("gradient_height", height);
            }else{
                tag.putInt("gradient_height", 1);
            }
            Compat.saveCustomData(stack, tag);
        }
    }

    static public void toggleRotate(ItemStack stack) {
        if (stack != null && !stack.isEmpty()) {
            CompoundTag tag = Compat.getTags(stack);
            boolean rotate = Compat.getBoolean(tag,"rotate").orElse(false);
            tag.putBoolean("rotate", !rotate);
            Compat.saveCustomData(stack, tag);
        }
    }

    static public void nextMode(ItemStack stack) {
        setPattern(stack, switch (getMode(stack)) {
            case RANDOM -> PaletteMode.ROUND_ROBIN;
            case ROUND_ROBIN -> PaletteMode.VERTICAL_GRADIENT;
            case GRADIENT, VERTICAL_GRADIENT -> PaletteMode.ORGANIC_PATCHES;
            case ORGANIC_PATCHES -> PaletteMode.RANDOM;
        });
    }

    public static void setPattern(ItemStack stack, PaletteMode pattern) {
        if (getMode(stack) == PaletteMode.GRADIENT) setFlag(stack, "PaletteHeightBands", true);
        if (pattern == PaletteMode.VERTICAL_GRADIENT && flag(stack, "PaletteHeightBands")) pattern = PaletteMode.GRADIENT;
        setMode(stack, pattern);
    }

    public static String getId(ItemStack stack) {
        return stack.getItem() instanceof PaletteItem
                ? Compat.getString(Compat.getTags(stack), "PaletteId").orElse("") : "";
    }

    public static String getOrCreateId(ItemStack stack) {
        if (!(stack.getItem() instanceof PaletteItem)) return "";
        String id = getId(stack);
        if (!id.isEmpty()) return id;
        CompoundTag tag = Compat.getTags(stack);
        id = UUID.randomUUID().toString();
        tag.putString("PaletteId", id);
        Compat.saveCustomData(stack, tag);
        return id;
    }

    static public void setMode(ItemStack stack, PaletteMode mode) {
        if (stack != null && !stack.isEmpty()) {
            CompoundTag tag = Compat.getTags(stack);
            tag.putInt("mode", mode.ordinal());
            Compat.saveCustomData(stack, tag);
        }
    }

    /** Open the palette menu for the player, checking mainhand then offhand. Returns true if a palette was found. */
    public static Component gradientCaption(ItemStack palette, List<ItemStack> entries, Direction face) {
        if (entries.isEmpty()) return Compat.literal("");
        boolean reverse = PaletteItem.reversed(palette);
        var axis = net.nicguzzo.wands.paint.PaintMaterials.gradientAxis(face, PaletteItem.horizontal(palette));
        return Compat.translatable("palette.wands.direction." + axis.getSerializedName()).append(" · ")
                .append(entries.get(reverse ? entries.size()-1 : 0).getHoverName()).append(" → ")
                .append(entries.get(reverse ? 0 : entries.size()-1).getHoverName());
    }

    public static boolean openPaletteMenu(Player player) {
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        ItemStack palette = null;
        if (main.getItem() instanceof PaletteItem) {
            palette = main;
        } else if (off.getItem() instanceof PaletteItem) {
            palette = off;
        }
        if (palette != null && player instanceof ServerPlayer) {
            net.nicguzzo.wands.menues.PhysicalPaletteEditor.open((ServerPlayer) player, palette, null);
        }
        return palette != null;
    }

    @Override
    public InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context) {
        if (context.getHand() != InteractionHand.MAIN_HAND || context.getPlayer() == null) return InteractionResult.PASS;
        var state = context.getLevel().getBlockState(context.getClickedPos());
        var face = net.nicguzzo.wands.paint.Pigments.appearance(state, context.getClickedFace());
        if (face == null) return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer player)
            net.nicguzzo.wands.menues.PhysicalPaletteEditor.open(player, context.getItemInHand(), face);
        return InteractionResult.SUCCESS;
    }

    @Override
//? if >= 1.21.11 {
    public InteractionResult use(Level world, Player player, InteractionHand interactionHand) {
        if (interactionHand==InteractionHand.MAIN_HAND && openPaletteMenu(player)) {
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.FAIL;
    }
//? } else {

    /*public @NotNull InteractionResultHolder<ItemStack> use(Level world, Player player, InteractionHand interactionHand) {
        ItemStack stack = player.getItemInHand(interactionHand);
        if (interactionHand==InteractionHand.MAIN_HAND && openPaletteMenu(player)) {
            return InteractionResultHolder.success(stack);
        }
        return InteractionResultHolder.fail(stack);
    }

*///? }

    public static SimpleContainer getInventory(ItemStack stack,Level level) {
        SimpleContainer inventory = new SimpleContainer(27*2);
        //Level level = Minecraft.getInstance().level;
        if (level == null) return inventory;
        CompoundTag tag = Compat.getTags(stack);
        Optional<ListTag> inventory_tag = Compat.getList(tag,"Palette");
        if(inventory_tag.isPresent()) {
            for (int i = 0; i < inventory_tag.get().size(); i++) {
                if (!(inventory_tag.get().get(i) instanceof CompoundTag slot_tag)) continue;
                if (slot_tag.contains("Slot") && slot_tag.contains("Block") && Compat.getInt(slot_tag,"Slot").isPresent()) {
                    int slot = Compat.getInt(slot_tag,"Slot").get();
                    if (slot < 0 || slot >= inventory.getContainerSize()
                            || !(slot_tag.get("Block") instanceof CompoundTag ctag)) continue;
                    Optional<ItemStack> is= Compat.ItemStack_read(ctag, level);

                    if (is.isPresent()) {
                        inventory.setItem(slot, is.get());
                    }
                }
            }
        } else if (!tag.contains("Palette")) {
            // Early pigment palettes stored their ordered faces without a separate slot list.
            var tones = net.nicguzzo.wands.paint.PigmentPalette.tones(stack);
            for (int i = 0; i < tones.size(); i++) {
                inventory.setItem(i, new ItemStack(net.nicguzzo.wands.paint.Pigments.state(tones.get(i)).getBlock()));
            }
        }
        return inventory;
    }

    public static void setInventory(ItemStack stack, SimpleContainer inventory,Level level) {
        if (level != null) {
            CompoundTag tag = Compat.getTags(stack);
            ListTag inventory_tag = Compat.getList(tag,"Palette").orElse(new ListTag());
            inventory_tag.clear();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                if (!inventory.getItem(i).isEmpty()) {
                    Tag item_tag = Compat.ItemStack_save(inventory.getItem(i), level);
                    CompoundTag slot_tag = new CompoundTag();
                    slot_tag.putInt("Slot", i);
                    slot_tag.put("Block", item_tag);
                    inventory_tag.add(slot_tag);
                }
            }
            tag.put("Palette", inventory_tag);
            Compat.saveCustomData(stack, tag);

        }
    }
}
