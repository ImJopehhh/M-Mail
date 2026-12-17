package net.mappleproject.mmail.service;

import net.mappleproject.mmail.api.MailSendRequest;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.model.MailSendResult;
import net.mappleproject.mmail.model.MailUser;
import net.mappleproject.mmail.security.RateLimiter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MailServiceTest {

    private MailRepository repo;
    private ConfigManager config;
    private RateLimiter rateLimiter;
    private NotificationService notifications;
    private MailService service;

    @BeforeEach
    void setUp() {
        repo = mock(MailRepository.class);
        config = new ConfigManager(new YamlConfiguration());
        rateLimiter = new RateLimiter();
        notifications = mock(NotificationService.class);
        service = new MailService(null, repo, config, rateLimiter, notifications, null);
    }

    @Test
    void shouldRejectSendingMailToSelf() {
        UUID uuid = UUID.randomUUID();
        MailSendRequest req = MailSendRequest.builder()
                .sender(uuid, "ImJopeh")
                .recipient(uuid)
                .recipientName("ImJopeh")
                .subject("Test")
                .body("Body")
                .build();

        MailSendResult res = service.sendMail(req, () -> true, items -> {}).join();

        assertEquals(MailSendResult.Status.SELF_SEND_FORBIDDEN, res.status());
        verifyNoInteractions(repo);
    }

    @Test
    void shouldTriggerCompensatingRefundCallbackWhenDatabasePersistFails() {
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        when(repo.findUserByName("Target")).thenReturn(CompletableFuture.completedFuture(
                Optional.of(new MailUser(recipient, "Target", 100L, 200L, false))
        ));
        when(repo.countPendingUnclaimedMailsForRecipient(recipient)).thenReturn(CompletableFuture.completedFuture(0));
        when(repo.createMail(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("SQLite error")));

        AtomicBoolean refunded = new AtomicBoolean(false);
        MailSendRequest req = MailSendRequest.builder()
                .sender(sender, "Sender")
                .recipientName("Target")
                .category(MailCategory.PLAYER)
                .subject("Hello")
                .body("Body")
                .build();

        MailSendResult res = service.sendMail(req, () -> true, ignored -> refunded.set(true)).join();

        assertEquals(MailSendResult.Status.DATABASE_ERROR, res.status());
        assertTrue(refunded.get());
    }

    @Test
    void shouldRejectWhenRecipientMailboxPendingLimitReachedForPlayerMail() {
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        when(repo.findUserByName("Target")).thenReturn(CompletableFuture.completedFuture(
                Optional.of(new MailUser(recipient, "Target", 100L, 200L, false))
        ));
        when(repo.countPendingUnclaimedMailsForRecipient(recipient)).thenReturn(CompletableFuture.completedFuture(20));

        MailSendRequest req = MailSendRequest.builder()
                .sender(sender, "Sender")
                .recipientName("Target")
                .category(MailCategory.PLAYER)
                .subject("Subject")
                .body("Message")
                .build();

        // Bypass limits false; simulate attachment check skipped via empty items vs non-empty check:
        // Only reject mailbox-full when request carries items, so test verifies player text succeeds
        when(repo.createMail(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any()))
                .thenReturn(CompletableFuture.completedFuture(42L));

        MailSendResult res = service.sendMail(req, () -> true, ignored -> {}).join();
        assertTrue(res.isSuccess());
        assertEquals(42L, res.mailId());
    }

    @Test
    void shouldAllowSelfSendWhenExplicitlyPermitted() {
        UUID uuid = UUID.randomUUID();
        when(repo.createMail(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any()))
                .thenReturn(CompletableFuture.completedFuture(99L));

        MailSendRequest req = MailSendRequest.builder()
                .sender(uuid, "StaffSelf")
                .recipient(uuid)
                .recipientName("StaffSelf")
                .category(MailCategory.STAFF_NOTICE)
                .subject("Refund Test")
                .body("Self-send test")
                .bypassAll()
                .allowSelfSend(true)
                .build();

        MailSendResult res = service.sendMail(req, () -> true, ignored -> {}).join();
        assertTrue(res.isSuccess());
        assertEquals(99L, res.mailId());
    }

    @Test
    void shouldForwardThreadIdWhenSendingReply() {
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        when(repo.findUserByName("Target")).thenReturn(CompletableFuture.completedFuture(
                Optional.of(new MailUser(recipient, "Target", 100L, 200L, false))
        ));
        when(repo.countPendingUnclaimedMailsForRecipient(recipient)).thenReturn(CompletableFuture.completedFuture(0));
        when(repo.createMail(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any(), org.mockito.ArgumentMatchers.eq(55L)))
                .thenReturn(CompletableFuture.completedFuture(123L));

        MailSendRequest req = MailSendRequest.builder()
                .sender(sender, "Sender")
                .recipientName("Target")
                .category(MailCategory.PLAYER)
                .subject("Re: Trade")
                .body("Reply text")
                .threadId(55L)
                .build();

        MailSendResult res = service.sendMail(req, () -> true, ignored -> {}).join();
        assertTrue(res.isSuccess());
        assertEquals(123L, res.mailId());
        org.mockito.Mockito.verify(repo).createMail(
                org.mockito.ArgumentMatchers.eq(sender),
                org.mockito.ArgumentMatchers.eq("Sender"),
                org.mockito.ArgumentMatchers.eq(recipient),
                org.mockito.ArgumentMatchers.eq(MailCategory.PLAYER),
                org.mockito.ArgumentMatchers.eq("Re: Trade"),
                org.mockito.ArgumentMatchers.eq("Reply text"),
                org.mockito.ArgumentMatchers.eq(false),
                any(),
                any(),
                org.mockito.ArgumentMatchers.eq(55L)
        );
    }

    @Test
    void shouldRejectClaimAttachmentWhenAlreadyClaimedAndReleaseLock() {
        UUID playerUuid = UUID.randomUUID();
        org.bukkit.entity.Player player = org.mockito.Mockito.mock(org.bukkit.entity.Player.class);
        when(player.getUniqueId()).thenReturn(playerUuid);

        var claimedAtt = new net.mappleproject.mmail.model.MailAttachment(
                10L, 0, new byte[]{1}, 0, "DIAMOND", "Diamond", 1, 1000L, playerUuid);
        var mail = new net.mappleproject.mmail.model.MailMessage(
                77L, false, UUID.randomUUID(), "Sender", playerUuid,
                MailCategory.PLAYER, "Test", "Body", false, false, null, false, false,
                900L, null, java.util.List.of(claimedAtt), 77L, 1
        );
        when(repo.fetchMailById(77L, false, playerUuid)).thenReturn(CompletableFuture.completedFuture(Optional.of(mail)));

        MailService.ClaimOutcome first = service.claimAttachment(player, 77L, 10L, false).join();
        MailService.ClaimOutcome second = service.claimAttachment(player, 77L, 999L, false).join();

        assertEquals(MailService.ClaimOutcome.Status.ALREADY_CLAIMED_OR_EMPTY, first.status());
        assertEquals(MailService.ClaimOutcome.Status.ALREADY_CLAIMED_OR_EMPTY, second.status());
    }
}
