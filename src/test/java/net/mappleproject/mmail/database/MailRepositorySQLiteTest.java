package net.mappleproject.mmail.database;

import net.mappleproject.mmail.model.BroadcastScope;
import net.mappleproject.mmail.model.MailAttachment;
import net.mappleproject.mmail.model.MailCategory;
import net.mappleproject.mmail.model.MailFilter;
import net.mappleproject.mmail.model.MailMessage;
import net.mappleproject.mmail.model.MailUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class MailRepositorySQLiteTest {

    @TempDir
    Path tempDir;

    private DatabaseManager db;
    private MailRepository repo;

    @BeforeEach
    void setUp() throws Exception {
        File dbFile = tempDir.resolve("test-mmail.db").toFile();
        db = DatabaseManager.forSqlite(dbFile, Logger.getLogger("MMailTest"));
        db.initialize();
        repo = new MailRepository(db);
    }

    @AfterEach
    void tearDown() {
        if (db != null) {
            db.shutdown();
        }
    }

    @Test
    void shouldPersistAndAtomicallyClaimMailAttachmentOnlyOnce() throws Exception {
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        repo.upsertUser(sender, "SenderOne", false, 1000L).join();
        repo.upsertUser(recipient, "RecipOne", false, 1000L).join();

        MailAttachment att = new MailAttachment(0L, 0, new byte[]{1, 2, 3, 4}, 4000, "DIAMOND_SWORD", "Test Sword", 1, null, null);
        long mailId = repo.createMail(sender, "SenderOne", recipient, MailCategory.PLAYER, "Reward", "Please claim", false, null, List.of(att)).join();
        assertTrue(mailId > 0);

        List<MailAttachment> firstClaim = repo.claimMailAttachmentsAtomically(mailId, recipient, 2000L).join();
        List<MailAttachment> secondClaim = repo.claimMailAttachmentsAtomically(mailId, recipient, 2001L).join();

        assertEquals(1, firstClaim.size());
        assertTrue(secondClaim.isEmpty());
    }

    @Test
    void shouldBlockDeleteUntilStaffNoticeAcknowledged() throws Exception {
        UUID staff = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        repo.upsertUser(target, "TargetPlayer", false, 1000L).join();

        long mailId = repo.createMail(staff, "ModBudi", target, MailCategory.PUNISHMENT, "Warning", "Do not grief", true, null, List.of()).join();

        assertFalse(repo.softDeleteByRecipient(mailId, target).join());
        assertTrue(repo.acknowledgeMail(mailId, target, 5000L).join());
        assertTrue(repo.softDeleteByRecipient(mailId, target).join());

        List<MailMessage> inbox = repo.fetchInboxPage(target, MailFilter.ALL, "", 0, 10).join();
        assertTrue(inbox.isEmpty());
    }

    @Test
    void shouldIsolateBroadcastEligibilityByRegistrationTimestampAndPreventDoubleClaim() throws Exception {
        UUID oldUser = UUID.randomUUID();
        UUID newUser = UUID.randomUUID();
        repo.upsertUser(oldUser, "Veteran", false, 1000L).join();

        long broadcastTs = 5000L;
        MailAttachment reward = new MailAttachment(0L, 0, new byte[]{9, 8, 7}, 4000, "GOLDEN_APPLE", "Compensation", 5, null, null);
        long broadcastId = repo.createBroadcast(null, "Admin", MailCategory.ADMIN_COMPENSATION, "Compensation", "Sorry for the restart",
                BroadcastScope.ALL_REGISTERED, broadcastTs, 0L, null, List.of(reward)).join();

        repo.upsertUser(newUser, "NewbiePostIncident", false, 9000L).join();

        List<MailMessage> veteranInbox = repo.fetchInboxPage(oldUser, MailFilter.ALL, "", 0, 10).join();
        List<MailMessage> newbieInbox = repo.fetchInboxPage(newUser, MailFilter.ALL, "", 0, 10).join();

        assertEquals(1, veteranInbox.size());
        assertTrue(veteranInbox.get(0).broadcast());
        assertTrue(newbieInbox.isEmpty());

        List<MailAttachment> firstClaim = repo.claimBroadcastAttachmentsAtomically(broadcastId, oldUser, 6000L).join();
        List<MailAttachment> secondClaim = repo.claimBroadcastAttachmentsAtomically(broadcastId, oldUser, 6001L).join();

        assertEquals(1, firstClaim.size());
        assertTrue(secondClaim.isEmpty());
    }

    @Test
    void shouldKeepSentBoxIndependentFromRecipientDelete() throws Exception {
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        repo.upsertUser(sender, "Sender", false, 1000L).join();
        repo.upsertUser(recipient, "Recipient", false, 1000L).join();

        long mailId = repo.createMail(sender, "Sender", recipient, MailCategory.PLAYER, "Hello", "Message body", false, null, List.of()).join();
        assertTrue(repo.softDeleteByRecipient(mailId, recipient).join());

        List<MailMessage> senderSent = repo.fetchSentPage(sender, 0, 10).join();
        assertEquals(1, senderSent.size());
        assertTrue(repo.softDeleteBySender(mailId, sender).join());
        assertTrue(repo.fetchSentPage(sender, 0, 10).join().isEmpty());
    }

    @Test
    void shouldSearchUsersCaseInsensitivelyAndFetchStaffHistoryOnly() throws Exception {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        UUID u3 = UUID.randomUUID();
        repo.upsertUser(u1, "Joselyz", false, 3000L).join();
        repo.upsertUser(u2, "XxJosxX", false, 5000L).join();
        repo.upsertUser(u3, "Jos", false, 1000L).join();

        List<MailUser> matches = repo.searchRegisteredUsers("jOs", 15).join();
        assertEquals(3, matches.size());
        assertEquals("Jos", matches.get(0).username());
        assertEquals("Joselyz", matches.get(1).username());
        assertEquals("XxJosxX", matches.get(2).username());

        repo.createMail(u1, "Joselyz", u2, MailCategory.PLAYER, "Casual", "Hi", false, null, List.of()).join();
        repo.createMail(u1, "Joselyz", u2, MailCategory.STAFF_NOTICE, "Notice", "Official", true, null, List.of()).join();
        repo.createMail(u1, "Joselyz", u3, MailCategory.PUNISHMENT, "Warn", "Rules", true, null, List.of()).join();

        List<MailMessage> staffHistory = repo.fetchStaffMailHistory(10).join();
        assertEquals(2, staffHistory.size());
        assertTrue(staffHistory.stream().allMatch(m -> m.category().isStaffCategory()));
    }

    @Test
    void shouldOrderInboxChronologicallyWithPendingAckPinnedOnTop() throws Exception {
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        repo.upsertUser(sender, "Sender", false, 1000L).join();
        repo.upsertUser(recipient, "Recip", false, 1000L).join();

        repo.createMail(sender, "Sender", recipient, MailCategory.PUNISHMENT, "Urgent Ack", "Confirm this", true, null, List.of()).join();
        Thread.sleep(5);
        repo.createMail(sender, "Sender", recipient, MailCategory.PLAYER, "Older Unread", "First text", false, null, List.of()).join();
        Thread.sleep(5);
        long newerReadId = repo.createMail(sender, "Sender", recipient, MailCategory.PLAYER, "Newer Read", "Latest text", false, null, List.of()).join();
        repo.markRead(newerReadId, false, recipient).join();

        List<MailMessage> inbox = repo.fetchInboxPage(recipient, MailFilter.ALL, "", 0, 10).join();
        assertEquals(3, inbox.size());
        assertEquals("Urgent Ack", inbox.get(0).subject());
        assertEquals("Newer Read", inbox.get(1).subject());
        assertEquals("Older Unread", inbox.get(2).subject());
    }
}
