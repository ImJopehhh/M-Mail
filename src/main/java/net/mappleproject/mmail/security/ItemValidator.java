package net.mappleproject.mmail.security;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.block.BlockState;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ItemValidator {

    public record Rules(
            boolean enabled,
            int maxItemBytes,
            boolean blockNestedContainers,
            List<String> blacklistMaterials,
            List<String> blacklistPdcKeys,
            List<String> blacklistLoreContains
    ) {
        public Rules {
            blacklistMaterials = blacklistMaterials != null ? List.copyOf(blacklistMaterials) : List.of();
            blacklistPdcKeys = blacklistPdcKeys != null ? List.copyOf(blacklistPdcKeys) : List.of();
            blacklistLoreContains = blacklistLoreContains != null ? List.copyOf(blacklistLoreContains) : List.of();
        }
    }

    public record Result(boolean valid, String reason) {
        public static Result ok() {
            return new Result(true, "");
        }

        public static Result rejected(String reason) {
            return new Result(false, reason);
        }
    }

    private ItemValidator() {
    }

    public static Result validateItem(
            ItemStack item,
            boolean bypassLimit,
            boolean bypassBlacklist,
            Rules rules
    ) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
            return Result.rejected("Item kosong tidak dapat dilampirkan.");
        }
        if (!rules.enabled() && !bypassLimit) {
            return Result.rejected("Fitur lampiran item saat ini dinonaktifkan.");
        }

        byte[] serialized;
        try {
            serialized = item.serializeAsBytes();
        } catch (Throwable ex) {
            return Result.rejected("Item gagal diserialisasi secara aman.");
        }

        boolean hasNestedItems = hasNestedContainerItems(item);
        List<String> pdcKeys = extractPdcKeys(item);
        List<String> plainLore = extractPlainLoreLines(item);

        return validateMetadata(
                item.getType().name(),
                serialized.length,
                hasNestedItems,
                pdcKeys,
                plainLore,
                bypassLimit,
                bypassBlacklist,
                rules
        );
    }

    public static Result validateMetadata(
            String materialName,
            int byteLength,
            boolean hasNestedItems,
            List<String> pdcKeys,
            List<String> plainLoreLines,
            boolean bypassLimit,
            boolean bypassBlacklist,
            Rules rules
    ) {
        if (materialName == null || materialName.isBlank() || materialName.equalsIgnoreCase("AIR")
                || materialName.equalsIgnoreCase("CAVE_AIR") || materialName.equalsIgnoreCase("VOID_AIR")) {
            return Result.rejected("Material item tidak valid.");
        }
        if (!rules.enabled() && !bypassLimit) {
            return Result.rejected("Fitur lampiran item saat ini dinonaktifkan.");
        }
        if (!bypassLimit && byteLength > rules.maxItemBytes()) {
            return Result.rejected("Ukuran data item (" + byteLength + " B) melebihi batas " + rules.maxItemBytes() + " B.");
        }
        if (!bypassBlacklist) {
            if (rules.blockNestedContainers() && hasNestedItems) {
                return Result.rejected("Kontainer yang berisi item (Shulker/Bundle) diblokir demi keamanan.");
            }
            for (String pattern : rules.blacklistMaterials()) {
                if (matchesWildcard(materialName, pattern)) {
                    return Result.rejected("Material " + materialName + " masuk dalam daftar blokir.");
                }
            }
            for (String key : pdcKeys) {
                String lowerKey = key.toLowerCase(Locale.ROOT);
                for (String blockedKey : rules.blacklistPdcKeys()) {
                    if (!blockedKey.isBlank() && lowerKey.contains(blockedKey.toLowerCase(Locale.ROOT))) {
                        return Result.rejected("Item mengandung tag khusus terlarang (" + blockedKey + ").");
                    }
                }
            }
            for (String line : plainLoreLines) {
                String lowerLine = line.toLowerCase(Locale.ROOT);
                for (String blockedPhrase : rules.blacklistLoreContains()) {
                    if (!blockedPhrase.isBlank() && lowerLine.contains(blockedPhrase.toLowerCase(Locale.ROOT))) {
                        return Result.rejected("Item memiliki keterangan terlarang (" + blockedPhrase + ").");
                    }
                }
            }
        }
        return Result.ok();
    }

    static boolean matchesWildcard(String target, String pattern) {
        if (pattern == null || pattern.isBlank()) {
            return false;
        }
        String normTarget = target.toUpperCase(Locale.ROOT);
        String normPattern = pattern.trim().toUpperCase(Locale.ROOT);
        if (!normPattern.contains("*")) {
            return normTarget.equals(normPattern);
        }
        if (normPattern.startsWith("*") && normPattern.endsWith("*") && normPattern.length() > 1) {
            String inner = normPattern.substring(1, normPattern.length() - 1);
            return normTarget.contains(inner);
        }
        if (normPattern.startsWith("*")) {
            return normTarget.endsWith(normPattern.substring(1));
        }
        if (normPattern.endsWith("*")) {
            return normTarget.startsWith(normPattern.substring(0, normPattern.length() - 1));
        }
        int starIndex = normPattern.indexOf('*');
        String prefix = normPattern.substring(0, starIndex);
        String suffix = normPattern.substring(starIndex + 1);
        return normTarget.length() >= prefix.length() + suffix.length()
                && normTarget.startsWith(prefix)
                && normTarget.endsWith(suffix);
    }

    private static boolean hasNestedContainerItems(ItemStack item) {
        if (!item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof BundleMeta bundleMeta && bundleMeta.hasItems()) {
            return true;
        }
        if (meta instanceof BlockStateMeta blockStateMeta) {
            BlockState state = blockStateMeta.getBlockState();
            if (state instanceof InventoryHolder holder) {
                for (ItemStack inner : holder.getInventory().getContents()) {
                    if (inner != null && !inner.getType().isAir()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static List<String> extractPdcKeys(ItemStack item) {
        if (!item.hasItemMeta()) {
            return List.of();
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        List<String> keys = new ArrayList<>();
        for (NamespacedKey key : pdc.getKeys()) {
            keys.add(key.asString());
        }
        return keys;
    }

    private static List<String> extractPlainLoreLines(ItemStack item) {
        if (!item.hasItemMeta()) {
            return List.of();
        }
        ItemMeta meta = item.getItemMeta();
        var lore = meta.lore();
        if (lore == null || lore.isEmpty()) {
            return List.of();
        }
        var serializer = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
        List<String> lines = new ArrayList<>(lore.size());
        for (var component : lore) {
            lines.add(serializer.serialize(component));
        }
        return lines;
    }

    public static int getServerDataVersion() {
        return Bukkit.getUnsafe().getDataVersion();
    }
}
