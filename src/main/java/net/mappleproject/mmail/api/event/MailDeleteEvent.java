package net.mappleproject.mmail.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public class MailDeleteEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final long mailId;
    private final boolean broadcast;
    private boolean cancelled;

    public MailDeleteEvent(Player player, long mailId, boolean broadcast) {
        this.player = player;
        this.mailId = mailId;
        this.broadcast = broadcast;
    }

    public Player getPlayer() {
        return player;
    }

    public long getMailId() {
        return mailId;
    }

    public boolean isBroadcast() {
        return broadcast;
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
