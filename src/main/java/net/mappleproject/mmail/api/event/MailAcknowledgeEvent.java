package net.mappleproject.mmail.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public class MailAcknowledgeEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final long mailId;

    public MailAcknowledgeEvent(Player player, long mailId) {
        this.player = player;
        this.mailId = mailId;
    }

    public Player getPlayer() {
        return player;
    }

    public long getMailId() {
        return mailId;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
