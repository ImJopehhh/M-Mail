package net.mappleproject.mmail.model;

import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class DraftSession {

    public enum Mode {
        PLAYER_COMPOSE,
        STAFF_SEND,
        ADMIN_BROADCAST
    }

    private final Mode mode;
    private String recipient;
    private String subject;
    private String body;
    private MailCategory category;
    private boolean requireAck;
    private int expireDays;
    private BroadcastScope broadcastScope = BroadcastScope.ALL_REGISTERED;
    private int activeDays = 30;
    private boolean includeFuture;
    private boolean targetOnline;
    private String selectedPresetId = "MANUAL";
    private String playerSearchQuery = "";
    private Long threadId;
    private String replyQuoteHeader = "";
    private String replyQuoteBody = "";
    private final List<ItemStack> items = new ArrayList<>();
    private boolean pickerOpen;
    private boolean transitionInProgress;

    public DraftSession(Mode mode) {
        this.mode = mode;
    }

    public Mode getMode() {
        return mode;
    }

    public String getRecipient() {
        return recipient;
    }

    public void setRecipient(String recipient) {
        this.recipient = recipient;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public MailCategory getCategory() {
        return category;
    }

    public void setCategory(MailCategory category) {
        this.category = category;
    }

    public boolean isRequireAck() {
        return requireAck;
    }

    public void setRequireAck(boolean requireAck) {
        this.requireAck = requireAck;
    }

    public int getExpireDays() {
        return expireDays;
    }

    public void setExpireDays(int expireDays) {
        this.expireDays = expireDays;
    }

    public BroadcastScope getBroadcastScope() {
        return broadcastScope;
    }

    public void setBroadcastScope(BroadcastScope broadcastScope) {
        this.broadcastScope = broadcastScope;
    }

    public int getActiveDays() {
        return activeDays;
    }

    public void setActiveDays(int activeDays) {
        this.activeDays = activeDays;
    }

    public boolean isIncludeFuture() {
        return includeFuture;
    }

    public void setIncludeFuture(boolean includeFuture) {
        this.includeFuture = includeFuture;
    }

    public boolean isTargetOnline() {
        return targetOnline;
    }

    public void setTargetOnline(boolean targetOnline) {
        this.targetOnline = targetOnline;
    }

    public String getSelectedPresetId() {
        return selectedPresetId;
    }

    public void setSelectedPresetId(String selectedPresetId) {
        this.selectedPresetId = selectedPresetId != null ? selectedPresetId : "MANUAL";
    }

    public String getPlayerSearchQuery() {
        return playerSearchQuery;
    }

    public void setPlayerSearchQuery(String playerSearchQuery) {
        this.playerSearchQuery = playerSearchQuery != null ? playerSearchQuery : "";
    }

    public Long getThreadId() {
        return threadId;
    }

    public void setThreadId(Long threadId) {
        this.threadId = threadId;
    }

    public String getReplyQuoteHeader() {
        return replyQuoteHeader;
    }

    public void setReplyQuoteHeader(String replyQuoteHeader) {
        this.replyQuoteHeader = replyQuoteHeader != null ? replyQuoteHeader : "";
    }

    public String getReplyQuoteBody() {
        return replyQuoteBody;
    }

    public void setReplyQuoteBody(String replyQuoteBody) {
        this.replyQuoteBody = replyQuoteBody != null ? replyQuoteBody : "";
    }

    public List<ItemStack> getItems() {
        return items;
    }

    public boolean isPickerOpen() {
        return pickerOpen;
    }

    public void setPickerOpen(boolean pickerOpen) {
        this.pickerOpen = pickerOpen;
    }

    public boolean isTransitionInProgress() {
        return transitionInProgress;
    }

    public void setTransitionInProgress(boolean transitionInProgress) {
        this.transitionInProgress = transitionInProgress;
    }
}
