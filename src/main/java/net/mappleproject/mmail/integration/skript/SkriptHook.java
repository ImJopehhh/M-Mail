package net.mappleproject.mmail.integration.skript;

import ch.njol.skript.Skript;
import ch.njol.skript.lang.ExpressionType;
import ch.njol.skript.registrations.EventValues;
import net.mappleproject.mmail.api.MMailAPI;
import net.mappleproject.mmail.api.event.MailReceiveEvent;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class SkriptHook {

    private static MMailAPI apiInstance;

    private SkriptHook() {
    }

    public static boolean register(JavaPlugin plugin, MMailAPI api) {
        apiInstance = api;
        if (!Skript.isAcceptRegistrations()) {
            plugin.getLogger().warning("Skript is not accepting registrations right now; skipping Skript syntax hook.");
            return false;
        }
        Skript.registerAddon(plugin);

        Skript.registerEffect(
                EffSendMail.class,
                "send mmail from %string% to %offlineplayer% with subject %string% [and] message %string% [with item %-itemstack%]",
                "send staff mmail from %string% to %offlineplayer% with subject %string% [and] message %string% [requiring ack %-boolean%] [with item %-itemstack%]"
        );
        Skript.registerEffect(
                EffSendBroadcastMail.class,
                "broadcast mmail from %string% with subject %string% [and] message %string% [with item %-itemstack%]"
        );
        Skript.registerExpression(
                ExprUnreadMailCount.class,
                Number.class,
                ExpressionType.PROPERTY,
                "[the] unread mmail count of %offlineplayer%",
                "[the] unclaimed mmail item count of %offlineplayer%"
        );
        Skript.registerEvent(
                "MMail Receive",
                EvtMailReceive.class,
                MailReceiveEvent.class,
                "mmail receive"
        );
        EventValues.registerEventValue(MailReceiveEvent.class, Player.class, MailReceiveEvent::getRecipient);
        EventValues.registerEventValue(MailReceiveEvent.class, String.class, MailReceiveEvent::getSubject);
        return true;
    }

    static MMailAPI getApi() {
        return apiInstance != null ? apiInstance : MMailAPI.get();
    }
}
