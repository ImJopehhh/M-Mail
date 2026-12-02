package net.mappleproject.mmail.api.event;

import net.mappleproject.mmail.model.MailCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public class MailReceiveEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();
    private final Player recipient;
    private final long mailId;
    private final boolean broadcast;
    private final MailCategory category;
    private final String senderName;
    private final String subject;

    public MailReceiveEvent(Player recipient, long mailId, boolean broadcast, MailCategory category, String senderName, String subject) {
        this.recipient = recipient;
        this.mailId = mailId;
        this.broadcast = broadcast;
        this.category = category;
        this.senderName = senderName;
        this.subject = subject;
    }

    public Player getRecipient() {
        return recipient;
    }

    public long getMailId() {
        return mailId;
    }

    public boolean isBroadcast() {
        return broadcast;
    }

    public MailCategory getCategory() {
        return category;
    }

    public String getSenderName() {
        return senderName;
    }

    public String getSubject() {
        return subject;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
