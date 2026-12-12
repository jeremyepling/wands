//? if has_sophisticated_backpacks && forge {
/*package net.nicguzzo.wands.compat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import net.nicguzzo.wands.items.MagicBagItem;
import net.p3pp3rf1y.sophisticatedbackpacks.Config;
import net.p3pp3rf1y.sophisticatedbackpacks.api.CapabilityBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.inception.InceptionUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.api.IIOFilterUpgrade;
import net.p3pp3rf1y.sophisticatedcore.inventory.FilteredItemHandler;
import net.p3pp3rf1y.sophisticatedcore.inventory.IInventoryPartHandler;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;
import net.p3pp3rf1y.sophisticatedcore.inventory.ITrackedContentsItemHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.FilterLogic;
import net.p3pp3rf1y.sophisticatedcore.upgrades.IInsertResponseUpgrade;
import net.p3pp3rf1y.sophisticatedcore.upgrades.IOverflowResponseUpgrade;
import net.p3pp3rf1y.sophisticatedcore.util.NBTHelper;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

// Sophisticated Backpacks adapter for Forge 1.20.1: NBT-backed storage IDs and Forge capabilities.
final class SophisticatedBackpacksForge {
    private SophisticatedBackpacksForge() {}

    static List<SophisticatedBackpacks.Source> open(ServerPlayer player, boolean magicBags) {
        var level = magicBags ? player.level() : null;
        var sources = new ArrayList<SophisticatedBackpacks.Source>();
        Set<ItemStack> seenStacks = Collections.newSetFromMap(new IdentityHashMap<>());
        var seenContents = new HashSet<UUID>();
        findSlots(player, slot -> {
            var backpack = slot.get();
            if (!(backpack.getItem() instanceof BackpackItem) || !seenStacks.add(backpack) || isLinked(backpack)) return false;
            var contents = contentsUuid(backpack);
            if (contents == null || seenContents.add(contents)) {
                sources.add(new BackpackSource(slot, backpack, contents, level));
            }
            return false;
        });
        return sources;
    }

    static boolean hasCarriedStorage(Player player) {
        return findSlots(player, slot -> {
            var stack = slot.get();
            return stack.getItem() instanceof BackpackItem && !isLinked(stack) && contentsUuid(stack) != null;
        });
    }

    private static boolean findSlots(Player player, Predicate<Supplier<ItemStack>> found) {
        if (found.test(player::getOffhandItem)) return true;
        var inventory = player.getInventory();
        for (int index = 0; index < inventory.items.size(); index++) {
            int slot = index;
            if (found.test(() -> inventory.getItem(slot))) return true;
        }
        return found.test(() -> player.getItemBySlot(EquipmentSlot.CHEST))
                || (ModList.get().isLoaded("curios") && CuriosBackpacks.find(player, found));
    }

    private static boolean isLinked(ItemStack stack) {
        return BackpackItem.getLinkedStorageEndpointRole(stack).isPresent();
    }

    private static UUID contentsUuid(ItemStack stack) {
        return NBTHelper.getUniqueId(stack, BackpackWrapper.CONTENTS_UUID_TAG).orElse(null);
    }

    private static IBackpackWrapper wrapper(ItemStack stack) {
        return stack.getCapability(CapabilityBackpackWrapper.getCapabilityInstance()).resolve().orElse(null);
    }

    private static final class BackpackSource implements SophisticatedBackpacks.Source {
        private final Supplier<ItemStack> slot;
        private final ItemStack backpack;
        // Level used to read magic bag contents; null when magic bags are not searched.
        private final Level level;
        private UUID contents;

        BackpackSource(Supplier<ItemStack> slot, ItemStack backpack, UUID contents, Level level) {
            this.slot = slot;
            this.backpack = backpack;
            this.contents = contents;
            this.level = level;
        }

        @Override
        public int extract(ItemStack material, int limit, boolean simulate) {
            if (contents == null || !canTransfer(material, limit)) return 0;
            var wrapper = wrapper(backpack);
            if (wrapper == null) return 0;

            var request = material.copyWithCount(limit);
            var storage = openTopLevelStorage(wrapper);
            int extracted = simulate ? countExtractable(storage, wrapper.getInventoryHandler(), request)
                    : extractFromSlots(storage, request);
            if (level != null && extracted < limit) {
                extracted += takeFromMagicBags(wrapper.getInventoryHandler(), material.getItem(), limit - extracted, simulate);
            }
            return extracted;
        }

        @Override
        public void countStock(Map<Item, Integer> counts, int limit) {
            if (contents == null || !isCurrent()) return;
            var wrapper = wrapper(backpack);
            if (wrapper == null) return;
            var storage = openTopLevelStorage(wrapper);
            var inventory = wrapper.getInventoryHandler();
            for (int index = 0; index < inventory.getSlots(); index++) {
                var stack = inventory.getStackInSlot(index);
                if (stack.isEmpty() || stack.getItem() instanceof BackpackItem) continue;
                var item = stack.getItem();
                if (level != null && item instanceof MagicBagItem) {
                    if (!isReadableBag(inventory, index, stack)) continue;
                    item = MagicBagItem.getItem(stack, level).getItem();
                    Integer count = counts.get(item);
                    if (count != null && count < limit) {
                        counts.put(item, count + Math.min(limit - count, MagicBagItem.getTotal(stack)));
                    }
                    continue;
                }
                Integer count = counts.get(item);
                if (count == null || count >= limit) continue;
                var available = storage.getStackInSlot(index);
                if (!ItemStack.isSameItemSameTags(item.getDefaultInstance(), available)) continue;
                int extracted = countSlot(storage, inventory, index, available, limit - count);
                if (extracted > 0) counts.put(item, count + extracted);
            }
        }

        @Override
        public int deposit(ItemStack material, int limit) {
            if (!canTransfer(material, limit)) return 0;
            var wrapper = wrapper(backpack);
            if (wrapper == null) return 0;

            var request = material.copyWithCount(limit);
            if (contents == null) return depositIntoNewBackpack(wrapper, request);
            return limit - openTopLevelStorage(wrapper).insertItem(request, false).getCount();
        }

        @Override
        public int restore(ItemStack material, int limit) {
            if (contents == null || !canTransfer(material, limit)) return 0;
            var wrapper = wrapper(backpack);
            if (wrapper == null) return 0;
            var upgrades = wrapper.getUpgradeHandler();
            // These hooks can discard or redirect accepted items. Leave the refund in Wands' custody.
            if (!upgrades.getWrappersThatImplement(IInsertResponseUpgrade.class).isEmpty()
                    || !upgrades.getWrappersThatImplement(IOverflowResponseUpgrade.class).isEmpty()) {
                return 0;
            }
            var inventory = wrapper.getInventoryHandler();
            var filtered = topLevelWithEffectiveFilters(wrapper, false);
            var remainder = material.copyWithCount(limit);
            for (int index = 0; index < inventory.getSlots() && !remainder.isEmpty(); index++) {
                if (inventory.getInventoryPartitioner().getPartBySlot(index).getClass()
                        == IInventoryPartHandler.Default.class && filtered.isItemValid(index, remainder)) {
                    remainder = inventory.insertItemOnlyToSlot(index, remainder, false);
                }
            }
            return limit - remainder.getCount();
        }

        private boolean canTransfer(ItemStack material, int limit) {
            return limit > 0 && !material.isEmpty() && !(material.getItem() instanceof BackpackItem) && isCurrent();
        }

        private boolean isCurrent() {
            return slot.get() == backpack && !backpack.isEmpty() && !isLinked(backpack)
                    && Objects.equals(contents, contentsUuid(backpack));
        }

        private static ITrackedContentsItemHandler openTopLevelStorage(IBackpackWrapper wrapper) {
            var upgrades = wrapper.getUpgradeHandler();
            // Same handler the backpack exposes as its item handler capability.
            if (upgrades.getWrappersThatImplementFromMainStorage(InceptionUpgradeWrapper.class).isEmpty()) {
                return wrapper.getInventoryForInputOutput();
            }

            // The Inception wrapper can expose nested bags. Apply the provider's filters
            // to the primary handler so a nested inventory is never another source.
            return topLevelWithEffectiveFilters(wrapper, true);
        }

        private static ITrackedContentsItemHandler topLevelWithEffectiveFilters(IBackpackWrapper wrapper, boolean includeOutput) {
            var input = new ArrayList<FilterLogic>();
            var output = new ArrayList<FilterLogic>();
            for (var filter : wrapper.getUpgradeHandler().getWrappersThatImplement(IIOFilterUpgrade.class)) {
                filter.getInputFilter().ifPresent(input::add);
                if (includeOutput) filter.getOutputFilter().ifPresent(output::add);
            }
            var inventory = wrapper.getInventoryHandler();
            return input.isEmpty() && output.isEmpty() ? inventory : new FilteredItemHandler.Modifiable(inventory, input, output);
        }

        private static int countExtractable(ITrackedContentsItemHandler storage, InventoryHandler inventory, ItemStack request) {
            int remaining = request.getCount();
            for (int index = 0; index < inventory.getSlots() && remaining > 0; index++) {
                var available = storage.getStackInSlot(index);
                if (!ItemStack.isSameItemSameTags(request, available)) continue;
                remaining -= countSlot(storage, inventory, index, available, remaining);
            }
            return request.getCount() - remaining;
        }

        private static int countSlot(ITrackedContentsItemHandler storage, InventoryHandler inventory,
                                     int index, ItemStack available, int limit) {
            int amount = storage.extractItem(index, limit, true).getCount();
            // Normal slots cap each extraction to one vanilla stack. Extrapolate only
            // after the filtered handler confirmed that exact item can be extracted.
            if (amount == available.getMaxStackSize()
                    && inventory.getInventoryPartitioner().getPartBySlot(index).getClass() == IInventoryPartHandler.Default.class) {
                return Math.min(available.getCount(), limit);
            }
            return amount;
        }

        private static int extractFromSlots(ITrackedContentsItemHandler storage, ItemStack request) {
            int remaining = request.getCount();
            for (int index = 0; index < storage.getSlots() && remaining > 0; index++) {
                while (remaining > 0 && ItemStack.isSameItemSameTags(request, storage.getStackInSlot(index))) {
                    int extracted = storage.extractItem(index, remaining, false).getCount();
                    if (extracted == 0) break;
                    remaining -= extracted;
                }
            }
            return request.getCount() - remaining;
        }

        private static boolean isReadableBag(InventoryHandler inventory, int index, ItemStack bag) {
            return bag.getCount() == 1 && Compat.getExistingTags(bag) != null
                    && inventory.getInventoryPartitioner().getPartBySlot(index).getClass() == IInventoryPartHandler.Default.class;
        }

        // Magic bags in the backpack's own slots. Each bag keeps one count, so a stack of several bags is skipped.
        private int takeFromMagicBags(InventoryHandler inventory, Item item, int limit, boolean simulate) {
            int remaining = limit;
            for (int index = 0; index < inventory.getSlots() && remaining > 0; index++) {
                var bag = inventory.getStackInSlot(index);
                if (!(bag.getItem() instanceof MagicBagItem) || !isReadableBag(inventory, index, bag)) continue;
                int total = MagicBagItem.getTotal(bag);
                if (total <= 0 || MagicBagItem.getItem(bag, level).getItem() != item) continue;
                int taken = Math.min(total, remaining);
                if (!simulate) {
                    var updated = bag.copy();
                    MagicBagItem.dec(updated, taken);
                    inventory.setStackInSlot(index, updated);
                }
                remaining -= taken;
            }
            return limit - remaining;
        }

        private int depositIntoNewBackpack(IBackpackWrapper wrapper, ItemStack request) {
            if (Config.SERVER.disallowedItems.isItemDisallowed(request.getItem())) return 0;
            int requested = request.getCount();
            var remainder = wrapper.getInventoryForInputOutput().insertItem(request, false);
            contents = contentsUuid(backpack);
            return requested - remainder.getCount();
        }
    }

    private static final class CuriosBackpacks {
        static boolean find(Player player, Predicate<Supplier<ItemStack>> found) {
            return CuriosApi.getCuriosInventory(player).map(inventory -> {
                for (var identifier : inventory.getCurios().keySet().stream().sorted().toList()) {
                    var stacks = inventory.getCurios().get(identifier).getStacks();
                    for (int index = 0; index < stacks.getSlots(); index++) {
                        int slot = index;
                        if (found.test(() -> inventory.getStacksHandler(identifier)
                                .map(handler -> handler.getStacks())
                                .filter(current -> slot < current.getSlots())
                                .map(current -> current.getStackInSlot(slot))
                                .orElse(ItemStack.EMPTY))) return true;
                    }
                }
                return false;
            }).orElse(false);
        }
    }
}
*///? }
