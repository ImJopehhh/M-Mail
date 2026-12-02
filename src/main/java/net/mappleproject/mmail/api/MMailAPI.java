package net.mappleproject.mmail.api;

import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.model.MailSendResult;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface MMailAPI {

    CompletableFuture<MailSendResult> sendMail(MailSendRequest request);

    CompletableFuture<Long> sendBroadcast(BroadcastRequest request);

    CompletableFuture<MailRepository.MailboxCounts> getMailboxCounts(UUID playerUuid);

    MailRepository.MailboxCounts getCachedMailboxCounts(UUID playerUuid);

    void openInbox(Player player);

    void openCompose(Player player, String prefilledRecipient);

    static MMailAPI get() {
        return Bukkit.getServicesManager().load(MMailAPI.class);
    }
}
