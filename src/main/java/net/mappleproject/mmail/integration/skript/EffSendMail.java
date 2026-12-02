package net.mappleproject.mmail.integration.skript;

import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.util.Kleenean;
import net.mappleproject.mmail.api.MMailAPI;
import net.mappleproject.mmail.api.MailSendRequest;
import net.mappleproject.mmail.model.MailCategory;
import org.bukkit.OfflinePlayer;
import org.bukkit.event.Event;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class EffSendMail extends Effect {

    private boolean staffMode;
    private Expression<String> senderExpr;
    private Expression<OfflinePlayer> targetExpr;
    private Expression<String> subjectExpr;
    private Expression<String> messageExpr;
    private Expression<Boolean> ackExpr;
    private Expression<ItemStack> itemExpr;

    @SuppressWarnings("unchecked")
    @Override
    public boolean init(Expression<?>[] exprs, int matchedPattern, @NotNull Kleenean isDelayed, @NotNull SkriptParser.ParseResult parseResult) {
        this.staffMode = matchedPattern == 1;
        this.senderExpr = (Expression<String>) exprs[0];
        this.targetExpr = (Expression<OfflinePlayer>) exprs[1];
        this.subjectExpr = (Expression<String>) exprs[2];
        this.messageExpr = (Expression<String>) exprs[3];
        if (staffMode) {
            this.ackExpr = (Expression<Boolean>) exprs[4];
            this.itemExpr = (Expression<ItemStack>) exprs[5];
        } else {
            this.itemExpr = (Expression<ItemStack>) exprs[4];
        }
        return true;
    }

    @Override
    protected void execute(@NotNull Event event) {
        MMailAPI api = SkriptHook.getApi();
        if (api == null) {
            return;
        }
        String sender = senderExpr.getSingle(event);
        OfflinePlayer target = targetExpr.getSingle(event);
        String subject = subjectExpr.getSingle(event);
        String message = messageExpr.getSingle(event);
        if (target == null || subject == null || message == null) {
            return;
        }

        MailSendRequest.Builder builder = MailSendRequest.builder()
                .sender(null, sender != null ? sender : "Server")
                .recipient(target.isOnline() || target.hasPlayedBefore() ? target.getUniqueId() : null)
                .recipientName(target.getName())
                .category(staffMode ? MailCategory.STAFF_NOTICE : MailCategory.PLAYER)
                .subject(subject)
                .body(message)
                .bypassAll();

        if (staffMode && ackExpr != null) {
            Boolean reqAck = ackExpr.getSingle(event);
            builder.requiresAck(Boolean.TRUE.equals(reqAck));
        }
        if (itemExpr != null) {
            ItemStack item = itemExpr.getSingle(event);
            if (item != null && !item.getType().isAir()) {
                builder.addItem(item);
            }
        }
        api.sendMail(builder.build());
    }

    @Override
    public @NotNull String toString(@Nullable Event event, boolean debug) {
        return "send mmail from " + senderExpr.toString(event, debug) + " to " + targetExpr.toString(event, debug);
    }
}
