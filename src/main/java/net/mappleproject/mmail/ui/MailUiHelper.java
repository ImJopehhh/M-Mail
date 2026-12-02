package net.mappleproject.mmail.ui;

import io.papermc.paper.inventory.tooltip.TooltipContext;
import net.kyori.adventure.text.Component;
import net.mappleproject.mmail.config.MessageManager;
import net.mappleproject.mmail.model.MailAttachment;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.model.MailSendResult;
import net.mappleproject.mmail.security.ItemSerializer;
import net.mappleproject.mmail.service.MailService;
import net.mappleproject.mmail.ui.bedrock.BedrockTextConverter;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

public final class MailUiHelper {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm")
            .withZone(ZoneId.systemDefault());

    private MailUiHelper() {
    }

    public static String formatTime(long epochMillis) {
        long diffSec = Math.max(0L, (System.currentTimeMillis() - epochMillis) / 1000L);
        if (diffSec < 60) {
            return "Baru saja";
        }
        if (diffSec < 3600) {
            return (diffSec / 60) + "m lalu";
        }
        if (diffSec < 86_400) {
            return (diffSec / 3600) + "j lalu";
        }
        if (diffSec < 604_800) {
            return (diffSec / 86_400) + "h lalu";
        }
        return DATE_FORMAT.format(Instant.ofEpochMilli(epochMillis));
    }

    public static String formatFullDate(long epochMillis) {
        return DATE_FORMAT.format(Instant.ofEpochMilli(epochMillis));
    }

    public static String previewSnippet(String text, int maxLen) {
        if (text == null || text.isBlank()) {
            return "-";
        }
        String singleLine = text.replace('\n', ' ').replace('\r', ' ').trim();
        return singleLine.length() <= maxLen ? singleLine : singleLine.substring(0, maxLen - 3) + "...";
    }

    public static String statusBadgeJava(MailMessage msg) {
        if (msg.requiresAck() && !msg.isAcknowledged()) {
            return "<red><b>[⚠ KONFIRMASI]</b></red>";
        }
        if (msg.hasUnclaimedItems()) {
            return "<gold><b>[★ ITEM]</b></gold>";
        }
        if (!msg.read()) {
            return "<green><b>[● BARU]</b></green>";
        }
        return "<gray>[✓]</gray>";
    }

    public static String statusBadgeBedrock(MailMessage msg) {
        if (msg.requiresAck() && !msg.isAcknowledged()) {
            return "§c§l[! KONFIRMASI]§r";
        }
        if (msg.hasUnclaimedItems()) {
            return "§6§l[* ITEM]§r";
        }
        if (!msg.read()) {
            return "§a§l[BARU]§r";
        }
        return "§7[✓]§r";
    }

    public static List<String> extractBedrockTooltipLines(MailAttachment att, Player viewer) {
        ItemStack stack;
        try {
            stack = ItemSerializer.deserializeAttachment(att);
        } catch (Throwable ex) {
            return List.of("§f" + att.displayNamePlain() + " §7x" + att.amount());
        }
        List<Component> lines;
        try {
            lines = Bukkit.getUnsafe().computeTooltipLines(stack, TooltipContext.create(), viewer);
        } catch (Throwable ex) {
            return List.of("§f" + att.displayNamePlain() + " §7x" + att.amount());
        }
        List<String> out = new ArrayList<>(lines.size());
        for (Component line : lines) {
            String legacy = BedrockTextConverter.componentToLegacy(line);
            if (!legacy.isBlank()) {
                out.add(legacy);
            }
        }
        if (out.isEmpty()) {
            out.add("§f" + att.displayNamePlain() + " §7x" + att.amount());
        }
        return out;
    }

    public static BooleanSupplier buildInventoryWithdrawAction(Player player, List<ItemStack> expectedItems) {
        if (expectedItems == null || expectedItems.isEmpty()) {
            return () -> true;
        }
        List<ItemStack> required = expectedItems.stream().map(ItemStack::clone).toList();
        return () -> {
            if (!player.isOnline()) {
                return false;
            }
            ItemStack[] storage = player.getInventory().getStorageContents();
            // Verify first without mutating anything
            int[] simulatedAmounts = new int[storage.length];
            for (int i = 0; i < storage.length; i++) {
                simulatedAmounts[i] = storage[i] != null ? storage[i].getAmount() : 0;
            }
            for (ItemStack target : required) {
                int remaining = target.getAmount();
                for (int i = 0; i < storage.length && remaining > 0; i++) {
                    if (storage[i] != null && simulatedAmounts[i] > 0 && storage[i].isSimilar(target)) {
                        int take = Math.min(remaining, simulatedAmounts[i]);
                        simulatedAmounts[i] -= take;
                        remaining -= take;
                    }
                }
                if (remaining > 0) {
                    return false;
                }
            }
            // Apply actual removal after full verification passes
            for (int i = 0; i < storage.length; i++) {
                if (storage[i] != null) {
                    if (simulatedAmounts[i] <= 0) {
                        storage[i] = null;
                    } else if (simulatedAmounts[i] != storage[i].getAmount()) {
                        storage[i].setAmount(simulatedAmounts[i]);
                    }
                }
            }
            player.getInventory().setStorageContents(storage);
            player.updateInventory();
            return true;
        };
    }

    public static void refundItemsToPlayer(Player player, List<ItemStack> items, MailService mailService) {
        if (items == null || items.isEmpty()) {
            return;
        }
        if (player != null && player.isOnline()) {
            List<ItemStack> overflow = new ArrayList<>();
            for (ItemStack item : items) {
                Map<Integer, ItemStack> left = player.getInventory().addItem(item.clone());
                overflow.addAll(left.values());
            }
            player.updateInventory();
            if (!overflow.isEmpty()) {
                mailService.persistEmergencyRefund(player.getUniqueId(), overflow);
            }
        } else if (player != null) {
            mailService.persistEmergencyRefund(player.getUniqueId(), items);
        }
    }

    public static void sendResultFeedback(Player player, MailSendResult result, String targetName, MessageManager messages) {
        if (player == null || !player.isOnline()) {
            return;
        }
        switch (result.status()) {
            case SUCCESS -> messages.send(player, "mail-sent-success", Map.of("target", targetName));
            case RECIPIENT_NOT_FOUND -> messages.send(player, "recipient-not-found", Map.of("target", targetName));
            case SELF_SEND_FORBIDDEN -> messages.send(player, "cannot-send-self");
            case INVALID_INPUT -> messages.send(player, "invalid-input", Map.of("reason", result.detail()));
            case COOLDOWN_ACTIVE -> messages.send(player, "cooldown-active", Map.of("seconds", result.detail()));
            case QUOTA_EXCEEDED -> messages.send(player, "hourly-item-quota", Map.of("max", result.detail()));
            case MAILBOX_FULL -> messages.send(player, "recipient-mailbox-full", Map.of("target", targetName));
            case INSUFFICIENT_FUNDS -> messages.send(player, "insufficient-funds", Map.of("cost", result.detail()));
            case ITEM_REJECTED -> messages.send(player, "item-rejected", Map.of("reason", result.detail()));
            case CANCELLED_BY_EVENT -> messages.send(player, "invalid-input", Map.of("reason", "Pengiriman dibatalkan oleh sistem/plugin."));
            case DATABASE_ERROR -> messages.send(player, "db-error");
        }
    }
}
