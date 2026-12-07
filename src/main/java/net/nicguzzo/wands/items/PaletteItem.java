package net.nicguzzo.wands.items;

import net.minecraft.ChatFormatting;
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
        VERTICAL_GRADIENT("item.wands.vertical_gradient", "vertical_gradient");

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
        //Level level= ClientUtils.getClientLevelSafe();
        Level level= null;
        if (level == null) return;
    //? } else {
    
/*//? if >= 1.21.1 {
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext tooltipContext, List<Component> list, TooltipFlag tooltipFlag) {
        //Level level= ClientUtils.getClientLevelSafe();
        Level level= null;
        if (level == null) return;
//? } else {
    /^@Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> list, TooltipFlag tooltipFlag){
^///? }

*///? }
        //? if >= 1.21.11 {
        Consumer<Component> addLine = consumer;
        //? } else {
        
        /*Consumer<Component> addLine = list::add;
        
        *///? }

        CompoundTag tag = Compat.getTags(stack);
        Optional<ListTag> inventory = Compat.getList(tag,"Palette");//10 COMPOUND
        if(inventory.isPresent()) {
            int s = inventory.get().size();
            for (int i = 0; i < s; i++) {
                ItemStack stack2 = ItemStack.EMPTY;
                Optional<CompoundTag> block_ct=Compat.getCompound(tag,"Block");
                if (block_ct.isPresent()) {
                    Optional<ItemStack> is2 = Compat.ItemStack_read(block_ct.get(),level);
                    if (is2.isPresent()) {
                        stack2 = is2.get();
                    }
                }
                if (!stack2.isEmpty()) {
                    addLine.accept(Component.translatable(stack2.getItem().getDescriptionId()).withStyle(ChatFormatting.GREEN));
                }
            }
        }
        addLine.accept(Compat.translatable("key.wands.wand_mode").append(Compat.literal(": ")).append(getModeName(stack)).withStyle(ChatFormatting.GRAY));
        boolean rotate = Compat.getBoolean(tag,"rotate").orElse(false);
        addLine.accept(Compat.translatable("tooltip.wands.palette.rotate").append(Compat.literal(": " + (rotate ? "On" : "Off"))).withStyle(ChatFormatting.GRAY));
    }


    @Override
    public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
        //Level level= ClientUtils.getClientLevelSafe();
        Level level= null;
        if (level == null) return Optional.empty();
        SimpleContainer inv = getInventory(stack, level);
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty()) {
                items.add(s);
            }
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
            //? if >= 1.20.5 {
            CustomData.set(DataComponents.CUSTOM_DATA, stack, tag);
            //? }
        }
    }

    static public void toggleRotate(ItemStack stack) {
        if (stack != null && !stack.isEmpty()) {
            CompoundTag tag = Compat.getTags(stack);
            boolean rotate = Compat.getBoolean(tag,"rotate").orElse(false);
            tag.putBoolean("rotate", !rotate);
            //? if >= 1.20.5 {
            CustomData.set(DataComponents.CUSTOM_DATA, stack, tag);
            //? }
        }
    }

    static public void nextMode(ItemStack stack) {
        PaletteMode[] modes = PaletteMode.values();
        setMode(stack, modes[(getMode(stack).ordinal() + 1) % modes.length]);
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

    // Used by CycleToggle in PaletteScreen (needs direct set for bidirectional cycling and filtering)
    static public void setMode(ItemStack stack, PaletteMode mode) {
        if (stack != null && !stack.isEmpty()) {
            CompoundTag tag = Compat.getTags(stack);
            tag.putInt("mode", mode.ordinal());
            //? if >= 1.20.5 {
            CustomData.set(DataComponents.CUSTOM_DATA, stack, tag);
            //? }
        }
    }

    /** Open the palette menu for the player, checking mainhand then offhand. Returns true if a palette was found. */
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
            Compat.open_menu((ServerPlayer) player, palette, 1);
        }
        return palette != null;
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
            //? if >= 1.20.5 {
            CustomData.set(DataComponents.CUSTOM_DATA, stack, tag);
            //? }

        }
    }
}
