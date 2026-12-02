package net.mappleproject.mmail.security;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class RateLimiterTest {

    @Test
    void shouldEnforceTextCooldownAndExpireOverTime() {
        AtomicLong clock = new AtomicLong(1_000_000L);
        RateLimiter limiter = new RateLimiter(clock::get);
        UUID player = UUID.randomUUID();

        assertEquals(0L, limiter.checkTextCooldownSeconds(player, 30, false));
        limiter.recordTextSend(player);

        assertEquals(30L, limiter.checkTextCooldownSeconds(player, 30, false));

        clock.addAndGet(15_000L);
        assertEquals(15L, limiter.checkTextCooldownSeconds(player, 30, false));

        clock.addAndGet(15_000L);
        assertEquals(0L, limiter.checkTextCooldownSeconds(player, 30, false));
    }

    @Test
    void shouldBypassCooldownWhenPermissionGranted() {
        AtomicLong clock = new AtomicLong(1_000_000L);
        RateLimiter limiter = new RateLimiter(clock::get);
        UUID player = UUID.randomUUID();

        limiter.recordItemSend(player, 1);

        assertEquals(0L, limiter.checkItemCooldownSeconds(player, 60, true));
        assertTrue(limiter.canSendItemQuota(player, 99, 10, true));
    }

    @Test
    void shouldEnforceHourlyItemQuotaAndResetAfterOneHour() {
        AtomicLong clock = new AtomicLong(10_000_000L);
        RateLimiter limiter = new RateLimiter(clock::get);
        UUID player = UUID.randomUUID();

        assertTrue(limiter.canSendItemQuota(player, 6, 10, false));
        limiter.recordItemSend(player, 6);

        assertTrue(limiter.canSendItemQuota(player, 4, 10, false));
        assertFalse(limiter.canSendItemQuota(player, 5, 10, false));

        clock.addAndGet(3_600_001L);
        assertTrue(limiter.canSendItemQuota(player, 5, 10, false));
    }
}
