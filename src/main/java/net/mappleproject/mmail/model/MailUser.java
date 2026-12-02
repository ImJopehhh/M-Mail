package net.mappleproject.mmail.model;

import java.util.UUID;

public record MailUser(
        UUID uuid,
        String username,
        long firstJoinedAt,
        long lastSeenAt,
        boolean bedrock
) {
}
