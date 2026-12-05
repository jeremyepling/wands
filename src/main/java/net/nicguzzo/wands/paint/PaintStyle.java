package net.nicguzzo.wands.paint;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.compat.Compat;

public enum PaintStyle {
    RANDOM(0), PATCHES(0), GRADIENT(0), SHADOW(3), RUNOFF(5), GROUND(3), ORGANIC_BLEND(0);

    private final int defaultReach;
    PaintStyle(int defaultReach) { this.defaultReach = defaultReach; }

    public boolean architectural() { return defaultReach > 0; }
    public boolean requiresWall() { return this == GRADIENT || architectural(); }
    public boolean hasStrength() { return this == ORGANIC_BLEND || architectural(); }

    public static PaintStyle current(Player player, ItemStack brush) {
        int effect = Compat.getInt(Compat.getTags(brush), "PaintEffect").orElse(-1);
        if (effect >= SHADOW.ordinal() && effect < values().length) return values()[effect];
        return values()[PaintMaterials.distribution(player, brush).ordinal()];
    }

    public static void cycle(Player player, ItemStack brush, int step, boolean vertical) {
        PaintStyle next = current(player, brush);
        do {
            next = values()[Math.floorMod(next.ordinal() + Integer.signum(step), values().length)];
        } while (step != 0 && !vertical && next.requiresWall());
        var data = Compat.getTags(brush);
        if (next.ordinal() >= SHADOW.ordinal()) data.putInt("PaintEffect", next.ordinal());
        else data.remove("PaintEffect");
        Compat.saveCustomData(brush, data);
        if (next.ordinal() < SHADOW.ordinal()) PaintMaterials.setDistribution(brush, PaintMaterials.Distribution.values()[next.ordinal()]);
    }

    public int reach(ItemStack brush) {
        return Mth.clamp(Compat.getInt(Compat.getTags(brush), "PaintReach" + name()).orElse(defaultReach), 1, 8);
    }

    public int strength(ItemStack brush) {
        return Mth.clamp(Compat.getInt(Compat.getTags(brush), "PaintStrength" + name()).orElse(75), 0, 100);
    }

    public int patchSize(ItemStack brush) {
        return Mth.clamp(Compat.getInt(Compat.getTags(brush), "PaintBlendPatchSize").orElse(9), 6, 18);
    }

    public int blendStrength(ItemStack brush) {
        return Mth.clamp(Compat.getInt(Compat.getTags(brush), "PaintBlendStrength").orElse(35), 0, 100);
    }

    public void adjust(ItemStack brush, int step, boolean adjustStrength) {
        var data = Compat.getTags(brush);
        if (this == ORGANIC_BLEND) {
            if (adjustStrength) data.putInt("PaintBlendStrength", Mth.clamp(blendStrength(brush) + step * 5, 0, 100));
            else data.putInt("PaintBlendPatchSize", Mth.clamp(patchSize(brush) + step, 6, 18));
        } else if (adjustStrength) data.putInt("PaintStrength" + name(), Mth.clamp(strength(brush) + step * 5, 0, 100));
        else data.putInt("PaintReach" + name(), Mth.clamp(reach(brush) + step, 1, 8));
        Compat.saveCustomData(brush, data);
    }
}
