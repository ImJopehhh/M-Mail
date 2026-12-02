package net.mappleproject.mmail.integration;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.service.MailService;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class PlaceholderApiHook extends PlaceholderExpansion {

    private final Plugin plugin;
    private final MailService mailService;

    public PlaceholderApiHook(Plugin plugin, MailService mailService) {
        this.plugin = plugin;
        this.mailService = mailService;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "mmail";
    }

    @Override
    public @NotNull String getAuthor() {
        return "mappleproject";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        if (player == null) {
            return "0";
        }
        MailRepository.MailboxCounts counts = mailService.getCachedCounts(player.getUniqueId());
        return switch (params.toLowerCase()) {
            case "unread" -> String.valueOf(counts.unreadCount());
            case "unclaimed" -> String.valueOf(counts.unclaimedCount());
            case "pending_ack" -> String.valueOf(counts.pendingAckCount());
            case "has_unread" -> counts.unreadCount() > 0 ? "true" : "false";
            default -> null;
        };
    }
}
