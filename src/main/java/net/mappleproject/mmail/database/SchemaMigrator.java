package net.mappleproject.mmail.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public final class SchemaMigrator {

    private SchemaMigrator() {
    }

    public static void migrate(Connection conn, DatabaseManager.Dialect dialect) throws SQLException {
        boolean sqlite = dialect == DatabaseManager.Dialect.SQLITE;
        String autoIncPk = sqlite ? "INTEGER PRIMARY KEY AUTOINCREMENT" : "BIGINT PRIMARY KEY AUTO_INCREMENT";
        String blobType = sqlite ? "BLOB" : "MEDIUMBLOB";

        try (Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS mmail_users (
                        uuid CHAR(36) PRIMARY KEY,
                        username VARCHAR(16) NOT NULL,
                        username_lower VARCHAR(16) NOT NULL,
                        first_joined_at BIGINT NOT NULL,
                        last_seen_at BIGINT NOT NULL,
                        is_bedrock BOOLEAN NOT NULL DEFAULT FALSE
                    )
                    """);

            st.execute("""
                    CREATE TABLE IF NOT EXISTS mmail_messages (
                        id %s,
                        sender_uuid CHAR(36) NULL,
                        sender_name VARCHAR(32) NOT NULL,
                        recipient_uuid CHAR(36) NOT NULL,
                        category VARCHAR(32) NOT NULL,
                        subject VARCHAR(128) NOT NULL,
                        body TEXT NOT NULL,
                        is_read BOOLEAN NOT NULL DEFAULT FALSE,
                        requires_ack BOOLEAN NOT NULL DEFAULT FALSE,
                        acknowledged_at BIGINT NULL,
                        deleted_by_recipient BOOLEAN NOT NULL DEFAULT FALSE,
                        deleted_by_sender BOOLEAN NOT NULL DEFAULT FALSE,
                        created_at BIGINT NOT NULL,
                        expires_at BIGINT NULL
                    )
                    """.formatted(autoIncPk));

            st.execute("""
                    CREATE TABLE IF NOT EXISTS mmail_attachments (
                        id %s,
                        mail_id BIGINT NOT NULL,
                        slot_index INT NOT NULL,
                        item_bytes %s NOT NULL,
                        data_version INT NOT NULL,
                        material_hint VARCHAR(64) NOT NULL,
                        display_name_plain VARCHAR(256) NOT NULL,
                        amount INT NOT NULL,
                        claimed_at BIGINT NULL,
                        claimed_by CHAR(36) NULL,
                        CONSTRAINT fk_mmail_att_msg FOREIGN KEY (mail_id) REFERENCES mmail_messages(id) ON DELETE CASCADE
                    )
                    """.formatted(autoIncPk, blobType));

            st.execute("""
                    CREATE TABLE IF NOT EXISTS mmail_broadcasts (
                        id %s,
                        sender_uuid CHAR(36) NULL,
                        sender_name VARCHAR(32) NOT NULL,
                        category VARCHAR(32) NOT NULL,
                        subject VARCHAR(128) NOT NULL,
                        body TEXT NOT NULL,
                        target_scope VARCHAR(32) NOT NULL,
                        registered_before_ts BIGINT NOT NULL,
                        active_since_ts BIGINT NOT NULL,
                        created_at BIGINT NOT NULL,
                        expires_at BIGINT NULL
                    )
                    """.formatted(autoIncPk));

            st.execute("""
                    CREATE TABLE IF NOT EXISTS mmail_broadcast_attachments (
                        id %s,
                        broadcast_id BIGINT NOT NULL,
                        slot_index INT NOT NULL,
                        item_bytes %s NOT NULL,
                        data_version INT NOT NULL,
                        material_hint VARCHAR(64) NOT NULL,
                        display_name_plain VARCHAR(256) NOT NULL,
                        amount INT NOT NULL,
                        CONSTRAINT fk_mmail_bc_att FOREIGN KEY (broadcast_id) REFERENCES mmail_broadcasts(id) ON DELETE CASCADE
                    )
                    """.formatted(autoIncPk, blobType));

            st.execute("""
                    CREATE TABLE IF NOT EXISTS mmail_broadcast_claims (
                        broadcast_id BIGINT NOT NULL,
                        player_uuid CHAR(36) NOT NULL,
                        is_read BOOLEAN NOT NULL DEFAULT FALSE,
                        claimed_at BIGINT NULL,
                        deleted_at BIGINT NULL,
                        PRIMARY KEY (broadcast_id, player_uuid),
                        CONSTRAINT fk_mmail_bc_claim FOREIGN KEY (broadcast_id) REFERENCES mmail_broadcasts(id) ON DELETE CASCADE
                    )
                    """);

            st.execute("""
                    CREATE TABLE IF NOT EXISTS mmail_audit_log (
                        id %s,
                        actor_uuid CHAR(36) NULL,
                        target_uuid CHAR(36) NULL,
                        action VARCHAR(32) NOT NULL,
                        mail_id BIGINT NULL,
                        detail TEXT NOT NULL,
                        created_at BIGINT NOT NULL
                    )
                    """.formatted(autoIncPk));

            createIndexIfMissing(st, sqlite, "idx_mmail_users_name", "mmail_users", "username_lower");
            createIndexIfMissing(st, sqlite, "idx_mmail_msg_recip", "mmail_messages", "recipient_uuid, deleted_by_recipient, created_at");
            createIndexIfMissing(st, sqlite, "idx_mmail_msg_sender", "mmail_messages", "sender_uuid, deleted_by_sender, created_at");
            createIndexIfMissing(st, sqlite, "idx_mmail_att_mail", "mmail_attachments", "mail_id, claimed_at");
            createIndexIfMissing(st, sqlite, "idx_mmail_bc_time", "mmail_broadcasts", "created_at");
            createIndexIfMissing(st, sqlite, "idx_mmail_audit_time", "mmail_audit_log", "created_at");
        }
    }

    private static void createIndexIfMissing(Statement st, boolean sqlite, String idxName, String table, String cols) throws SQLException {
        if (sqlite) {
            st.execute("CREATE INDEX IF NOT EXISTS " + idxName + " ON " + table + " (" + cols + ")");
            return;
        }
        try {
            st.execute("CREATE INDEX " + idxName + " ON " + table + " (" + cols + ")");
        } catch (SQLException ex) {
            // MySQL error 1061 = duplicate key/index name
            if (ex.getErrorCode() != 1061) {
                throw ex;
            }
        }
    }
}
