package net.mappleproject.mmail.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public class MailClaimEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();
    private final Player claimant;
    private final long mailId;
    private final boolean broadcast;
    private final int itemCount;
    private boolean cancelled;

    public MailClaimEvent(Player claimant, long mailId, boolean broadcast, int itemCount) {
        this.claimant = claimant;
        this.mailId = mailId;
        this.broadcast = broadcast;
        this.itemCount = itemCount;
    }

    public Player getClaimant() {
        return claimant;
    }

    public long getMailId() {
        return mailId;
    }

    public boolean isBroadcast() {
        return broadcast;
    }

    public int getItemCount() {
        return itemCount;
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
