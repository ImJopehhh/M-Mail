package net.mappleproject.mmail.integration.skript;

import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import net.mappleproject.mmail.api.MMailAPI;
import net.mappleproject.mmail.database.MailRepository;
import org.bukkit.OfflinePlayer;
import org.bukkit.event.Event;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ExprUnreadMailCount extends SimpleExpression<Number> {

    private boolean unclaimedMode;
    private Expression<OfflinePlayer> playerExpr;

    @SuppressWarnings("unchecked")
    @Override
    public boolean init(Expression<?>[] exprs, int matchedPattern, @NotNull Kleenean isDelayed, @NotNull SkriptParser.ParseResult parseResult) {
        this.unclaimedMode = matchedPattern == 1;
        this.playerExpr = (Expression<OfflinePlayer>) exprs[0];
        return true;
    }

    @Override
    protected Number @NotNull [] get(@NotNull Event event) {
        OfflinePlayer player = playerExpr.getSingle(event);
        MMailAPI api = SkriptHook.getApi();
        if (player == null || api == null) {
            return new Number[]{0};
        }
        MailRepository.MailboxCounts counts = api.getCachedMailboxCounts(player.getUniqueId());
        return new Number[]{unclaimedMode ? counts.unclaimedCount() : counts.unreadCount()};
    }

    @Override
    public boolean isSingle() {
        return true;
    }

    @Override
    public @NotNull Class<? extends Number> getReturnType() {
        return Number.class;
    }

    @Override
    public @NotNull String toString(@Nullable Event event, boolean debug) {
        return (unclaimedMode ? "unclaimed mmail item count of " : "unread mmail count of ") + playerExpr.toString(event, debug);
    }
}
