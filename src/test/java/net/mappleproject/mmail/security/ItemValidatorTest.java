package net.mappleproject.mmail.security;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ItemValidatorTest {

    private ItemValidator.Rules defaultRules() {
        return new ItemValidator.Rules(
                true,
                32768,
                true,
                List.of("SHULKER_BOX", "*_SHULKER_BOX", "BUNDLE", "WRITTEN_BOOK", "COMMAND_BLOCK"),
                List.of("soulbound", "untradeable"),
                List.of("Soulbound", "Cannot be traded")
        );
    }

    @Test
    void shouldRejectOversizedItemBytesWhenNoBypass() {
        ItemValidator.Result result = ItemValidator.validateMetadata(
                "DIAMOND_SWORD",
                40000,
                false,
                List.of(),
                List.of("Sharp Edge"),
                false,
                false,
                defaultRules()
        );

        assertFalse(result.valid());
        assertTrue(result.reason().contains("32768"));
    }

    @Test
    void shouldRejectWildcardBlacklistedMaterialUnlessBypassed() {
        ItemValidator.Result blocked = ItemValidator.validateMetadata(
                "RED_SHULKER_BOX",
                512,
                false,
                List.of(),
                List.of(),
                false,
                false,
                defaultRules()
        );
        ItemValidator.Result bypassed = ItemValidator.validateMetadata(
                "RED_SHULKER_BOX",
                512,
                false,
                List.of(),
                List.of(),
                false,
                true,
                defaultRules()
        );

        assertFalse(blocked.valid());
        assertTrue(bypassed.valid());
    }

    @Test
    void shouldRejectNestedContainersEvenIfMaterialNotListed() {
        ItemValidator.Result result = ItemValidator.validateMetadata(
                "CHEST",
                1024,
                true,
                List.of(),
                List.of(),
                false,
                false,
                defaultRules()
        );

        assertFalse(result.valid());
    }

    @Test
    void shouldRejectSoulboundPdcKeyAndLoreCaseInsensitive() {
        ItemValidator.Result pdcBlocked = ItemValidator.validateMetadata(
                "NETHERITE_SWORD",
                1024,
                false,
                List.of("rpg:soulbound"),
                List.of(),
                false,
                false,
                defaultRules()
        );
        ItemValidator.Result loreBlocked = ItemValidator.validateMetadata(
                "NETHERITE_SWORD",
                1024,
                false,
                List.of(),
                List.of("This item is [SOULBOUND] to you"),
                false,
                false,
                defaultRules()
        );

        assertFalse(pdcBlocked.valid());
        assertFalse(loreBlocked.valid());
    }

    @Test
    void shouldAcceptValidCustomItemWithinLimits() {
        ItemValidator.Result result = ItemValidator.validateMetadata(
                "NETHERITE_SWORD",
                2048,
                false,
                List.of("customitems:dragon_blade"),
                List.of("+12 Attack Damage", "Forged in Fire"),
                false,
                false,
                defaultRules()
        );

        assertTrue(result.valid());
    }
}
