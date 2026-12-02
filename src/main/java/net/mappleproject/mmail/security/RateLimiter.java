package net.mappleproject.mmail.security;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

public class RateLimiter {

    private static final long ONE_HOUR_MILLIS = 3_600_000L;

    private final LongSupplier clock;
    private final Map<UUID, Long> lastTextSend = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastItemSend = new ConcurrentHashMap<>();
    private final Map<UUID, Deque<ItemTimestamp>> hourlyItems = new ConcurrentHashMap<>();

    private record ItemTimestamp(long timestampMs, int count) {
    }

    public RateLimiter() {
        this(System::currentTimeMillis);
    }

    public RateLimiter(LongSupplier clock) {
        this.clock = clock;
    }

    public long checkTextCooldownSeconds(UUID playerUuid, int cooldownSeconds, boolean bypass) {
        return remainingCooldownSeconds(lastTextSend, playerUuid, cooldownSeconds, bypass);
    }

    public long checkItemCooldownSeconds(UUID playerUuid, int cooldownSeconds, boolean bypass) {
        return remainingCooldownSeconds(lastItemSend, playerUuid, cooldownSeconds, bypass);
    }

    public boolean canSendItemQuota(UUID playerUuid, int requestedItems, int maxPerHour, boolean bypass) {
        if (bypass || maxPerHour <= 0 || requestedItems <= 0) {
            return true;
        }
        long now = clock.getAsLong();
        Deque<ItemTimestamp> queue = hourlyItems.computeIfAbsent(playerUuid, ignored -> new ArrayDeque<>());
        synchronized (queue) {
            pruneOldEntries(queue, now);
            int used = 0;
            for (ItemTimestamp entry : queue) {
                used += entry.count();
            }
            return used + requestedItems <= maxPerHour;
        }
    }

    public void recordTextSend(UUID playerUuid) {
        lastTextSend.put(playerUuid, clock.getAsLong());
    }

    public void recordItemSend(UUID playerUuid, int itemCount) {
        long now = clock.getAsLong();
        lastTextSend.put(playerUuid, now);
        lastItemSend.put(playerUuid, now);
        if (itemCount > 0) {
            Deque<ItemTimestamp> queue = hourlyItems.computeIfAbsent(playerUuid, ignored -> new ArrayDeque<>());
            synchronized (queue) {
                pruneOldEntries(queue, now);
                queue.addLast(new ItemTimestamp(now, itemCount));
            }
        }
    }

    public void invalidate(UUID playerUuid) {
        lastTextSend.remove(playerUuid);
        lastItemSend.remove(playerUuid);
        hourlyItems.remove(playerUuid);
    }

    private long remainingCooldownSeconds(Map<UUID, Long> store, UUID playerUuid, int cooldownSeconds, boolean bypass) {
        if (bypass || cooldownSeconds <= 0) {
            return 0L;
        }
        Long last = store.get(playerUuid);
        if (last == null) {
            return 0L;
        }
        long elapsedMs = clock.getAsLong() - last;
        long requiredMs = cooldownSeconds * 1000L;
        if (elapsedMs >= requiredMs) {
            return 0L;
        }
        return (requiredMs - elapsedMs + 999L) / 1000L;
    }

    private static void pruneOldEntries(Deque<ItemTimestamp> queue, long now) {
        while (!queue.isEmpty() && now - queue.peekFirst().timestampMs() >= ONE_HOUR_MILLIS) {
            queue.pollFirst();
        }
    }
}
