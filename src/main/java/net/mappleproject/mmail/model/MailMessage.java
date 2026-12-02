package net.mappleproject.mmail.model;

import java.util.List;
import java.util.UUID;

public record MailMessage(
        long id,
        boolean broadcast,
        UUID senderUuid,
        String senderName,
        UUID recipientUuid,
        MailCategory category,
        String subject,
        String body,
        boolean read,
        boolean requiresAck,
        Long acknowledgedAt,
        boolean deletedByRecipient,
        boolean deletedBySender,
        long createdAt,
        Long expiresAt,
        List<MailAttachment> attachments
) {
    public MailMessage {
        attachments = attachments != null ? List.copyOf(attachments) : List.of();
        senderName = senderName != null ? senderName : "System";
        subject = subject != null ? subject : "(Tanpa Subjek)";
        body = body != null ? body : "";
    }

    public boolean isAcknowledged() {
        return acknowledgedAt != null;
    }

    public boolean hasUnclaimedItems() {
        return attachments.stream().anyMatch(att -> !att.isClaimed());
    }

    public long unclaimedCount() {
        return attachments.stream().filter(att -> !att.isClaimed()).count();
    }

    public boolean canDeleteByRecipient() {
        if (hasUnclaimedItems()) {
            return false;
        }
        return !requiresAck || isAcknowledged();
    }
}
