package net.mappleproject.mmail.security;

import org.bukkit.inventory.ItemStack;

import java.util.List;

public final class InventoryCapacityChecker {

    private InventoryCapacityChecker() {
    }

    public static boolean canFitAll(ItemStack[] storageContents, List<ItemStack> incoming) {
        return requiredAdditionalSlots(storageContents, incoming) == 0;
    }

    public static int requiredAdditionalSlots(ItemStack[] storageContents, List<ItemStack> incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return 0;
        }
        int len = storageContents != null ? storageContents.length : 0;
        ItemStack[] virtualItems = new ItemStack[len];
        int[] virtualAmounts = new int[len];

        for (int i = 0; i < len; i++) {
            ItemStack slot = storageContents[i];
            if (slot != null && slot.getAmount() > 0) {
                virtualItems[i] = slot;
                virtualAmounts[i] = slot.getAmount();
            }
        }

        int overflowSlots = 0;
        for (ItemStack item : incoming) {
            if (item == null || item.getAmount() <= 0) {
                continue;
            }
            int remaining = item.getAmount();
            int maxStack = Math.max(1, item.getMaxStackSize());

            // Try merging with existing partial stacks first
            for (int i = 0; i < len && remaining > 0; i++) {
                if (virtualItems[i] != null && virtualAmounts[i] < maxStack && virtualItems[i].isSimilar(item)) {
                    int space = maxStack - virtualAmounts[i];
                    int placed = Math.min(space, remaining);
                    virtualAmounts[i] += placed;
                    remaining -= placed;
                }
            }

            // Fill empty slots
            for (int i = 0; i < len && remaining > 0; i++) {
                if (virtualItems[i] == null) {
                    int placed = Math.min(maxStack, remaining);
                    virtualItems[i] = item;
                    virtualAmounts[i] = placed;
                    remaining -= placed;
                }
            }

            if (remaining > 0) {
                overflowSlots += (remaining + maxStack - 1) / maxStack;
            }
        }
        return overflowSlots;
    }
}
