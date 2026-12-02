package net.mappleproject.mmail.toast;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.advancements.Advancement;
import com.github.retrooper.packetevents.protocol.advancements.AdvancementDisplay;
import com.github.retrooper.packetevents.protocol.advancements.AdvancementHolder;
import com.github.retrooper.packetevents.protocol.advancements.AdvancementProgress;
import com.github.retrooper.packetevents.protocol.advancements.AdvancementType;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateAdvancements;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class PacketEventsToastBackend implements ToastBackend {

    private final Plugin plugin;

    public PacketEventsToastBackend(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void sendToast(Player player, ToastStyle style, String title, String description, String iconMaterial) {
        if (player == null || !player.isOnline()) {
            return;
        }
        Material mat = resolveMaterial(iconMaterial);
        var peItem = SpigotConversionUtil.fromBukkitItemStack(new ItemStack(mat));

        AdvancementType type = switch (style) {
            case STAFF_OFFICIAL -> AdvancementType.CHALLENGE;
            case ADMIN_COMPENSATION -> AdvancementType.GOAL;
            case PLAYER_NEW_MAIL, UNREAD_REMINDER -> AdvancementType.TASK;
        };

        String shortId = "toast_" + UUID.randomUUID().toString().substring(0, 8);
        ResourceLocation advId = new ResourceLocation("mmail", shortId);

        AdvancementDisplay display = new AdvancementDisplay(
                Component.text(title),
                Component.text(description),
                peItem,
                type,
                null,
                true,
                true
        );

        Advancement advancement = new Advancement(
                null,
                display,
                List.of("trigger"),
                List.of(List.of("trigger")),
                false
        );

        AdvancementHolder holder = new AdvancementHolder(advId, advancement);
        AdvancementProgress progress = new AdvancementProgress(
                Map.of("trigger", new AdvancementProgress.CriterionProgress(System.currentTimeMillis()))
        );

        WrapperPlayServerUpdateAdvancements addPacket = new WrapperPlayServerUpdateAdvancements(
                false,
                List.of(holder),
                Set.of(),
                Map.of(advId, progress),
                true
        );

        PacketEvents.getAPI().getPlayerManager().sendPacket(player, addPacket);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            WrapperPlayServerUpdateAdvancements removePacket = new WrapperPlayServerUpdateAdvancements(
                    false,
                    List.of(),
                    Set.of(advId),
                    Map.of(),
                    false
            );
            PacketEvents.getAPI().getPlayerManager().sendPacket(player, removePacket);
        }, 4L);
    }

    private static Material resolveMaterial(String iconMaterial) {
        if (iconMaterial == null || iconMaterial.isBlank()) {
            return Material.WRITABLE_BOOK;
        }
        String key = iconMaterial.contains(":") ? iconMaterial.substring(iconMaterial.indexOf(':') + 1) : iconMaterial;
        Material matched = Material.matchMaterial(key);
        return matched != null && !matched.isAir() ? matched : Material.WRITABLE_BOOK;
    }

    @Override
    public String name() {
        return "packetevents";
    }
}
