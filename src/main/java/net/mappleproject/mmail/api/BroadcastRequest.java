package net.mappleproject.mmail.api;

import net.mappleproject.mmail.model.BroadcastScope;
import net.mappleproject.mmail.model.MailCategory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class BroadcastRequest {

    private final UUID senderUuid;
    private final String senderName;
    private final MailCategory category;
    private final String subject;
    private final String body;
    private final BroadcastScope scope;
    private final int activeDays;
    private final boolean includeFuture;
    private final int expireDays;
    private final List<ItemStack> items;

    private BroadcastRequest(Builder builder) {
        this.senderUuid = builder.senderUuid;
        this.senderName = builder.senderName;
        this.category = builder.category;
        this.subject = builder.subject;
        this.body = builder.body;
        this.scope = builder.scope;
        this.activeDays = builder.activeDays;
        this.includeFuture = builder.includeFuture;
        this.expireDays = builder.expireDays;
        this.items = List.copyOf(builder.items);
    }

    public static Builder builder() {
        return new Builder();
    }

    public UUID senderUuid() {
        return senderUuid;
    }

    public String senderName() {
        return senderName;
    }

    public MailCategory category() {
        return category;
    }

    public String subject() {
        return subject;
    }

    public String body() {
        return body;
    }

    public BroadcastScope scope() {
        return scope;
    }

    public int activeDays() {
        return activeDays;
    }

    public boolean includeFuture() {
        return includeFuture;
    }

    public int expireDays() {
        return expireDays;
    }

    public List<ItemStack> items() {
        return items;
    }

    public static final class Builder {
        private UUID senderUuid;
        private String senderName = "Server";
        private MailCategory category = MailCategory.ADMIN_BROADCAST;
        private String subject = "";
        private String body = "";
        private BroadcastScope scope = BroadcastScope.ALL_REGISTERED;
        private int activeDays = 30;
        private boolean includeFuture;
        private int expireDays = -1;
        private final List<ItemStack> items = new ArrayList<>();

        public Builder sender(UUID uuid, String name) {
            this.senderUuid = uuid;
            this.senderName = name != null ? name : "Server";
            return this;
        }

        public Builder category(MailCategory category) {
            this.category = category != null ? category : MailCategory.ADMIN_BROADCAST;
            return this;
        }

        public Builder subject(String subject) {
            this.subject = subject != null ? subject : "";
            return this;
        }

        public Builder body(String body) {
            this.body = body != null ? body : "";
            return this;
        }

        public Builder scope(BroadcastScope scope) {
            this.scope = scope != null ? scope : BroadcastScope.ALL_REGISTERED;
            return this;
        }

        public Builder activeDays(int days) {
            this.activeDays = Math.max(1, days);
            return this;
        }

        public Builder includeFuture(boolean includeFuture) {
            this.includeFuture = includeFuture;
            return this;
        }

        public Builder expireDays(int expireDays) {
            this.expireDays = expireDays;
            return this;
        }

        public Builder addItem(ItemStack item) {
            if (item != null && !item.getType().isAir() && item.getAmount() > 0) {
                this.items.add(item.clone());
            }
            return this;
        }

        public Builder items(List<ItemStack> items) {
            this.items.clear();
            if (items != null) {
                for (ItemStack item : items) {
                    addItem(item);
                }
            }
            return this;
        }

        public BroadcastRequest build() {
            return new BroadcastRequest(this);
        }
    }
}
