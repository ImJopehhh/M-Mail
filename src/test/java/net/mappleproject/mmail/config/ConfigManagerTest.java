package net.mappleproject.mmail.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConfigManagerTest {

    @Test
    void shouldResolveHighestSlotPermissionClampedToHardCap() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("limits.item-attachment.default-max-slots", 1);
        yaml.set("limits.item-attachment.hard-cap-slots", 9);
        ConfigManager config = new ConfigManager(yaml);

        Player player = mock(Player.class);
        PermissionAttachmentInfo p3 = mock(PermissionAttachmentInfo.class);
        when(p3.getValue()).thenReturn(true);
        when(p3.getPermission()).thenReturn("mmail.limit.slots.3");

        PermissionAttachmentInfo p12 = mock(PermissionAttachmentInfo.class);
        when(p12.getValue()).thenReturn(true);
        when(p12.getPermission()).thenReturn("mmail.limit.slots.12");

        when(player.getEffectivePermissions()).thenReturn(Set.of(p3, p12));

        assertEquals(9, config.resolveMaxSlots(player));
    }

    @Test
    void shouldReturnDefaultSlotsWhenPlayerHasNoOverridePermission() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("limits.item-attachment.default-max-slots", 2);
        yaml.set("limits.item-attachment.hard-cap-slots", 9);
        ConfigManager config = new ConfigManager(yaml);

        Player player = mock(Player.class);
        when(player.getEffectivePermissions()).thenReturn(Set.of());

        assertEquals(2, config.resolveMaxSlots(player));
    }
}
