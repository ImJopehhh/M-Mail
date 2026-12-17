package net.mappleproject.mmail.database;

import net.mappleproject.mmail.model.AuditEntry;
import net.mappleproject.mmail.model.BroadcastScope;
import net.mappleproject.mmail.model.MailAttachment;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.model.MailFilter;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.model.MailUser;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public class MailRepository {

    public record MailboxCounts(int unreadCount, int unclaimedCount, int pendingAckCount) {
    }

    public record ServerStats(int registeredUsers, long totalDirectMails, long activeBroadcasts) {
    }

    private final DatabaseManager db;

    public MailRepository(DatabaseManager db) {
        this.db = db;
    }

    public CompletableFuture<Void> upsertUser(UUID uuid, String username, boolean bedrock, long now) {
        return runAsync(() -> {
            String lower = username.toLowerCase(Locale.ROOT);
            String sql = db.getDialect() == DatabaseManager.Dialect.SQLITE
                    ? """
                    INSERT INTO mmail_users (uuid, username, username_lower, first_joined_at, last_seen_at, is_bedrock)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON CONFLICT(uuid) DO UPDATE SET
                        username = excluded.username,
                        username_lower = excluded.username_lower,
                        last_seen_at = excluded.last_seen_at,
                        is_bedrock = excluded.is_bedrock
                    """
                    : """
                    INSERT INTO mmail_users (uuid, username, username_lower, first_joined_at, last_seen_at, is_bedrock)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE
                        username = VALUES(username),
                        username_lower = VALUES(username_lower),
                        last_seen_at = VALUES(last_seen_at),
                        is_bedrock = VALUES(is_bedrock)
                    """;
            try (Connection conn = db.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, username);
                ps.setString(3, lower);
                ps.setLong(4, now);
                ps.setLong(5, now);
                ps.setBoolean(6, bedrock);
                ps.executeUpdate();
            }
            return null;
        });
    }

    public CompletableFuture<Optional<MailUser>> findUserByName(String username) {
        return runAsync(() -> {
            String sql = "SELECT uuid, username, first_joined_at, last_seen_at, is_bedrock FROM mmail_users WHERE username_lower = ? ORDER BY last_seen_at DESC LIMIT 1";
            try (Connection conn = db.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, username.toLowerCase(Locale.ROOT));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return Optional.of(mapUser(rs));
                    }
                    return Optional.empty();
                }
            }
        });
    }

    public CompletableFuture<List<MailUser>> searchRegisteredUsers(String query, int limit) {
        return runAsync(() -> {
            String norm = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
            int cappedLimit = Math.max(1, Math.min(50, limit));
            List<MailUser> results = new ArrayList<>();
            try (Connection conn = db.getConnection()) {
                if (norm.isEmpty()) {
                    String sql = "SELECT uuid, username, first_joined_at, last_seen_at, is_bedrock FROM mmail_users ORDER BY last_seen_at DESC LIMIT ?";
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setInt(1, cappedLimit);
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                results.add(mapUser(rs));
                            }
                        }
                    }
                } else {
                    String escaped = norm.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
                    String containsPattern = "%" + escaped + "%";
                    String prefixPattern = escaped + "%";
                    String sql = """
                            SELECT uuid, username, first_joined_at, last_seen_at, is_bedrock
                            FROM mmail_users
                            WHERE username_lower LIKE ? ESCAPE '\\'
                            ORDER BY CASE
                                WHEN username_lower = ? THEN 0
                                WHEN username_lower LIKE ? ESCAPE '\\' THEN 1
                                ELSE 2
                            END, last_seen_at DESC
                            LIMIT ?
                            """;
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, containsPattern);
                        ps.setString(2, norm);
                        ps.setString(3, prefixPattern);
                        ps.setInt(4, cappedLimit);
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                results.add(mapUser(rs));
                            }
                        }
                    }
                }
            }
            return results;
        });
    }

    public CompletableFuture<List<MailMessage>> fetchStaffMailHistory(int limit) {
        return runAsync(() -> {
            int capped = Math.max(1, Math.min(50, limit));
            String sql = """
                    SELECT * FROM mmail_messages
                    WHERE category IN ('STAFF_NOTICE', 'PUNISHMENT')
                    ORDER BY created_at DESC
                    LIMIT ?
                    """;
            try (Connection conn = db.getConnection()) {
                List<MailMessage> raw = new ArrayList<>();
                List<Long> ids = new ArrayList<>();
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setInt(1, capped);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            MailMessage m = mapDirectMessage(rs, List.of());
                            raw.add(m);
                            ids.add(m.id());
                        }
                    }
                }
                Map<Long, List<MailAttachment>> attMap = fetchMailAttachmentsSync(conn, ids);
                List<MailMessage> hydrated = new ArrayList<>(raw.size());
                for (MailMessage m : raw) {
                    hydrated.add(withAttachments(m, attMap.getOrDefault(m.id(), List.of())));
                }
                return hydrated;
            }
        });
    }

    public CompletableFuture<Long> createMail(UUID senderUuid, String senderName, UUID recipientUuid,
                                            MailCategory category, String subject, String body,
                                            boolean requiresAck, Long expiresAt,
                                            List<MailAttachment> attachments) {
        return createMail(senderUuid, senderName, recipientUuid, category, subject, body, requiresAck, expiresAt, attachments, null);
    }

    public CompletableFuture<Long> createMail(UUID senderUuid, String senderName, UUID recipientUuid,
                                            MailCategory category, String subject, String body,
                                            boolean requiresAck, Long expiresAt,
                                            List<MailAttachment> attachments, Long threadId) {
        return runAsync(() -> {
            long now = System.currentTimeMillis();
            try (Connection conn = db.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    long mailId;
                    String insertMail = """
                            INSERT INTO mmail_messages
                            (sender_uuid, sender_name, recipient_uuid, category, subject, body, is_read, requires_ack, acknowledged_at, deleted_by_recipient, deleted_by_sender, created_at, expires_at, thread_id)
                            VALUES (?, ?, ?, ?, ?, ?, FALSE, ?, NULL, FALSE, FALSE, ?, ?, ?)
                            """;
                    try (PreparedStatement ps = conn.prepareStatement(insertMail, Statement.RETURN_GENERATED_KEYS)) {
                        setNullableUuid(ps, 1, senderUuid);
                        ps.setString(2, senderName);
                        ps.setString(3, recipientUuid.toString());
                        ps.setString(4, category.name());
                        ps.setString(5, subject);
                        ps.setString(6, body);
                        ps.setBoolean(7, requiresAck);
                        ps.setLong(8, now);
                        setNullableLong(ps, 9, expiresAt);
                        setNullableLong(ps, 10, threadId);
                        ps.executeUpdate();
                        try (ResultSet keys = ps.getGeneratedKeys()) {
                            if (!keys.next()) {
                                throw new SQLException("Failed to obtain generated mail_id");
                            }
                            mailId = keys.getLong(1);
                        }
                    }

                    if (threadId == null) {
                        try (PreparedStatement up = conn.prepareStatement("UPDATE mmail_messages SET thread_id = ? WHERE id = ?")) {
                            up.setLong(1, mailId);
                            up.setLong(2, mailId);
                            up.executeUpdate();
                        }
                    }

                    if (attachments != null && !attachments.isEmpty()) {
                        String insertAtt = """
                                INSERT INTO mmail_attachments
                                (mail_id, slot_index, item_bytes, data_version, material_hint, display_name_plain, amount, claimed_at, claimed_by)
                                VALUES (?, ?, ?, ?, ?, ?, ?, NULL, NULL)
                                """;
                        try (PreparedStatement ps = conn.prepareStatement(insertAtt)) {
                            for (MailAttachment att : attachments) {
                                ps.setLong(1, mailId);
                                ps.setInt(2, att.slotIndex());
                                ps.setBytes(3, att.itemBytes());
                                ps.setInt(4, att.dataVersion());
                                ps.setString(5, att.materialHint());
                                ps.setString(6, att.displayNamePlain());
                                ps.setInt(7, att.amount());
                                ps.addBatch();
                            }
                            ps.executeBatch();
                        }
                    }

                    conn.commit();
                    return mailId;
                } catch (Throwable t) {
                    conn.rollback();
                    throw t;
                } finally {
                    conn.setAutoCommit(true);
                }
            }
        });
    }

    public CompletableFuture<Long> createBroadcast(UUID senderUuid, String senderName,
                                                 MailCategory category, String subject, String body,
                                                 BroadcastScope scope, long registeredBeforeTs,
                                                 long activeSinceTs, Long expiresAt,
                                                 List<MailAttachment> attachments) {
        return runAsync(() -> {
            long now = System.currentTimeMillis();
            try (Connection conn = db.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    long broadcastId;
                    String insertBc = """
                            INSERT INTO mmail_broadcasts
                            (sender_uuid, sender_name, category, subject, body, target_scope, registered_before_ts, active_since_ts, created_at, expires_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """;
                    try (PreparedStatement ps = conn.prepareStatement(insertBc, Statement.RETURN_GENERATED_KEYS)) {
                        setNullableUuid(ps, 1, senderUuid);
                        ps.setString(2, senderName);
                        ps.setString(3, category.name());
                        ps.setString(4, subject);
                        ps.setString(5, body);
                        ps.setString(6, scope.name());
                        ps.setLong(7, registeredBeforeTs);
                        ps.setLong(8, activeSinceTs);
                        ps.setLong(9, now);
                        setNullableLong(ps, 10, expiresAt);
                        ps.executeUpdate();
                        try (ResultSet keys = ps.getGeneratedKeys()) {
                            if (!keys.next()) {
                                throw new SQLException("Failed to obtain generated broadcast_id");
                            }
                            broadcastId = keys.getLong(1);
                        }
                    }

                    if (attachments != null && !attachments.isEmpty()) {
                        String insertAtt = """
                                INSERT INTO mmail_broadcast_attachments
                                (broadcast_id, slot_index, item_bytes, data_version, material_hint, display_name_plain, amount)
                                VALUES (?, ?, ?, ?, ?, ?, ?)
                                """;
                        try (PreparedStatement ps = conn.prepareStatement(insertAtt)) {
                            for (MailAttachment att : attachments) {
                                ps.setLong(1, broadcastId);
                                ps.setInt(2, att.slotIndex());
                                ps.setBytes(3, att.itemBytes());
                                ps.setInt(4, att.dataVersion());
                                ps.setString(5, att.materialHint());
                                ps.setString(6, att.displayNamePlain());
                                ps.setInt(7, att.amount());
                                ps.addBatch();
                            }
                            ps.executeBatch();
                        }
                    }

                    conn.commit();
                    return broadcastId;
                } catch (Throwable t) {
                    conn.rollback();
                    throw t;
                } finally {
                    conn.setAutoCommit(true);
                }
            }
        });
    }

    public CompletableFuture<Integer> countPendingUnclaimedMailsForRecipient(UUID recipientUuid) {
        return runAsync(() -> {
            long now = System.currentTimeMillis();
            String sql = """
                    SELECT COUNT(DISTINCT m.id)
                    FROM mmail_messages m
                    JOIN mmail_attachments a ON a.mail_id = m.id
                    WHERE m.recipient_uuid = ?
                      AND m.deleted_by_recipient = FALSE
                      AND a.claimed_at IS NULL
                      AND (m.expires_at IS NULL OR m.expires_at > ?)
                    """;
            try (Connection conn = db.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, recipientUuid.toString());
                ps.setLong(2, now);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });
    }

    public CompletableFuture<List<MailAttachment>> claimMailAttachmentsAtomically(long mailId, UUID claimantUuid, long claimTime) {
        return runAsync(() -> {
            try (Connection conn = db.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    String findUnclaimed = """
                            SELECT a.id FROM mmail_attachments a
                            JOIN mmail_messages m ON m.id = a.mail_id
                            WHERE a.mail_id = ?
                              AND a.claimed_at IS NULL
                              AND m.recipient_uuid = ?
                              AND m.deleted_by_recipient = FALSE
                              AND (m.expires_at IS NULL OR m.expires_at > ?)
                            ORDER BY a.slot_index ASC
                            """;
                    List<Long> targetIds = new ArrayList<>();
                    try (PreparedStatement ps = conn.prepareStatement(findUnclaimed)) {
                        ps.setLong(1, mailId);
                        ps.setString(2, claimantUuid.toString());
                        ps.setLong(3, claimTime);
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                targetIds.add(rs.getLong(1));
                            }
                        }
                    }
                    if (targetIds.isEmpty()) {
                        conn.commit();
                        return List.of();
                    }

                    List<MailAttachment> newlyClaimed = new ArrayList<>();
                    String claimOneSql = "UPDATE mmail_attachments SET claimed_at = ?, claimed_by = ? WHERE id = ? AND mail_id = ? AND claimed_at IS NULL";
                    List<Long> claimedIds = new ArrayList<>();
                    try (PreparedStatement ps = conn.prepareStatement(claimOneSql)) {
                        for (Long attId : targetIds) {
                            ps.setLong(1, claimTime);
                            ps.setString(2, claimantUuid.toString());
                            ps.setLong(3, attId);
                            ps.setLong(4, mailId);
                            if (ps.executeUpdate() > 0) {
                                claimedIds.add(attId);
                            }
                        }
                    }
                    if (claimedIds.isEmpty()) {
                        conn.commit();
                        return List.of();
                    }
                    for (MailAttachment att : fetchMailAttachmentsSync(conn, List.of(mailId)).getOrDefault(mailId, List.of())) {
                        if (claimedIds.contains(att.id())) {
                            newlyClaimed.add(att);
                        }
                    }
                    try (PreparedStatement readPs = conn.prepareStatement("UPDATE mmail_messages SET is_read = TRUE WHERE id = ?")) {
                        readPs.setLong(1, mailId);
                        readPs.executeUpdate();
                    }
                    conn.commit();
                    return newlyClaimed;
                } catch (Throwable t) {
                    conn.rollback();
                    throw t;
                } finally {
                    conn.setAutoCommit(true);
                }
            }
        });
    }

    public CompletableFuture<List<MailAttachment>> claimSingleMailAttachmentAtomically(
            long mailId, long attachmentId, UUID claimantUuid, long claimTime) {
        return runAsync(() -> {
            try (Connection conn = db.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    String verifyAndClaim = """
                            UPDATE mmail_attachments
                            SET claimed_at = ?, claimed_by = ?
                            WHERE id = ?
                              AND mail_id = ?
                              AND claimed_at IS NULL
                              AND EXISTS (
                                  SELECT 1 FROM mmail_messages m
                                  WHERE m.id = mmail_attachments.mail_id
                                    AND m.recipient_uuid = ?
                                    AND m.deleted_by_recipient = FALSE
                                    AND (m.expires_at IS NULL OR m.expires_at > ?)
                              )
                            """;
                    int affected;
                    try (PreparedStatement ps = conn.prepareStatement(verifyAndClaim)) {
                        ps.setLong(1, claimTime);
                        ps.setString(2, claimantUuid.toString());
                        ps.setLong(3, attachmentId);
                        ps.setLong(4, mailId);
                        ps.setString(5, claimantUuid.toString());
                        ps.setLong(6, claimTime);
                        affected = ps.executeUpdate();
                    }
                    if (affected != 1) {
                        conn.commit();
                        return List.of();
                    }
                    List<MailAttachment> claimed = new ArrayList<>(1);
                    for (MailAttachment att : fetchMailAttachmentsSync(conn, List.of(mailId)).getOrDefault(mailId, List.of())) {
                        if (att.id() == attachmentId) {
                            claimed.add(att);
                            break;
                        }
                    }
                    try (PreparedStatement readPs = conn.prepareStatement("UPDATE mmail_messages SET is_read = TRUE WHERE id = ?")) {
                        readPs.setLong(1, mailId);
                        readPs.executeUpdate();
                    }
                    conn.commit();
                    return claimed;
                } catch (Throwable t) {
                    conn.rollback();
                    throw t;
                } finally {
                    conn.setAutoCommit(true);
                }
            }
        });
    }

    public CompletableFuture<Void> rollbackMailClaim(long mailId, UUID claimantUuid) {
        return runAsync(() -> {
            String sql = "UPDATE mmail_attachments SET claimed_at = NULL, claimed_by = NULL WHERE mail_id = ? AND claimed_by = ?";
            try (Connection conn = db.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, mailId);
                ps.setString(2, claimantUuid.toString());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public CompletableFuture<Void> rollbackMailAttachments(long mailId, List<Long> attachmentIds, UUID claimantUuid) {
        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        return runAsync(() -> {
            String placeholders = String.join(",", Collections.nCopies(attachmentIds.size(), "?"));
            String sql = "UPDATE mmail_attachments SET claimed_at = NULL, claimed_by = NULL WHERE mail_id = ? AND claimed_by = ? AND id IN (" + placeholders + ")";
            try (Connection conn = db.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, mailId);
                ps.setString(2, claimantUuid.toString());
                for (int i = 0; i < attachmentIds.size(); i++) {
                    ps.setLong(3 + i, attachmentIds.get(i));
                }
                ps.executeUpdate();
            }
            return null;
        });
    }

    public CompletableFuture<List<MailAttachment>> claimBroadcastAttachmentsAtomically(long broadcastId, UUID playerUuid, long claimTime) {
        return runAsync(() -> {
            try (Connection conn = db.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    if (!isBroadcastClaimableSync(conn, broadcastId, playerUuid, claimTime)) {
                        conn.commit();
                        return List.of();
                    }
                    String remainingSql = """
                            SELECT a.* FROM mmail_broadcast_attachments a
                            WHERE a.broadcast_id = ?
                              AND NOT EXISTS (
                                  SELECT 1 FROM mmail_broadcast_item_claims ic
                                  WHERE ic.attachment_id = a.id AND ic.player_uuid = ?
                              )
                            ORDER BY a.slot_index ASC
                            """;
                    List<MailAttachment> toClaim = new ArrayList<>();
                    try (PreparedStatement ps = conn.prepareStatement(remainingSql)) {
                        ps.setLong(1, broadcastId);
                        ps.setString(2, playerUuid.toString());
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                toClaim.add(new MailAttachment(
                                        rs.getLong("id"),
                                        rs.getInt("slot_index"),
                                        rs.getBytes("item_bytes"),
                                        rs.getInt("data_version"),
                                        rs.getString("material_hint"),
                                        rs.getString("display_name_plain"),
                                        rs.getInt("amount"),
                                        claimTime,
                                        playerUuid
                                ));
                            }
                        }
                    }
                    List<MailAttachment> newlyClaimed = new ArrayList<>();
                    for (MailAttachment att : toClaim) {
                        if (insertIgnoreBroadcastItemClaimSync(conn, broadcastId, att.id(), playerUuid, claimTime)) {
                            newlyClaimed.add(att);
                        }
                    }
                    if (newlyClaimed.isEmpty()) {
                        conn.commit();
                        return List.of();
                    }
                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE mmail_broadcast_claims SET claimed_at = ?, is_read = TRUE WHERE broadcast_id = ? AND player_uuid = ? AND claimed_at IS NULL AND deleted_at IS NULL")) {
                        ps.setLong(1, claimTime);
                        ps.setLong(2, broadcastId);
                        ps.setString(3, playerUuid.toString());
                        ps.executeUpdate();
                    }
                    conn.commit();
                    return newlyClaimed;
                } catch (Throwable t) {
                    conn.rollback();
                    throw t;
                } finally {
                    conn.setAutoCommit(true);
                }
            }
        });
    }

    public CompletableFuture<List<MailAttachment>> claimSingleBroadcastAttachmentAtomically(
            long broadcastId, long attachmentId, UUID playerUuid, long claimTime) {
        return runAsync(() -> {
            try (Connection conn = db.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    if (!isBroadcastClaimableSync(conn, broadcastId, playerUuid, claimTime)) {
                        conn.commit();
                        return List.of();
                    }
                    String attSql = "SELECT * FROM mmail_broadcast_attachments WHERE id = ? AND broadcast_id = ?";
                    MailAttachment target = null;
                    try (PreparedStatement ps = conn.prepareStatement(attSql)) {
                        ps.setLong(1, attachmentId);
                        ps.setLong(2, broadcastId);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) {
                                target = new MailAttachment(
                                        rs.getLong("id"),
                                        rs.getInt("slot_index"),
                                        rs.getBytes("item_bytes"),
                                        rs.getInt("data_version"),
                                        rs.getString("material_hint"),
                                        rs.getString("display_name_plain"),
                                        rs.getInt("amount"),
                                        claimTime,
                                        playerUuid
                                );
                            }
                        }
                    }
                    if (target == null || !insertIgnoreBroadcastItemClaimSync(conn, broadcastId, attachmentId, playerUuid, claimTime)) {
                        conn.commit();
                        return List.of();
                    }
                    try (PreparedStatement readPs = conn.prepareStatement(
                            "UPDATE mmail_broadcast_claims SET is_read = TRUE WHERE broadcast_id = ? AND player_uuid = ? AND deleted_at IS NULL")) {
                        readPs.setLong(1, broadcastId);
                        readPs.setString(2, playerUuid.toString());
                        readPs.executeUpdate();
                    }
                    String countRemainingSql = """
                            SELECT COUNT(*) FROM mmail_broadcast_attachments a
                            WHERE a.broadcast_id = ?
                              AND NOT EXISTS (
                                  SELECT 1 FROM mmail_broadcast_item_claims ic
                                  WHERE ic.attachment_id = a.id AND ic.player_uuid = ?
                              )
                            """;
                    int remaining = 1;
                    try (PreparedStatement ps = conn.prepareStatement(countRemainingSql)) {
                        ps.setLong(1, broadcastId);
                        ps.setString(2, playerUuid.toString());
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) {
                                remaining = rs.getInt(1);
                            }
                        }
                    }
                    if (remaining == 0) {
                        try (PreparedStatement ps = conn.prepareStatement(
                                "UPDATE mmail_broadcast_claims SET claimed_at = ?, is_read = TRUE WHERE broadcast_id = ? AND player_uuid = ? AND claimed_at IS NULL AND deleted_at IS NULL")) {
                            ps.setLong(1, claimTime);
                            ps.setLong(2, broadcastId);
                            ps.setString(3, playerUuid.toString());
                            ps.executeUpdate();
                        }
                    }
                    conn.commit();
                    return List.of(target);
                } catch (Throwable t) {
                    conn.rollback();
                    throw t;
                } finally {
                    conn.setAutoCommit(true);
                }
            }
        });
    }

    public CompletableFuture<Void> rollbackBroadcastClaim(long broadcastId, UUID playerUuid) {
        return runAsync(() -> {
            String sql = "UPDATE mmail_broadcast_claims SET claimed_at = NULL WHERE broadcast_id = ? AND player_uuid = ?";
            try (Connection conn = db.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, broadcastId);
                ps.setString(2, playerUuid.toString());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public CompletableFuture<Void> rollbackBroadcastItemClaims(long broadcastId, List<Long> attachmentIds, UUID playerUuid) {
        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        return runAsync(() -> {
            String placeholders = String.join(",", Collections.nCopies(attachmentIds.size(), "?"));
            String deleteSql = "DELETE FROM mmail_broadcast_item_claims WHERE broadcast_id = ? AND player_uuid = ? AND attachment_id IN (" + placeholders + ")";
            try (Connection conn = db.getConnection()) {
                try (PreparedStatement ps = conn.prepareStatement(deleteSql)) {
                    ps.setLong(1, broadcastId);
                    ps.setString(2, playerUuid.toString());
                    for (int i = 0; i < attachmentIds.size(); i++) {
                        ps.setLong(3 + i, attachmentIds.get(i));
                    }
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement("UPDATE mmail_broadcast_claims SET claimed_at = NULL WHERE broadcast_id = ? AND player_uuid = ?")) {
                    ps.setLong(1, broadcastId);
                    ps.setString(2, playerUuid.toString());
                    ps.executeUpdate();
                }
            }
            return null;
        });
    }

    public CompletableFuture<Boolean> markRead(long id, boolean broadcast, UUID recipientUuid) {
        return runAsync(() -> {
            try (Connection conn = db.getConnection()) {
                if (!broadcast) {
                    String sql = "UPDATE mmail_messages SET is_read = TRUE WHERE id = ? AND recipient_uuid = ?";
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setLong(1, id);
                        ps.setString(2, recipientUuid.toString());
                        return ps.executeUpdate() > 0;
                    }
                }
                conn.setAutoCommit(false);
                try {
                    insertIgnoreBroadcastClaimSync(conn, id, recipientUuid);
                    try (PreparedStatement ps = conn.prepareStatement("UPDATE mmail_broadcast_claims SET is_read = TRUE WHERE broadcast_id = ? AND player_uuid = ?")) {
                        ps.setLong(1, id);
                        ps.setString(2, recipientUuid.toString());
                        boolean updated = ps.executeUpdate() > 0;
                        conn.commit();
                        return updated;
                    }
                } catch (Throwable t) {
                    conn.rollback();
                    throw t;
                } finally {
                    conn.setAutoCommit(true);
                }
            }
        });
    }

    public CompletableFuture<Boolean> markThreadRead(long threadId, UUID recipientUuid) {
        return runAsync(() -> {
            String sql = "UPDATE mmail_messages SET is_read = TRUE WHERE (thread_id = ? OR id = ?) AND recipient_uuid = ? AND is_read = FALSE";
            try (Connection conn = db.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, threadId);
                ps.setLong(2, threadId);
                ps.setString(3, recipientUuid.toString());
                return ps.executeUpdate() > 0;
            }
        });
    }

    public CompletableFuture<Boolean> softDeleteThreadByRecipient(long threadId, UUID recipientUuid) {
        return runAsync(() -> {
            String checkUnclaimedSql = """
                    SELECT 1 FROM mmail_messages m
                    JOIN mmail_attachments a ON a.mail_id = m.id
                    WHERE (m.thread_id = ? OR m.id = ?)
                      AND m.recipient_uuid = ?
                      AND m.deleted_by_recipient = FALSE
                      AND a.claimed_at IS NULL
                    LIMIT 1
                    """;
            String checkUnackSql = """
                    SELECT 1 FROM mmail_messages
                    WHERE (thread_id = ? OR id = ?)
                      AND recipient_uuid = ?
                      AND deleted_by_recipient = FALSE
                      AND requires_ack = TRUE
                      AND acknowledged_at IS NULL
                    LIMIT 1
                    """;
            String deleteSql = """
                    UPDATE mmail_messages
                    SET deleted_by_recipient = TRUE
                    WHERE (thread_id = ? OR id = ?)
                      AND recipient_uuid = ?
                      AND deleted_by_recipient = FALSE
                    """;
            try (Connection conn = db.getConnection()) {
                try (PreparedStatement ps = conn.prepareStatement(checkUnclaimedSql)) {
                    ps.setLong(1, threadId);
                    ps.setLong(2, threadId);
                    ps.setString(3, recipientUuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            return false;
                        }
                    }
                }
                try (PreparedStatement ps = conn.prepareStatement(checkUnackSql)) {
                    ps.setLong(1, threadId);
                    ps.setLong(2, threadId);
                    ps.setString(3, recipientUuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            return false;
                        }
                    }
                }
                try (PreparedStatement ps = conn.prepareStatement(deleteSql)) {
                    ps.setLong(1, threadId);
                    ps.setLong(2, threadId);
                    ps.setString(3, recipientUuid.toString());
                    return ps.executeUpdate() > 0;
                }
            }
        });
    }

    public CompletableFuture<List<MailMessage>> fetchThreadMessages(long threadId, UUID viewerUuid) {
        return runAsync(() -> {
            long now = System.currentTimeMillis();
            String sql = """
                    SELECT * FROM mmail_messages
                    WHERE (thread_id = ? OR id = ?)
                      AND (expires_at IS NULL OR expires_at > ?)
                      AND ((recipient_uuid = ? AND deleted_by_recipient = FALSE)
                        OR (sender_uuid = ? AND deleted_by_sender = FALSE))
                    ORDER BY created_at DESC, id DESC
                    """;
            try (Connection conn = db.getConnection()) {
                List<MailMessage> raw = new ArrayList<>();
                List<Long> ids = new ArrayList<>();
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setLong(1, threadId);
                    ps.setLong(2, threadId);
                    ps.setLong(3, now);
                    ps.setString(4, viewerUuid.toString());
                    ps.setString(5, viewerUuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            MailMessage msg = mapDirectMessage(rs, List.of());
                            raw.add(msg);
                            ids.add(msg.id());
                        }
                    }
                }
                Map<Long, List<MailAttachment>> attMap = fetchMailAttachmentsSync(conn, ids);
                List<MailMessage> hydrated = new ArrayList<>(raw.size());
                int count = raw.size();
                for (MailMessage msg : raw) {
                    MailMessage withAtt = withAttachments(msg, attMap.getOrDefault(msg.id(), List.of()));
                    hydrated.add(withThreadCount(withAtt, count));
                }
                return hydrated;
            }
        });
    }

    public CompletableFuture<Integer> markAllNonAckRead(UUID recipientUuid) {
        return runAsync(() -> {
            long now = System.currentTimeMillis();
            int count = 0;
            try (Connection conn = db.getConnection()) {
                String sql = "UPDATE mmail_messages SET is_read = TRUE WHERE recipient_uuid = ? AND deleted_by_recipient = FALSE AND is_read = FALSE AND requires_ack = FALSE";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, recipientUuid.toString());
                    count += ps.executeUpdate();
                }

                String eligibleBc = """
                        SELECT b.id FROM mmail_broadcasts b
                        JOIN mmail_users u ON u.uuid = ?
                        LEFT JOIN mmail_broadcast_claims c ON c.broadcast_id = b.id AND c.player_uuid = u.uuid
                        WHERE u.first_joined_at <= b.registered_before_ts
                          AND u.last_seen_at >= b.active_since_ts
                          AND (b.expires_at IS NULL OR b.expires_at > ?)
                          AND (c.deleted_at IS NULL)
                          AND (c.is_read IS NULL OR c.is_read = FALSE)
                        """;
                List<Long> bcIds = new ArrayList<>();
                try (PreparedStatement ps = conn.prepareStatement(eligibleBc)) {
                    ps.setString(1, recipientUuid.toString());
                    ps.setLong(2, now);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            bcIds.add(rs.getLong(1));
                        }
                    }
                }
                for (long bcId : bcIds) {
                    insertIgnoreBroadcastClaimSync(conn, bcId, recipientUuid);
                    try (PreparedStatement up = conn.prepareStatement("UPDATE mmail_broadcast_claims SET is_read = TRUE WHERE broadcast_id = ? AND player_uuid = ?")) {
                        up.setLong(1, bcId);
                        up.setString(2, recipientUuid.toString());
                        count += up.executeUpdate();
                    }
                }
            }
            return count;
        });
    }

    public CompletableFuture<Boolean> acknowledgeMail(long mailId, UUID recipientUuid, long ackTime) {
        return runAsync(() -> {
            String sql = "UPDATE mmail_messages SET is_read = TRUE, acknowledged_at = ? WHERE id = ? AND recipient_uuid = ? AND acknowledged_at IS NULL";
            try (Connection conn = db.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, ackTime);
                ps.setLong(2, mailId);
                ps.setString(3, recipientUuid.toString());
                return ps.executeUpdate() > 0;
            }
        });
    }

    public CompletableFuture<Boolean> softDeleteByRecipient(long mailId, UUID recipientUuid) {
        return runAsync(() -> {
            String sql = """
                    UPDATE mmail_messages
                    SET deleted_by_recipient = TRUE
                    WHERE id = ?
                      AND recipient_uuid = ?
                      AND deleted_by_recipient = FALSE
                      AND (requires_ack = FALSE OR acknowledged_at IS NOT NULL)
                      AND NOT EXISTS (
                          SELECT 1 FROM mmail_attachments a WHERE a.mail_id = mmail_messages.id AND a.claimed_at IS NULL
                      )
                    """;
            try (Connection conn = db.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, mailId);
                ps.setString(2, recipientUuid.toString());
                return ps.executeUpdate() > 0;
            }
        });
    }

    public CompletableFuture<Boolean> softDeleteBroadcastByRecipient(long broadcastId, UUID playerUuid, long deletedAt) {
        return runAsync(() -> {
            try (Connection conn = db.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    boolean hasAttachments = !fetchBroadcastAttachmentsSync(conn, List.of(broadcastId), Map.of(), playerUuid)
                            .getOrDefault(broadcastId, List.of()).isEmpty();
                    insertIgnoreBroadcastClaimSync(conn, broadcastId, playerUuid);
                    String sql = hasAttachments
                            ? "UPDATE mmail_broadcast_claims SET deleted_at = ?, is_read = TRUE WHERE broadcast_id = ? AND player_uuid = ? AND claimed_at IS NOT NULL AND deleted_at IS NULL"
                            : "UPDATE mmail_broadcast_claims SET deleted_at = ?, is_read = TRUE WHERE broadcast_id = ? AND player_uuid = ? AND deleted_at IS NULL";
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setLong(1, deletedAt);
                        ps.setLong(2, broadcastId);
                        ps.setString(3, playerUuid.toString());
                        boolean ok = ps.executeUpdate() > 0;
                        conn.commit();
                        return ok;
                    }
                } catch (Throwable t) {
                    conn.rollback();
                    throw t;
                } finally {
                    conn.setAutoCommit(true);
                }
            }
        });
    }

    public CompletableFuture<Boolean> softDeleteBySender(long mailId, UUID senderUuid) {
        return runAsync(() -> {
            String sql = "UPDATE mmail_messages SET deleted_by_sender = TRUE WHERE id = ? AND sender_uuid = ? AND deleted_by_sender = FALSE";
            try (Connection conn = db.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, mailId);
                ps.setString(2, senderUuid.toString());
                return ps.executeUpdate() > 0;
            }
        });
    }

    public CompletableFuture<Optional<MailMessage>> fetchMailById(long id, boolean broadcast, UUID viewerUuid) {
        return runAsync(() -> {
            try (Connection conn = db.getConnection()) {
                if (!broadcast) {
                    String sql = "SELECT * FROM mmail_messages WHERE id = ?";
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setLong(1, id);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                return Optional.empty();
                            }
                            Map<Long, List<MailAttachment>> atts = fetchMailAttachmentsSync(conn, List.of(id));
                            return Optional.of(mapDirectMessage(rs, atts.getOrDefault(id, List.of())));
                        }
                    }
                }
                String sql = """
                        SELECT b.*, c.is_read AS c_read, c.claimed_at AS c_claimed, c.deleted_at AS c_deleted
                        FROM mmail_broadcasts b
                        LEFT JOIN mmail_broadcast_claims c ON c.broadcast_id = b.id AND c.player_uuid = ?
                        WHERE b.id = ?
                        """;
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, viewerUuid.toString());
                    ps.setLong(2, id);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            return Optional.empty();
                        }
                        Long claimedAt = getNullableLong(rs, "c_claimed");
                        Map<Long, Long> claimTimes = claimedAt != null ? Map.of(id, claimedAt) : Map.of();
                        Map<Long, List<MailAttachment>> atts = fetchBroadcastAttachmentsSync(conn, List.of(id), claimTimes, viewerUuid);
                        return Optional.of(mapBroadcastMessage(rs, viewerUuid, atts.getOrDefault(id, List.of())));
                    }
                }
            }
        });
    }

    public CompletableFuture<List<MailMessage>> fetchInboxPage(UUID recipientUuid, MailFilter filter, String searchQuery, int offset, int limit) {
        return runAsync(() -> {
            long now = System.currentTimeMillis();
            String normSearch = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
            List<MailMessage> combined = new ArrayList<>();

            try (Connection conn = db.getConnection()) {
                if (filter != MailFilter.BROADCAST) {
                    String directSql = """
                            SELECT * FROM mmail_messages
                            WHERE recipient_uuid = ?
                              AND deleted_by_recipient = FALSE
                              AND (expires_at IS NULL OR expires_at > ?)
                            ORDER BY created_at DESC, id DESC
                            """;
                    List<MailMessage> rawDirect = new ArrayList<>();
                    List<Long> directIds = new ArrayList<>();
                    try (PreparedStatement ps = conn.prepareStatement(directSql)) {
                        ps.setString(1, recipientUuid.toString());
                        ps.setLong(2, now);
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                MailMessage msg = mapDirectMessage(rs, List.of());
                                rawDirect.add(msg);
                                directIds.add(msg.id());
                            }
                        }
                    }
                    Map<Long, List<MailAttachment>> attMap = fetchMailAttachmentsSync(conn, directIds);
                    Map<Long, List<MailMessage>> byThread = new LinkedHashMap<>();
                    List<Long> threadIds = new ArrayList<>();
                    for (MailMessage msg : rawDirect) {
                        MailMessage hydrated = withAttachments(msg, attMap.getOrDefault(msg.id(), List.of()));
                        long tid = hydrated.effectiveThreadId();
                        byThread.computeIfAbsent(tid, k -> {
                            threadIds.add(tid);
                            return new ArrayList<>();
                        }).add(hydrated);
                    }
                    Map<Long, Integer> visibleThreadCounts = fetchVisibleThreadCountsSync(conn, threadIds, recipientUuid, now);
                    for (Map.Entry<Long, List<MailMessage>> entry : byThread.entrySet()) {
                        List<MailMessage> msgsInThread = entry.getValue();
                        MailMessage latest = msgsInThread.get(0);
                        boolean anyUnread = false;
                        boolean anyPendingAck = false;
                        List<MailAttachment> combinedAtts = new ArrayList<>();
                        for (MailMessage m : msgsInThread) {
                            if (!m.read()) {
                                anyUnread = true;
                            }
                            if (m.requiresAck() && !m.isAcknowledged()) {
                                anyPendingAck = true;
                            }
                            combinedAtts.addAll(m.attachments());
                        }
                        int count = visibleThreadCounts.getOrDefault(entry.getKey(), msgsInThread.size());
                        MailMessage grouped = new MailMessage(
                                latest.id(),
                                false,
                                latest.senderUuid(),
                                latest.senderName(),
                                latest.recipientUuid(),
                                latest.category(),
                                latest.subject(),
                                latest.body(),
                                !anyUnread,
                                latest.requiresAck() || anyPendingAck,
                                anyPendingAck ? null : latest.acknowledgedAt(),
                                latest.deletedByRecipient(),
                                latest.deletedBySender(),
                                latest.createdAt(),
                                latest.expiresAt(),
                                combinedAtts,
                                entry.getKey(),
                                count
                        );
                        if (matchesFilterAndSearch(grouped, filter, normSearch)) {
                            combined.add(grouped);
                        }
                    }
                }

                if (filter != MailFilter.STAFF) {
                    String bcSql = """
                            SELECT b.*, c.is_read AS c_read, c.claimed_at AS c_claimed, c.deleted_at AS c_deleted
                            FROM mmail_broadcasts b
                            JOIN mmail_users u ON u.uuid = ?
                            LEFT JOIN mmail_broadcast_claims c ON c.broadcast_id = b.id AND c.player_uuid = u.uuid
                            WHERE u.first_joined_at <= b.registered_before_ts
                              AND u.last_seen_at >= b.active_since_ts
                              AND (b.expires_at IS NULL OR b.expires_at > ?)
                              AND c.deleted_at IS NULL
                            ORDER BY b.created_at DESC
                            """;
                    List<MailMessage> rawBc = new ArrayList<>();
                    List<Long> bcIds = new ArrayList<>();
                    Map<Long, Long> claimTimes = new HashMap<>();
                    try (PreparedStatement ps = conn.prepareStatement(bcSql)) {
                        ps.setString(1, recipientUuid.toString());
                        ps.setLong(2, now);
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                long bcId = rs.getLong("id");
                                Long claimedAt = getNullableLong(rs, "c_claimed");
                                if (claimedAt != null) {
                                    claimTimes.put(bcId, claimedAt);
                                }
                                rawBc.add(mapBroadcastMessage(rs, recipientUuid, List.of()));
                                bcIds.add(bcId);
                            }
                        }
                    }
                    Map<Long, List<MailAttachment>> bcAttMap = fetchBroadcastAttachmentsSync(conn, bcIds, claimTimes, recipientUuid);
                    for (MailMessage msg : rawBc) {
                        MailMessage hydrated = withAttachments(msg, bcAttMap.getOrDefault(msg.id(), List.of()));
                        if (matchesFilterAndSearch(hydrated, filter, normSearch)) {
                            combined.add(hydrated);
                        }
                    }
                }
            }

            combined.sort(Comparator
                    .comparing((MailMessage m) -> !(m.requiresAck() && !m.isAcknowledged()))
                    .thenComparing(Comparator.comparingLong(MailMessage::createdAt).reversed())
                    .thenComparing(Comparator.comparingLong(MailMessage::id).reversed()));

            if (offset >= combined.size()) {
                return List.of();
            }
            int end = Math.min(combined.size(), offset + Math.max(1, limit));
            return new ArrayList<>(combined.subList(offset, end));
        });
    }

    public CompletableFuture<List<MailMessage>> fetchSentPage(UUID senderUuid, int offset, int limit) {
        return runAsync(() -> {
            String sql = """
                    SELECT * FROM mmail_messages
                    WHERE sender_uuid = ? AND deleted_by_sender = FALSE
                    ORDER BY created_at DESC
                    LIMIT ? OFFSET ?
                    """;
            List<MailMessage> raw = new ArrayList<>();
            List<Long> ids = new ArrayList<>();
            try (Connection conn = db.getConnection()) {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, senderUuid.toString());
                    ps.setInt(2, Math.max(1, limit));
                    ps.setInt(3, Math.max(0, offset));
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            MailMessage m = mapDirectMessage(rs, List.of());
                            raw.add(m);
                            ids.add(m.id());
                        }
                    }
                }
                Map<Long, List<MailAttachment>> attMap = fetchMailAttachmentsSync(conn, ids);
                List<MailMessage> hydrated = new ArrayList<>(raw.size());
                for (MailMessage m : raw) {
                    hydrated.add(withAttachments(m, attMap.getOrDefault(m.id(), List.of())));
                }
                return hydrated;
            }
        });
    }

    public CompletableFuture<List<MailMessage>> inspectTargetMailbox(UUID targetUuid, int limit) {
        return runAsync(() -> {
            String sql = "SELECT * FROM mmail_messages WHERE recipient_uuid = ? ORDER BY created_at DESC LIMIT ?";
            List<MailMessage> raw = new ArrayList<>();
            List<Long> ids = new ArrayList<>();
            try (Connection conn = db.getConnection()) {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, targetUuid.toString());
                    ps.setInt(2, Math.max(1, limit));
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            MailMessage m = mapDirectMessage(rs, List.of());
                            raw.add(m);
                            ids.add(m.id());
                        }
                    }
                }
                Map<Long, List<MailAttachment>> attMap = fetchMailAttachmentsSync(conn, ids);
                List<MailMessage> hydrated = new ArrayList<>(raw.size());
                for (MailMessage m : raw) {
                    hydrated.add(withAttachments(m, attMap.getOrDefault(m.id(), List.of())));
                }
                return hydrated;
            }
        });
    }

    public CompletableFuture<MailboxCounts> fetchMailboxCounts(UUID playerUuid) {
        return fetchInboxPage(playerUuid, MailFilter.ALL, "", 0, 500).thenApply(messages -> {
            int unread = 0;
            int unclaimed = 0;
            int pendingAck = 0;
            for (MailMessage m : messages) {
                if (!m.read()) {
                    unread++;
                }
                unclaimed += (int) m.unclaimedCount();
                if (m.requiresAck() && !m.isAcknowledged()) {
                    pendingAck++;
                }
            }
            return new MailboxCounts(unread, unclaimed, pendingAck);
        });
    }

    public CompletableFuture<Void> recordAudit(UUID actorUuid, UUID targetUuid, String action, Long mailId, String detail) {
        return runAsync(() -> {
            String sql = "INSERT INTO mmail_audit_log (actor_uuid, target_uuid, action, mail_id, detail, created_at) VALUES (?, ?, ?, ?, ?, ?)";
            try (Connection conn = db.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                setNullableUuid(ps, 1, actorUuid);
                setNullableUuid(ps, 2, targetUuid);
                ps.setString(3, action);
                setNullableLong(ps, 4, mailId);
                ps.setString(5, detail != null ? detail : "");
                ps.setLong(6, System.currentTimeMillis());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public CompletableFuture<List<AuditEntry>> fetchRecentAudit(int limit) {
        return runAsync(() -> {
            String sql = "SELECT * FROM mmail_audit_log ORDER BY created_at DESC LIMIT ?";
            List<AuditEntry> list = new ArrayList<>();
            try (Connection conn = db.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, Math.max(1, limit));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(new AuditEntry(
                                rs.getLong("id"),
                                parseNullableUuid(rs.getString("actor_uuid")),
                                parseNullableUuid(rs.getString("target_uuid")),
                                rs.getString("action"),
                                getNullableLong(rs, "mail_id"),
                                rs.getString("detail"),
                                rs.getLong("created_at")
                        ));
                    }
                }
            }
            return list;
        });
    }

    public CompletableFuture<ServerStats> fetchServerStats() {
        return runAsync(() -> {
            long now = System.currentTimeMillis();
            try (Connection conn = db.getConnection()) {
                int users = queryCount(conn, "SELECT COUNT(*) FROM mmail_users");
                long direct = queryLongCount(conn, "SELECT COUNT(*) FROM mmail_messages");
                long bc = 0L;
                try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM mmail_broadcasts WHERE expires_at IS NULL OR expires_at > ?")) {
                    ps.setLong(1, now);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            bc = rs.getLong(1);
                        }
                    }
                }
                return new ServerStats(users, direct, bc);
            }
        });
    }

    public CompletableFuture<Integer> purgeExpiredRecords(long now, int auditRetentionDays) {
        return runAsync(() -> {
            int affected = 0;
            try (Connection conn = db.getConnection()) {
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM mmail_messages WHERE expires_at IS NOT NULL AND expires_at <= ?")) {
                    ps.setLong(1, now);
                    affected += ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM mmail_broadcasts WHERE expires_at IS NOT NULL AND expires_at <= ?")) {
                    ps.setLong(1, now);
                    affected += ps.executeUpdate();
                }
                if (auditRetentionDays > 0) {
                    long cutoff = now - (auditRetentionDays * 86_400_000L);
                    try (PreparedStatement ps = conn.prepareStatement("DELETE FROM mmail_audit_log WHERE created_at <= ?")) {
                        ps.setLong(1, cutoff);
                        affected += ps.executeUpdate();
                    }
                }
            }
            return affected;
        });
    }

    private boolean isBroadcastClaimableSync(Connection conn, long broadcastId, UUID playerUuid, long now) throws SQLException {
        String eligibilitySql = """
                SELECT 1 FROM mmail_broadcasts b
                JOIN mmail_users u ON u.uuid = ?
                WHERE b.id = ?
                  AND u.first_joined_at <= b.registered_before_ts
                  AND u.last_seen_at >= b.active_since_ts
                  AND (b.expires_at IS NULL OR b.expires_at > ?)
                """;
        try (PreparedStatement check = conn.prepareStatement(eligibilitySql)) {
            check.setString(1, playerUuid.toString());
            check.setLong(2, broadcastId);
            check.setLong(3, now);
            try (ResultSet rs = check.executeQuery()) {
                if (!rs.next()) {
                    return false;
                }
            }
        }
        insertIgnoreBroadcastClaimSync(conn, broadcastId, playerUuid);
        String statusSql = "SELECT claimed_at, deleted_at FROM mmail_broadcast_claims WHERE broadcast_id = ? AND player_uuid = ?";
        try (PreparedStatement ps = conn.prepareStatement(statusSql)) {
            ps.setLong(1, broadcastId);
            ps.setString(2, playerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return false;
                }
                return getNullableLong(rs, "claimed_at") == null && getNullableLong(rs, "deleted_at") == null;
            }
        }
    }

    private boolean insertIgnoreBroadcastItemClaimSync(Connection conn, long broadcastId, long attachmentId, UUID playerUuid, long claimTime) throws SQLException {
        String sql = db.getDialect() == DatabaseManager.Dialect.SQLITE
                ? "INSERT OR IGNORE INTO mmail_broadcast_item_claims (broadcast_id, attachment_id, player_uuid, claimed_at) VALUES (?, ?, ?, ?)"
                : "INSERT IGNORE INTO mmail_broadcast_item_claims (broadcast_id, attachment_id, player_uuid, claimed_at) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, broadcastId);
            ps.setLong(2, attachmentId);
            ps.setString(3, playerUuid.toString());
            ps.setLong(4, claimTime);
            return ps.executeUpdate() > 0;
        }
    }

    private void insertIgnoreBroadcastClaimSync(Connection conn, long broadcastId, UUID playerUuid) throws SQLException {
        String sql = db.getDialect() == DatabaseManager.Dialect.SQLITE
                ? "INSERT OR IGNORE INTO mmail_broadcast_claims (broadcast_id, player_uuid, is_read, claimed_at, deleted_at) VALUES (?, ?, FALSE, NULL, NULL)"
                : "INSERT IGNORE INTO mmail_broadcast_claims (broadcast_id, player_uuid, is_read, claimed_at, deleted_at) VALUES (?, ?, FALSE, NULL, NULL)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, broadcastId);
            ps.setString(2, playerUuid.toString());
            ps.executeUpdate();
        }
    }

    private Map<Long, List<MailAttachment>> fetchMailAttachmentsSync(Connection conn, List<Long> mailIds) throws SQLException {
        if (mailIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(mailIds.size(), "?"));
        String sql = "SELECT * FROM mmail_attachments WHERE mail_id IN (" + placeholders + ") ORDER BY slot_index ASC";
        Map<Long, List<MailAttachment>> map = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < mailIds.size(); i++) {
                ps.setLong(i + 1, mailIds.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long mailId = rs.getLong("mail_id");
                    MailAttachment att = new MailAttachment(
                            rs.getLong("id"),
                            rs.getInt("slot_index"),
                            rs.getBytes("item_bytes"),
                            rs.getInt("data_version"),
                            rs.getString("material_hint"),
                            rs.getString("display_name_plain"),
                            rs.getInt("amount"),
                            getNullableLong(rs, "claimed_at"),
                            parseNullableUuid(rs.getString("claimed_by"))
                    );
                    map.computeIfAbsent(mailId, ignored -> new ArrayList<>()).add(att);
                }
            }
        }
        return map;
    }

    private Map<Long, List<MailAttachment>> fetchBroadcastAttachmentsSync(
            Connection conn, List<Long> bcIds, Map<Long, Long> claimTimes, UUID viewerUuid) throws SQLException {
        if (bcIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(bcIds.size(), "?"));
        Map<Long, Long> perItemClaimTimes = new HashMap<>();
        String itemClaimsSql = "SELECT attachment_id, claimed_at FROM mmail_broadcast_item_claims WHERE player_uuid = ? AND broadcast_id IN (" + placeholders + ")";
        try (PreparedStatement ps = conn.prepareStatement(itemClaimsSql)) {
            ps.setString(1, viewerUuid.toString());
            for (int i = 0; i < bcIds.size(); i++) {
                ps.setLong(2 + i, bcIds.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    perItemClaimTimes.put(rs.getLong("attachment_id"), rs.getLong("claimed_at"));
                }
            }
        }

        String sql = "SELECT * FROM mmail_broadcast_attachments WHERE broadcast_id IN (" + placeholders + ") ORDER BY slot_index ASC";
        Map<Long, List<MailAttachment>> map = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < bcIds.size(); i++) {
                ps.setLong(i + 1, bcIds.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long attId = rs.getLong("id");
                    long bcId = rs.getLong("broadcast_id");
                    Long claimedAt = perItemClaimTimes.getOrDefault(attId, claimTimes.get(bcId));
                    MailAttachment att = new MailAttachment(
                            attId,
                            rs.getInt("slot_index"),
                            rs.getBytes("item_bytes"),
                            rs.getInt("data_version"),
                            rs.getString("material_hint"),
                            rs.getString("display_name_plain"),
                            rs.getInt("amount"),
                            claimedAt,
                            claimedAt != null ? viewerUuid : null
                    );
                    map.computeIfAbsent(bcId, ignored -> new ArrayList<>()).add(att);
                }
            }
        }
        return map;
    }

    private static boolean matchesFilterAndSearch(MailMessage msg, MailFilter filter, String normSearch) {
        boolean matchesFilter = switch (filter) {
            case ALL -> true;
            case UNREAD -> !msg.read();
            case HAS_ITEM -> msg.hasUnclaimedItems();
            case STAFF -> msg.category().isStaffCategory();
            case BROADCAST -> msg.broadcast();
        };
        if (!matchesFilter) {
            return false;
        }
        if (normSearch.isEmpty()) {
            return true;
        }
        return msg.senderName().toLowerCase(Locale.ROOT).contains(normSearch)
                || msg.subject().toLowerCase(Locale.ROOT).contains(normSearch);
    }

    private Map<Long, Integer> fetchVisibleThreadCountsSync(Connection conn, List<Long> threadIds,
                                                             UUID viewerUuid, long now) throws SQLException {
        if (threadIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(threadIds.size(), "?"));
        String sql = """
                SELECT COALESCE(thread_id, id) AS tid, COUNT(*) AS cnt
                FROM mmail_messages
                WHERE COALESCE(thread_id, id) IN (""" + placeholders + """
                )
                  AND (expires_at IS NULL OR expires_at > ?)
                  AND ((recipient_uuid = ? AND deleted_by_recipient = FALSE)
                    OR (sender_uuid = ? AND deleted_by_sender = FALSE))
                GROUP BY COALESCE(thread_id, id)
                """;
        Map<Long, Integer> counts = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int idx = 1;
            for (Long tid : threadIds) {
                ps.setLong(idx++, tid);
            }
            ps.setLong(idx++, now);
            ps.setString(idx++, viewerUuid.toString());
            ps.setString(idx, viewerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    counts.put(rs.getLong("tid"), rs.getInt("cnt"));
                }
            }
        }
        return counts;
    }

    private static MailMessage withAttachments(MailMessage msg, List<MailAttachment> atts) {
        return new MailMessage(
                msg.id(), msg.broadcast(), msg.senderUuid(), msg.senderName(),
                msg.recipientUuid(), msg.category(), msg.subject(), msg.body(),
                msg.read(), msg.requiresAck(), msg.acknowledgedAt(),
                msg.deletedByRecipient(), msg.deletedBySender(),
                msg.createdAt(), msg.expiresAt(), atts,
                msg.threadId(), msg.threadCount()
        );
    }

    private static MailMessage withThreadCount(MailMessage msg, int count) {
        return new MailMessage(
                msg.id(), msg.broadcast(), msg.senderUuid(), msg.senderName(),
                msg.recipientUuid(), msg.category(), msg.subject(), msg.body(),
                msg.read(), msg.requiresAck(), msg.acknowledgedAt(),
                msg.deletedByRecipient(), msg.deletedBySender(),
                msg.createdAt(), msg.expiresAt(), msg.attachments(),
                msg.threadId(), count
        );
    }

    private static MailUser mapUser(ResultSet rs) throws SQLException {
        return new MailUser(
                UUID.fromString(rs.getString("uuid")),
                rs.getString("username"),
                rs.getLong("first_joined_at"),
                rs.getLong("last_seen_at"),
                rs.getBoolean("is_bedrock")
        );
    }

    private static MailMessage mapDirectMessage(ResultSet rs, List<MailAttachment> attachments) throws SQLException {
        long id = rs.getLong("id");
        Long tidObj = getNullableLong(rs, "thread_id");
        long tid = tidObj != null && tidObj > 0 ? tidObj : id;
        return new MailMessage(
                id,
                false,
                parseNullableUuid(rs.getString("sender_uuid")),
                rs.getString("sender_name"),
                UUID.fromString(rs.getString("recipient_uuid")),
                MailCategory.valueOf(rs.getString("category")),
                rs.getString("subject"),
                rs.getString("body"),
                rs.getBoolean("is_read"),
                rs.getBoolean("requires_ack"),
                getNullableLong(rs, "acknowledged_at"),
                rs.getBoolean("deleted_by_recipient"),
                rs.getBoolean("deleted_by_sender"),
                rs.getLong("created_at"),
                getNullableLong(rs, "expires_at"),
                attachments,
                tid,
                1
        );
    }

    private static MailMessage mapBroadcastMessage(ResultSet rs, UUID viewerUuid, List<MailAttachment> attachments) throws SQLException {
        boolean read = false;
        Object readObj = rs.getObject("c_read");
        if (readObj != null) {
            read = rs.getBoolean("c_read");
        }
        long id = rs.getLong("id");
        return new MailMessage(
                id,
                true,
                parseNullableUuid(rs.getString("sender_uuid")),
                rs.getString("sender_name"),
                viewerUuid,
                MailCategory.valueOf(rs.getString("category")),
                rs.getString("subject"),
                rs.getString("body"),
                read,
                false,
                null,
                rs.getObject("c_deleted") != null,
                false,
                rs.getLong("created_at"),
                getNullableLong(rs, "expires_at"),
                attachments,
                id,
                1
        );
    }

    private int queryCount(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private long queryLongCount(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getLong(1) : 0L;
        }
    }

    private static void setNullableUuid(PreparedStatement ps, int idx, UUID uuid) throws SQLException {
        if (uuid == null) {
            ps.setNull(idx, Types.CHAR);
        } else {
            ps.setString(idx, uuid.toString());
        }
    }

    private static void setNullableLong(PreparedStatement ps, int idx, Long val) throws SQLException {
        if (val == null) {
            ps.setNull(idx, Types.BIGINT);
        } else {
            ps.setLong(idx, val);
        }
    }

    private static UUID parseNullableUuid(String raw) {
        return raw == null || raw.isBlank() ? null : UUID.fromString(raw);
    }

    private static Long getNullableLong(ResultSet rs, String column) throws SQLException {
        long val = rs.getLong(column);
        return rs.wasNull() ? null : val;
    }

    private <T> CompletableFuture<T> runAsync(SqlCallable<T> action) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return action.call();
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, db.getExecutor());
    }

    @FunctionalInterface
    private interface SqlCallable<T> {
        T call() throws Exception;
    }
}
