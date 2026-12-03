package net.nicguzzo.wands.paint;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.compat.Compat;

public enum PaintStyle {
    RANDOM(0), PATCHES(0), GRADIENT(0), SHADOW(3), RUNOFF(5), GROUND(3);

    private final int defaultReach;
    PaintStyle(int defaultReach) { this.defaultReach = defaultReach; }

    public boolean architectural() { return defaultReach > 0; }

    public static PaintStyle current(Player player, ItemStack brush) {
        int effect = Compat.getInt(Compat.getTags(brush), "PaintEffect").orElse(-1);
        if (effect >= SHADOW.ordinal() && effect < values().length) return values()[effect];
        return values()[PaintMaterials.distribution(player, brush).ordinal()];
    }

    public static void cycle(Player player, ItemStack brush, int step, boolean vertical) {
        PaintStyle next = current(player, brush);
        do {
            next = values()[Math.floorMod(next.ordinal() + Integer.signum(step), values().length)];
        } while (step != 0 && !vertical && next.ordinal() >= GRADIENT.ordinal());
        var data = Compat.getTags(brush);
        if (next.architectural()) data.putInt("PaintEffect", next.ordinal());
        else data.remove("PaintEffect");
        Compat.saveCustomData(brush, data);
        if (!next.architectural()) PaintMaterials.setDistribution(brush, PaintMaterials.Distribution.values()[next.ordinal()]);
    }

    public int reach(ItemStack brush) {
        return Mth.clamp(Compat.getInt(Compat.getTags(brush), "PaintReach" + name()).orElse(defaultReach), 1, 8);
    }

    public int strength(ItemStack brush) {
        return Mth.clamp(Compat.getInt(Compat.getTags(brush), "PaintStrength" + name()).orElse(75), 0, 100);
    }

    public void adjust(ItemStack brush, int step, boolean adjustStrength) {
        var data = Compat.getTags(brush);
        if (adjustStrength) data.putInt("PaintStrength" + name(), Mth.clamp(strength(brush) + step * 5, 0, 100));
        else data.putInt("PaintReach" + name(), Mth.clamp(reach(brush) + step, 1, 8));
        Compat.saveCustomData(brush, data);
    }
}
