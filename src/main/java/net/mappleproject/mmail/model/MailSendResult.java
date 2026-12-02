package net.mappleproject.mmail.model;

public record MailSendResult(
        Status status,
        long mailId,
        String detail
) {
    public enum Status {
        SUCCESS,
        RECIPIENT_NOT_FOUND,
        SELF_SEND_FORBIDDEN,
        INVALID_INPUT,
        COOLDOWN_ACTIVE,
        QUOTA_EXCEEDED,
        MAILBOX_FULL,
        INSUFFICIENT_FUNDS,
        ITEM_REJECTED,
        CANCELLED_BY_EVENT,
        DATABASE_ERROR
    }

    public boolean isSuccess() {
        return status == Status.SUCCESS;
    }

    public static MailSendResult success(long mailId) {
        return new MailSendResult(Status.SUCCESS, mailId, "");
    }

    public static MailSendResult failure(Status status, String detail) {
        return new MailSendResult(status, -1L, detail != null ? detail : "");
    }
}
