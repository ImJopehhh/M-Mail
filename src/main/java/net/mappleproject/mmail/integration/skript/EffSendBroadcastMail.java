package net.mappleproject.mmail.integration.skript;

import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.util.Kleenean;
import net.mappleproject.mmail.api.BroadcastRequest;
import net.mappleproject.mmail.api.MMailAPI;
import net.mappleproject.mmail.model.BroadcastScope;
import net.mappleproject.mmail.model.MailCategory;
import org.bukkit.event.Event;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class EffSendBroadcastMail extends Effect {

    private Expression<String> senderExpr;
    private Expression<String> subjectExpr;
    private Expression<String> messageExpr;
    private Expression<ItemStack> itemExpr;

    @SuppressWarnings("unchecked")
    @Override
    public boolean init(Expression<?>[] exprs, int matchedPattern, @NotNull Kleenean isDelayed, @NotNull SkriptParser.ParseResult parseResult) {
        this.senderExpr = (Expression<String>) exprs[0];
        this.subjectExpr = (Expression<String>) exprs[1];
        this.messageExpr = (Expression<String>) exprs[2];
        this.itemExpr = (Expression<ItemStack>) exprs[3];
        return true;
    }

    @Override
    protected void execute(@NotNull Event event) {
        MMailAPI api = SkriptHook.getApi();
        if (api == null) {
            return;
        }
        String sender = senderExpr.getSingle(event);
        String subject = subjectExpr.getSingle(event);
        String message = messageExpr.getSingle(event);
        if (subject == null || message == null) {
            return;
        }

        ItemStack item = itemExpr != null ? itemExpr.getSingle(event) : null;
        boolean hasItem = item != null && !item.getType().isAir();

        BroadcastRequest.Builder builder = BroadcastRequest.builder()
                .sender(null, sender != null ? sender : "Server")
                .category(hasItem ? MailCategory.ADMIN_COMPENSATION : MailCategory.ADMIN_BROADCAST)
                .scope(BroadcastScope.ALL_REGISTERED)
                .subject(subject)
                .body(message);

        if (hasItem) {
            builder.addItem(item);
        }
        api.sendBroadcast(builder.build());
    }

    @Override
    public @NotNull String toString(@Nullable Event event, boolean debug) {
        return "broadcast mmail with subject " + subjectExpr.toString(event, debug);
    }
}
