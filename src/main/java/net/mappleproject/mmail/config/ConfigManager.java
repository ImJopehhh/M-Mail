package net.mappleproject.mmail.config;

import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.security.ItemValidator;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ConfigManager {

    public record StaffTemplate(
            String id,
            MailCategory category,
            String subject,
            String body,
            boolean requireAck,
            int expireDays
    ) {
    }

    private FileConfiguration config;
    private ItemValidator.Rules itemRules;
    private Map<String, StaffTemplate> staffTemplates = Map.of();

    public ConfigManager(FileConfiguration config) {
        reload(config);
    }

    public void reload(FileConfiguration config) {
        this.config = config;
        this.itemRules = new ItemValidator.Rules(
                config.getBoolean("limits.item-attachment.enabled", true),
                config.getInt("limits.item-attachment.max-item-bytes", 32768),
                config.getBoolean("limits.item-attachment.block-nested-containers", true),
                config.getStringList("limits.item-attachment.blacklist-materials"),
                config.getStringList("limits.item-attachment.blacklist-pdc-keys"),
                config.getStringList("limits.item-attachment.blacklist-lore-contains")
        );

        Map<String, StaffTemplate> templates = new LinkedHashMap<>();
        ConfigurationSection sec = config.getConfigurationSection("staff-templates");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection item = sec.getConfigurationSection(key);
                if (item == null) {
                    continue;
                }
                MailCategory cat;
                try {
                    cat = MailCategory.valueOf(item.getString("category", "STAFF_NOTICE").toUpperCase());
                } catch (IllegalArgumentException ex) {
                    cat = MailCategory.STAFF_NOTICE;
                }
                templates.put(key, new StaffTemplate(
                        key,
                        cat,
                        item.getString("subject", "Official Staff Notice"),
                        item.getString("body", ""),
                        item.getBoolean("require-ack", true),
                        item.getInt("expire-days", 0)
                ));
            }
        }
        this.staffTemplates = Collections.unmodifiableMap(templates);
    }

    public String getDatabaseType() {
        return config.getString("database.type", "sqlite").toLowerCase();
    }

    public String getSqliteFileName() {
        return config.getString("database.sqlite.file", "mmail.db");
    }

    public String getMysqlHost() {
        return config.getString("database.mysql.host", "localhost");
    }

    public int getMysqlPort() {
        return config.getInt("database.mysql.port", 3306);
    }

    public String getMysqlDatabase() {
        return config.getString("database.mysql.database", "mmail");
    }

    public String getMysqlUsername() {
        return config.getString("database.mysql.username", "root");
    }

    public String getMysqlPassword() {
        return config.getString("database.mysql.password", "");
    }

    public boolean isMysqlUseSsl() {
        return config.getBoolean("database.mysql.use-ssl", false);
    }

    public int getMysqlPoolSize() {
        return config.getInt("database.mysql.pool-size", 10);
    }

    public boolean isSyncEnabled() {
        return config.getBoolean("database.sync.enabled", false);
    }

    public int getSyncPollIntervalSeconds() {
        return Math.max(3, config.getInt("database.sync.poll-interval-seconds", 10));
    }

    public int getDialogWidth() {
        return config.getInt("ui.dialog.width", 330);
    }

    public int getButtonWidth() {
        return config.getInt("ui.dialog.button-width", 140);
    }

    public int getButtonWide() {
        return config.getInt("ui.dialog.button-wide", 280);
    }

    public int getInboxPageSize() {
        return Math.max(1, Math.min(8, config.getInt("ui.inbox.page-size", 6)));
    }

    public String getToastMode() {
        return config.getString("notifications.toast.mode", "auto").toLowerCase();
    }

    public int getToastCoalesceSeconds() {
        return Math.max(1, config.getInt("notifications.toast.coalesce-seconds", 5));
    }

    public String getToastSoundName() {
        return config.getString("notifications.toast.sound", "ENTITY_EXPERIENCE_ORB_PICKUP");
    }

    public float getToastSoundVolume() {
        return (float) config.getDouble("notifications.toast.sound-volume", 0.7);
    }

    public float getToastSoundPitch() {
        return (float) config.getDouble("notifications.toast.sound-pitch", 1.2);
    }

    public boolean isJoinReminderEnabled() {
        return config.getBoolean("notifications.join-reminder.enabled", true);
    }

    public long getJoinReminderDelayTicks() {
        return Math.max(20L, config.getLong("notifications.join-reminder.delay-ticks", 100L));
    }

    public boolean isPeriodicReminderEnabled() {
        return config.getBoolean("notifications.periodic-reminder.enabled", true);
    }

    public int getPeriodicReminderIntervalSeconds() {
        return Math.max(60, config.getInt("notifications.periodic-reminder.interval-seconds", 600));
    }

    public int getMaxSubjectLength() {
        return Math.max(8, config.getInt("limits.text.max-subject-length", 64));
    }

    public int getMaxBodyLength() {
        return Math.max(32, config.getInt("limits.text.max-body-length", 1000));
    }

    public int getMaxBodyLines() {
        return Math.max(1, config.getInt("limits.text.max-body-lines", 20));
    }

    public int getTextSendCooldownSeconds() {
        return Math.max(0, config.getInt("limits.text.send-cooldown-seconds", 30));
    }

    public int getItemSendCooldownSeconds() {
        return Math.max(0, config.getInt("limits.item-attachment.send-cooldown-seconds", 60));
    }

    public int getDefaultMaxSlots() {
        return Math.max(1, config.getInt("limits.item-attachment.default-max-slots", 1));
    }

    public int getHardCapSlots() {
        return Math.max(1, Math.min(9, config.getInt("limits.item-attachment.hard-cap-slots", 9)));
    }

    public int resolveMaxSlots(Player player) {
        int hardCap = getHardCapSlots();
        if (player == null) {
            return Math.min(getDefaultMaxSlots(), hardCap);
        }
        if (player.hasPermission("mmail.send.item.bypass.limit") || player.hasPermission("mmail.admin") || player.hasPermission("mmail.staff")) {
            return hardCap;
        }
        int best = getDefaultMaxSlots();
        String prefix = "mmail.limit.slots.";
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            if (!info.getValue()) {
                continue;
            }
            String perm = info.getPermission().toLowerCase();
            if (perm.startsWith(prefix)) {
                try {
                    int val = Integer.parseInt(perm.substring(prefix.length()));
                    if (val > best) {
                        best = val;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return Math.min(best, hardCap);
    }

    public int getMaxPendingUnclaimedPerRecipient() {
        return Math.max(1, config.getInt("limits.item-attachment.max-pending-unclaimed-mails-per-recipient", 20));
    }

    public int getMaxSentItemsPerHour() {
        return Math.max(0, config.getInt("limits.item-attachment.max-sent-items-per-hour", 10));
    }

    public boolean isVaultCostEnabled() {
        return config.getBoolean("limits.item-attachment.vault-cost.enabled", false);
    }

    public double getVaultCostPerMail() {
        return Math.max(0.0, config.getDouble("limits.item-attachment.vault-cost.per-mail", 0.0));
    }

    public double getVaultCostPerItem() {
        return Math.max(0.0, config.getDouble("limits.item-attachment.vault-cost.per-item", 0.0));
    }

    public int getPlayerExpiryDays() {
        return Math.max(0, config.getInt("limits.expiry-days.player", 30));
    }

    public int getStaffExpiryDays() {
        return Math.max(0, config.getInt("limits.expiry-days.staff", 0));
    }

    public int getBroadcastExpiryDays() {
        return Math.max(0, config.getInt("limits.expiry-days.broadcast", 0));
    }

    public ItemValidator.Rules getItemRules() {
        return itemRules;
    }

    public Map<String, StaffTemplate> getStaffTemplates() {
        return staffTemplates;
    }

    public boolean isAuditEnabled() {
        return config.getBoolean("audit.enabled", true);
    }

    public int getAuditRetentionDays() {
        return Math.max(1, config.getInt("audit.retention-days", 90));
    }
}
