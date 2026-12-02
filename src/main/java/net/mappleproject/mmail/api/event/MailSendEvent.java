package net.mappleproject.mmail.api.event;

import net.mappleproject.mmail.model.MailCategory;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

public class MailSendEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();
    private final UUID senderUuid;
    private final String senderName;
    private final UUID recipientUuid;
    private final MailCategory category;
    private final String subject;
    private final int attachmentCount;
    private boolean cancelled;

    public MailSendEvent(UUID senderUuid, String senderName, UUID recipientUuid, MailCategory category, String subject, int attachmentCount) {
        this.senderUuid = senderUuid;
        this.senderName = senderName;
        this.recipientUuid = recipientUuid;
        this.category = category;
        this.subject = subject;
        this.attachmentCount = attachmentCount;
    }

    public UUID getSenderUuid() {
        return senderUuid;
    }

    public String getSenderName() {
        return senderName;
    }

    public UUID getRecipientUuid() {
        return recipientUuid;
    }

    public MailCategory getCategory() {
        return category;
    }

    public String getSubject() {
        return subject;
    }

    public int getAttachmentCount() {
        return attachmentCount;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
