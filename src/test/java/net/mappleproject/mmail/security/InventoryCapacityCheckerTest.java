package net.mappleproject.mmail.security;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InventoryCapacityCheckerTest {

    private ItemStack mockItem(String id, int amount, int maxStack) {
        ItemStack stack = mock(ItemStack.class);
        when(stack.getAmount()).thenReturn(amount);
        when(stack.getMaxStackSize()).thenReturn(maxStack);
        when(stack.isSimilar(any())).thenAnswer(inv -> {
            ItemStack other = inv.getArgument(0);
            return other != null && id.equals(other.toString());
        });
        when(stack.toString()).thenReturn(id);
        return stack;
    }

    @Test
    void shouldFitIntoExistingPartialStacksWhenStorageHasNoEmptySlots() {
        ItemStack slot0 = mockItem("diamond", 60, 64);
        ItemStack slot1 = mockItem("stone", 64, 64);
        ItemStack[] storage = new ItemStack[]{slot0, slot1};

        ItemStack incoming = mockItem("diamond", 4, 64);

        assertTrue(InventoryCapacityChecker.canFitAll(storage, List.of(incoming)));
    }

    @Test
    void shouldRejectWhenEmptySlotsAndPartialStacksAreInsufficient() {
        ItemStack slot0 = mockItem("diamond", 62, 64);
        ItemStack[] storage = new ItemStack[]{slot0};

        ItemStack incoming = mockItem("diamond", 5, 64);

        assertFalse(InventoryCapacityChecker.canFitAll(storage, List.of(incoming)));
        assertEquals(1, InventoryCapacityChecker.requiredAdditionalSlots(storage, List.of(incoming)));
    }

    @Test
    void shouldAccountForMultipleDistinctIncomingItemsConsumingEmptySlots() {
        ItemStack[] storage = new ItemStack[]{null}; // only 1 empty slot
        ItemStack item1 = mockItem("sword_a", 1, 1);
        ItemStack item2 = mockItem("sword_b", 1, 1);

        assertFalse(InventoryCapacityChecker.canFitAll(storage, List.of(item1, item2)));
        assertEquals(1, InventoryCapacityChecker.requiredAdditionalSlots(storage, List.of(item1, item2)));
    }
}
