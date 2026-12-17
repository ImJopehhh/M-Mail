package net.mappleproject.mmail.api;

import net.mappleproject.mmail.model.MailCategory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class MailSendRequest {

    private final UUID senderUuid;
    private final String senderName;
    private final UUID recipientUuid;
    private final String recipientName;
    private final MailCategory category;
    private final String subject;
    private final String body;
    private final boolean requiresAck;
    private final int expireDays;
    private final List<ItemStack> items;
    private final boolean bypassLimits;
    private final boolean bypassBlacklist;
    private final boolean bypassCooldown;
    private final boolean bypassCost;
    private final boolean allowFormatting;
    private final boolean allowSelfSend;
    private final Long threadId;

    private MailSendRequest(Builder builder) {
        this.senderUuid = builder.senderUuid;
        this.senderName = builder.senderName;
        this.recipientUuid = builder.recipientUuid;
        this.recipientName = builder.recipientName;
        this.category = builder.category;
        this.subject = builder.subject;
        this.body = builder.body;
        this.requiresAck = builder.requiresAck;
        this.expireDays = builder.expireDays;
        this.items = List.copyOf(builder.items);
        this.bypassLimits = builder.bypassLimits;
        this.bypassBlacklist = builder.bypassBlacklist;
        this.bypassCooldown = builder.bypassCooldown;
        this.bypassCost = builder.bypassCost;
        this.allowFormatting = builder.allowFormatting;
        this.allowSelfSend = builder.allowSelfSend;
        this.threadId = builder.threadId;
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

    public UUID recipientUuid() {
        return recipientUuid;
    }

    public String recipientName() {
        return recipientName;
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

    public boolean requiresAck() {
        return requiresAck;
    }

    public int expireDays() {
        return expireDays;
    }

    public List<ItemStack> items() {
        return items;
    }

    public boolean bypassLimits() {
        return bypassLimits;
    }

    public boolean bypassBlacklist() {
        return bypassBlacklist;
    }

    public boolean bypassCooldown() {
        return bypassCooldown;
    }

    public boolean bypassCost() {
        return bypassCost;
    }

    public boolean allowFormatting() {
        return allowFormatting;
    }

    public boolean allowSelfSend() {
        return allowSelfSend;
    }

    public Long threadId() {
        return threadId;
    }

    public static final class Builder {
        private UUID senderUuid;
        private String senderName = "System";
        private UUID recipientUuid;
        private String recipientName;
        private MailCategory category = MailCategory.PLAYER;
        private String subject = "";
        private String body = "";
        private boolean requiresAck;
        private int expireDays = -1;
        private final List<ItemStack> items = new ArrayList<>();
        private boolean bypassLimits;
        private boolean bypassBlacklist;
        private boolean bypassCooldown;
        private boolean bypassCost;
        private boolean allowFormatting;
        private boolean allowSelfSend;
        private Long threadId;

        public Builder sender(UUID uuid, String name) {
            this.senderUuid = uuid;
            this.senderName = name != null ? name : "System";
            return this;
        }

        public Builder recipient(UUID uuid) {
            this.recipientUuid = uuid;
            return this;
        }

        public Builder recipientName(String name) {
            this.recipientName = name;
            return this;
        }

        public Builder category(MailCategory category) {
            this.category = category != null ? category : MailCategory.PLAYER;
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

        public Builder requiresAck(boolean requiresAck) {
            this.requiresAck = requiresAck;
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

        public Builder bypassAll() {
            this.bypassLimits = true;
            this.bypassBlacklist = true;
            this.bypassCooldown = true;
            this.bypassCost = true;
            this.allowFormatting = true;
            return this;
        }

        public Builder bypassLimits(boolean val) {
            this.bypassLimits = val;
            return this;
        }

        public Builder bypassBlacklist(boolean val) {
            this.bypassBlacklist = val;
            return this;
        }

        public Builder bypassCooldown(boolean val) {
            this.bypassCooldown = val;
            return this;
        }

        public Builder bypassCost(boolean val) {
            this.bypassCost = val;
            return this;
        }

        public Builder allowFormatting(boolean val) {
            this.allowFormatting = val;
            return this;
        }

        public Builder allowSelfSend(boolean val) {
            this.allowSelfSend = val;
            return this;
        }

        public Builder threadId(Long threadId) {
            this.threadId = threadId;
            return this;
        }

        public MailSendRequest build() {
            return new MailSendRequest(this);
        }
    }
}
