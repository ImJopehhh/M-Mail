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

    @Test
    void shouldGroupThreadedMessagesNewestFirstAndProtectThreadDeletion() throws Exception {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        repo.upsertUser(alice, "Alice", false, 1000L).join();
        repo.upsertUser(bob, "Bob", false, 1000L).join();

        long rootId = repo.createMail(alice, "Alice", bob, MailCategory.PLAYER, "Trade", "Message 1", false, null, List.of()).join();
        Thread.sleep(5);
        long reply1 = repo.createMail(bob, "Bob", alice, MailCategory.PLAYER, "Re: Trade", "Reply 2", false, null, List.of(), rootId).join();
        Thread.sleep(5);
        net.mappleproject.mmail.model.MailAttachment dummyItem = new net.mappleproject.mmail.model.MailAttachment(
                0L, 0, new byte[]{1, 2, 3}, 0, "DIAMOND", "Diamond", 1, null, null);
        long reply2 = repo.createMail(alice, "Alice", bob, MailCategory.PLAYER, "Re: Trade", "Reply 3 with item", false, null, List.of(dummyItem), rootId).join();

        // Bob's inbox collapses the thread into 1 entry showing latest message & total visible count 3
        List<MailMessage> bobInbox = repo.fetchInboxPage(bob, MailFilter.ALL, "", 0, 10).join();
        assertEquals(1, bobInbox.size());
        assertEquals(reply2, bobInbox.get(0).id());
        assertEquals(rootId, bobInbox.get(0).effectiveThreadId());
        assertEquals(3, bobInbox.get(0).threadCount());
        assertEquals(1, bobInbox.get(0).unclaimedCount());

        // Reading thread returns newest -> oldest
        List<MailMessage> threadForBob = repo.fetchThreadMessages(rootId, bob).join();
        assertEquals(3, threadForBob.size());
        assertEquals(reply2, threadForBob.get(0).id());
        assertEquals(reply1, threadForBob.get(1).id());
        assertEquals(rootId, threadForBob.get(2).id());

        // Mark thread read for Bob marks both rootId and reply2 as read
        assertTrue(repo.markThreadRead(rootId, bob).join());
        assertEquals(0, repo.fetchMailboxCounts(bob).join().unreadCount());

        // Cannot delete thread while reply2 still has unclaimed attachment
        assertTrue(!repo.softDeleteThreadByRecipient(rootId, bob).join());

        // Claim attachment then delete thread for Bob
        assertEquals(1, repo.claimMailAttachmentsAtomically(reply2, bob, System.currentTimeMillis()).join().size());
        assertTrue(repo.softDeleteThreadByRecipient(rootId, bob).join());
        assertTrue(repo.fetchInboxPage(bob, MailFilter.ALL, "", 0, 10).join().isEmpty());
    }

    @Test
    void shouldClaimSingleDirectMailItemSafelyAndProtectAgainstSpoofingAndRollbackDupe() throws Exception {
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        UUID attacker = UUID.randomUUID();
        repo.upsertUser(sender, "Sender", false, 1000L).join();
        repo.upsertUser(recipient, "Recipient", false, 1000L).join();
        repo.upsertUser(attacker, "Attacker", false, 1000L).join();

        var item1 = new net.mappleproject.mmail.model.MailAttachment(
                0L, 0, new byte[]{1, 2, 3}, 0, "DIAMOND", "Diamond", 1, null, null);
        var item2 = new net.mappleproject.mmail.model.MailAttachment(
                0L, 1, new byte[]{4, 5, 6}, 0, "EMERALD", "Emerald", 2, null, null);

        long mailId = repo.createMail(sender, "Sender", recipient, MailCategory.PLAYER, "Two Items", "Body", false, null, List.of(item1, item2)).join();
        long otherMailId = repo.createMail(sender, "Sender", attacker, MailCategory.PLAYER, "Other", "Body", false, null, List.of()).join();

        MailMessage loaded = repo.fetchMailById(mailId, false, recipient).join().orElseThrow();
        long att1Id = loaded.attachments().get(0).id();
        long att2Id = loaded.attachments().get(1).id();

        // Security: attacker cannot claim recipient's attachment & attachment cannot be claimed under wrong mailId
        assertTrue(repo.claimSingleMailAttachmentAtomically(mailId, att1Id, attacker, 2000L).join().isEmpty());
        assertTrue(repo.claimSingleMailAttachmentAtomically(otherMailId, att1Id, recipient, 2000L).join().isEmpty());

        // Claim only item #1
        List<MailAttachment> claimedFirst = repo.claimSingleMailAttachmentAtomically(mailId, att1Id, recipient, 2100L).join();
        assertEquals(1, claimedFirst.size());
        assertEquals(att1Id, claimedFirst.get(0).id());

        // Cannot re-claim item #1 or delete mail while item #2 is still unclaimed
        assertTrue(repo.claimSingleMailAttachmentAtomically(mailId, att1Id, recipient, 2200L).join().isEmpty());
        assertTrue(!repo.softDeleteByRecipient(mailId, recipient).join());

        // Claim All claims ONLY remaining item #2 (never dupes item #1)
        List<MailAttachment> claimedRest = repo.claimMailAttachmentsAtomically(mailId, recipient, 2300L).join();
        assertEquals(1, claimedRest.size());
        assertEquals(att2Id, claimedRest.get(0).id());

        // Rolling back ONLY item #2 keeps item #1 claimed
        repo.rollbackMailAttachments(mailId, List.of(att2Id), recipient).join();
        MailMessage afterRollback = repo.fetchMailById(mailId, false, recipient).join().orElseThrow();
        assertTrue(afterRollback.attachments().get(0).isClaimed());
        assertTrue(!afterRollback.attachments().get(1).isClaimed());

        // Claim item #2 -> now mail can be deleted
        assertEquals(1, repo.claimSingleMailAttachmentAtomically(mailId, att2Id, recipient, 2400L).join().size());
        assertTrue(repo.softDeleteByRecipient(mailId, recipient).join());
    }

    @Test
    void shouldClaimBroadcastItemsIndividuallyAndPreventConcurrentDoubleClaim() throws Exception {
        UUID admin = UUID.randomUUID();
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        repo.upsertUser(playerA, "PlayerA", false, 1000L).join();
        repo.upsertUser(playerB, "PlayerB", false, 1000L).join();

        var item1 = new net.mappleproject.mmail.model.MailAttachment(
                0L, 0, new byte[]{1, 2}, 0, "GOLD_INGOT", "Gold", 3, null, null);
        var item2 = new net.mappleproject.mmail.model.MailAttachment(
                0L, 1, new byte[]{3, 4}, 0, "IRON_INGOT", "Iron", 5, null, null);

        long bcId = repo.createBroadcast(admin, "Admin", MailCategory.ADMIN_BROADCAST, "Rewards", "Gift",
                BroadcastScope.ALL_REGISTERED, 5000L, 0L, null, List.of(item1, item2)).join();

        MailMessage bcForA = repo.fetchMailById(bcId, true, playerA).join().orElseThrow();
        long att1Id = bcForA.attachments().get(0).id();
        long att2Id = bcForA.attachments().get(1).id();

        // Concurrent race on broadcast item #1 for playerA: only 1 claim may succeed
        var f1 = repo.claimSingleBroadcastAttachmentAtomically(bcId, att1Id, playerA, 6000L);
        var f2 = repo.claimSingleBroadcastAttachmentAtomically(bcId, att1Id, playerA, 6001L);
        java.util.concurrent.CompletableFuture.allOf(f1, f2).join();
        assertEquals(1, f1.join().size() + f2.join().size());

        // PlayerA sees 1 claimed / 1 unclaimed; PlayerB still sees 2 unclaimed
        MailMessage aAfter = repo.fetchMailById(bcId, true, playerA).join().orElseThrow();
        MailMessage bAfter = repo.fetchMailById(bcId, true, playerB).join().orElseThrow();
        assertEquals(1L, aAfter.unclaimedCount());
        assertEquals(2L, bAfter.unclaimedCount());

        // PlayerA cannot delete broadcast while item #2 is unclaimed
        assertTrue(!repo.softDeleteBroadcastByRecipient(bcId, playerA, 6100L).join());

        // Rollback isolation check for broadcast item #2
        List<MailAttachment> remainingClaim = repo.claimBroadcastAttachmentsAtomically(bcId, playerA, 6200L).join();
        assertEquals(1, remainingClaim.size());
        assertEquals(att2Id, remainingClaim.get(0).id());
        repo.rollbackBroadcastItemClaims(bcId, List.of(att2Id), playerA).join();
        assertEquals(1L, repo.fetchMailById(bcId, true, playerA).join().orElseThrow().unclaimedCount());

        // Claim item #2 -> now playerA can delete broadcast
        assertEquals(1, repo.claimSingleBroadcastAttachmentAtomically(bcId, att2Id, playerA, 6300L).join().size());
        assertTrue(repo.softDeleteBroadcastByRecipient(bcId, playerA, 6400L).join());
    }
}
