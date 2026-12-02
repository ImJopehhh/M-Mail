package net.mappleproject.mmail.security;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.mappleproject.mmail.model.MailAttachment;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Locale;

public final class ItemSerializer {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private ItemSerializer() {
    }

    public static MailAttachment serializeAttachment(int slotIndex, ItemStack item) {
        byte[] bytes = item.serializeAsBytes();
        int dataVersion = Bukkit.getUnsafe().getDataVersion();
        String materialHint = item.getType().name();
        String displayName = extractPlainDisplayName(item);
        return new MailAttachment(
                0L,
                slotIndex,
                bytes,
                dataVersion,
                materialHint,
                displayName,
                item.getAmount(),
                null,
                null
        );
    }

    public static ItemStack deserializeAttachment(MailAttachment attachment) {
        if (attachment == null || attachment.itemBytes().length == 0) {
            throw new IllegalArgumentException("Attachment bytes empty");
        }
        return ItemStack.deserializeBytes(attachment.itemBytes());
    }

    public static String extractPlainDisplayName(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return "";
        }
        if (item.hasItemMeta()) {
            ItemMeta meta = item.getItemMeta();
            if (meta != null && meta.hasDisplayName()) {
                Component name = meta.displayName();
                if (name != null) {
                    String plain = PLAIN.serialize(name);
                    if (!plain.isBlank()) {
                        return truncate(plain, 240);
                    }
                }
            }
        }
        return formatMaterialName(item.getType().name());
    }

    private static String formatMaterialName(String materialName) {
        String[] parts = materialName.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    private static String truncate(String text, int maxLen) {
        return text.length() <= maxLen ? text : text.substring(0, maxLen);
    }
}
