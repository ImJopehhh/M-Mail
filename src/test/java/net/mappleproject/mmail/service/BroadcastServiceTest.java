package net.mappleproject.mmail.service;

import net.mappleproject.mmail.api.BroadcastRequest;
import net.mappleproject.mmail.config.ConfigManager;
import net.mappleproject.mmail.database.MailRepository;
import net.mappleproject.mmail.model.BroadcastScope;
import net.mappleproject.mmail.model.MailCategory;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BroadcastServiceTest {

    private MailRepository repo;
    private ConfigManager config;
    private NotificationService notifications;
    private BroadcastService service;

    @BeforeEach
    void setUp() {
        repo = mock(MailRepository.class);
        config = new ConfigManager(new YamlConfiguration());
        notifications = mock(NotificationService.class);
        service = new BroadcastService(null, repo, config, notifications);
    }

    @Test
    void shouldCapRegisteredBeforeTimestampWhenIncludeFutureIsFalse() {
        when(repo.createBroadcast(any(), anyString(), any(), anyString(), anyString(),
                eq(BroadcastScope.ALL_REGISTERED), anyLong(), eq(0L), any(), anyList()))
                .thenReturn(CompletableFuture.completedFuture(7L));

        BroadcastRequest req = BroadcastRequest.builder()
                .sender(null, "Admin")
                .category(MailCategory.ADMIN_COMPENSATION)
                .scope(BroadcastScope.ALL_REGISTERED)
                .includeFuture(false)
                .subject("Compensation")
                .body("Sorry for downtime")
                .build();

        long id = service.sendBroadcast(req).join();

        assertEquals(7L, id);
        verify(repo).createBroadcast(isNull(), eq("Admin"), eq(MailCategory.ADMIN_COMPENSATION),
                eq("Compensation"), eq("Sorry for downtime"), eq(BroadcastScope.ALL_REGISTERED),
                longThat(ts -> ts > 0L && ts < Long.MAX_VALUE), eq(0L), isNull(), anyList());
    }

    @Test
    void shouldUseMaxRegisteredTimestampWhenIncludeFutureIsTrue() {
        when(repo.createBroadcast(any(), anyString(), any(), anyString(), anyString(),
                eq(BroadcastScope.ACTIVE_DAYS), eq(Long.MAX_VALUE), anyLong(), any(), anyList()))
                .thenReturn(CompletableFuture.completedFuture(8L));

        BroadcastRequest req = BroadcastRequest.builder()
                .sender(null, "Admin")
                .category(MailCategory.ADMIN_BROADCAST)
                .scope(BroadcastScope.ACTIVE_DAYS)
                .activeDays(14)
                .includeFuture(true)
                .subject("Event")
                .body("Welcome!")
                .build();

        long id = service.sendBroadcast(req).join();

        assertEquals(8L, id);
        verify(repo).createBroadcast(isNull(), eq("Admin"), eq(MailCategory.ADMIN_BROADCAST),
                eq("Event"), eq("Welcome!"), eq(BroadcastScope.ACTIVE_DAYS),
                eq(Long.MAX_VALUE), longThat(ts -> ts > 0L), isNull(), anyList());
    }
}
