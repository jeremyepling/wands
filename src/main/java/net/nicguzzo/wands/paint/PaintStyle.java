package net.nicguzzo.wands.paint;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.compat.Compat;
import net.nicguzzo.wands.items.PaletteItem;

public enum PaintStyle {
    RANDOM(0), PATCHES(0), GRADIENT(0), SHADOW(3), RUNOFF(5), GROUND(3), ORGANIC_BLEND(0), TEXTURE(0);

    private static final String SIMPLE = "PaintSimpleStyle";
    private static final String EFFECT = "PaintEffect";
    private static final int RETIRED_TEXTURE_STYLE = 8;
    private static final PaintStyle[] SIMPLE_STYLES = {TEXTURE, SHADOW, RUNOFF, GROUND};

    private final int defaultReach;
    PaintStyle(int defaultReach) { this.defaultReach = defaultReach; }

    public boolean architectural() { return defaultReach > 0; }
    public boolean usesGeometry(Direction face) {
        return architectural() && face.getAxis() != Direction.Axis.Y;
    }
    public boolean requiresWall() { return this == GRADIENT || architectural(); }
    public boolean hasStrength() { return this == ORGANIC_BLEND || architectural(); }

    public boolean simple(ItemStack brush) {
        return this == TEXTURE || Compat.getInt(Compat.getTags(brush), SIMPLE).orElse(-1) == ordinal();
    }

    public static PaintStyle current(Player player, ItemStack brush) {
        return current(brush, PaintMaterials.palette(player, brush));
    }

    public static PaintStyle current(ItemStack brush, ItemStack source) {
        var data = Compat.getTags(brush);
        int simple = Compat.getInt(data, SIMPLE).orElse(-1);
        if (simple == RETIRED_TEXTURE_STYLE) return TEXTURE;
        for (PaintStyle style : SIMPLE_STYLES) {
            if (simple == style.ordinal()) return style;
        }
        int effect = Compat.getInt(data, EFFECT).orElse(-1);
        if (effect == RETIRED_TEXTURE_STYLE) return TEXTURE;
        if (effect >= SHADOW.ordinal() && effect <= ORGANIC_BLEND.ordinal()) return values()[effect];
        if (source.getItem() instanceof PaletteItem) return values()[PaintMaterials.distribution(brush, source).ordinal()];
        if (!data.contains("PaintDistribution") && !data.contains("paint_intensity")) return TEXTURE;
        return values()[PaintMaterials.distribution(brush).ordinal()];
    }

    public static void cycleSimple(Player player, ItemStack brush, int step, boolean vertical) {
        if (step == 0) return;
        PaintStyle current = current(player, brush);
        int index = 0;
        if (vertical && current.simple(brush)) {
            for (int i = 0; i < SIMPLE_STYLES.length; i++) {
                if (SIMPLE_STYLES[i] == current) index = Math.floorMod(i + Integer.signum(step), SIMPLE_STYLES.length);
            }
        }
        var data = Compat.getTags(brush);
        data.putInt(SIMPLE, SIMPLE_STYLES[index].ordinal());
        Compat.saveCustomData(brush, data);
    }

    public static void cycle(Player player, ItemStack brush, int step, boolean vertical) {
        cycle(brush, PaintMaterials.palette(player, brush), step, vertical);
    }

    static void cycle(ItemStack brush, ItemStack palette, int step, boolean vertical) {
        if (step == 0) return;
        PaintStyle next = current(brush, palette);
        PaintStyle pattern = palette.getItem() instanceof PaletteItem
                ? values()[PaintMaterials.distribution(brush, palette).ordinal()] : null;
        if (next == TEXTURE) next = RANDOM;
        do {
            next = values()[Math.floorMod(next.ordinal() + Integer.signum(step), TEXTURE.ordinal())];
        } while (pattern != null && next.ordinal() < SHADOW.ordinal() && next != pattern
                || !vertical && next.requiresWall() && next != pattern);
        var data = Compat.getTags(brush);
        data.remove(SIMPLE);
        if (next.ordinal() >= SHADOW.ordinal()) data.putInt(EFFECT, next.ordinal());
        else data.remove(EFFECT);
        Compat.saveCustomData(brush, data);
        if (pattern == null && next.ordinal() < SHADOW.ordinal()) PaintMaterials.setDistribution(brush, PaintMaterials.Distribution.values()[next.ordinal()]);
    }

    public int reach(ItemStack brush) {
        if (architectural() && simple(brush)) return defaultReach;
        return clamp(Compat.getInt(Compat.getTags(brush), "PaintReach" + name()).orElse(defaultReach), 1, 8);
    }

    public int amount(ItemStack brush) {
        return amount(brush, null);
    }

    public int amount(ItemStack brush, PaintSelection selection) {
        return clamp(Compat.getInt(Compat.getTags(brush), "PaintAmount" + name()).orElse(defaultAmount(selection)), 0, 100);
    }

    private int defaultAmount(PaintSelection selection) {
        if (this != TEXTURE) return 35;
        if (selection == null || selection.face().getAxis() == Direction.Axis.Y) return 20;
        int area = selection.cells().size();
        if (area <= 64) return 20;
        if (area <= 144) return 15;
        return area <= 324 ? 10 : 5;
    }

    void adjustAmount(ItemStack brush, int step, PaintSelection selection) {
        setAmount(brush, amount(brush, selection) + step * 5);
    }

    public void setAmount(ItemStack brush, int amount) {
        var data = Compat.getTags(brush);
        data.putInt("PaintAmount" + name(), clamp(amount, 0, 100));
        Compat.saveCustomData(brush, data);
    }

    public int strength(ItemStack brush) {
        return clamp(Compat.getInt(Compat.getTags(brush), "PaintStrength" + name()).orElse(75), 0, 100);
    }

    public int patchSize(ItemStack brush) {
        return clamp(Compat.getInt(Compat.getTags(brush), "PaintBlendPatchSize").orElse(9), 6, 18);
    }

    public int blendStrength(ItemStack brush) {
        return clamp(Compat.getInt(Compat.getTags(brush), "PaintBlendStrength").orElse(35), 0, 100);
    }

    public void adjust(ItemStack brush, int step, boolean adjustStrength) {
        var data = Compat.getTags(brush);
        if (this == ORGANIC_BLEND) {
            if (adjustStrength) data.putInt("PaintBlendStrength", clamp(blendStrength(brush) + step * 5, 0, 100));
            else data.putInt("PaintBlendPatchSize", clamp(patchSize(brush) + step, 6, 18));
        } else if (adjustStrength) data.putInt("PaintStrength" + name(), clamp(strength(brush) + step * 5, 0, 100));
        else data.putInt("PaintReach" + name(), clamp(reach(brush) + step, 1, 8));
        Compat.saveCustomData(brush, data);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
