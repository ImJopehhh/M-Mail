package net.mappleproject.mmail.model;

import java.util.UUID;

public record AuditEntry(
        long id,
        UUID actorUuid,
        UUID targetUuid,
        String action,
        Long mailId,
        String detail,
        long createdAt
) {
}
