package net.nicguzzo.wands.compat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.items.WandItem;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Map;

public final class LinkedMaterialStorage {
    private LinkedMaterialStorage() {}

    /** Sources that can contribute to placement but cannot expose their stock to the client preview. */
    public static boolean maySupplyAdditionalMaterials(Player player, ItemStack wand) {
        return Ae2Storage.isBound(wand) || RefinedStorage.isBound(wand) || SophisticatedBackpacks.hasCarriedStorage(player);
    }

    /** Read-only view, valid only during the current synchronous server inventory snapshot. */
    public interface Stock {
        int count(ItemStack material, int limit);
    }

    public static Collection<Stock> carriedNetworks(ServerPlayer player) {
        Map<Object, Stock> networks = new IdentityHashMap<>();
        //?if has_refined_storage {
        /*var refinedWands = java.util.Collections.newSetFromMap(new IdentityHashMap<ItemStack, Boolean>());
        *///?}
        for (int i = -1; i < 36; i++) {
            var stack = i == -1 ? player.getOffhandItem() : player.getInventory().getItem(i);
            if (!(stack.getItem() instanceof WandItem)) continue;
            //?if has_refined_storage {
            /*if (RefinedStorage.isBound(stack)) refinedWands.add(stack);
            *///?}
            //?if has_ae2 {
            /*if (Ae2Storage.isBound(stack)) Ae2Wireless.addStock(player, stack, networks);
            *///?}
        }
        //?if has_refined_storage {
        /*if (!refinedWands.isEmpty()) RefinedWireless.addStock(player, refinedWands, networks);
        *///?}
        return networks.values();
    }

    public static MaterialSource open(Player player, ItemStack wand) {
        return open(player, wand, true);
    }

    public static MaterialSource open(Player player, ItemStack wand, boolean reportFailures) {
        if (!(player instanceof ServerPlayer serverPlayer)) return MaterialSource.UNAVAILABLE;
        java.util.function.Consumer<String> report = reportFailures ? new WirelessNotice(serverPlayer)::report : key -> {};
        //?if has_refined_storage {
        /*if (RefinedStorage.isBound(wand)) return RefinedStorage.open(serverPlayer, wand, report);
        *///?}
        return Ae2Storage.open(serverPlayer, wand, report);
    }
}
