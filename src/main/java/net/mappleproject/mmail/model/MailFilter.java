package net.mappleproject.mmail.model;

public enum MailFilter {
    ALL("All"),
    UNREAD("Unread"),
    HAS_ITEM("With Items"),
    STAFF("Staff Mail"),
    BROADCAST("Announcements");

    private final String displayName;

    MailFilter(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static MailFilter fromKey(String key) {
        if (key == null || key.isBlank()) {
            return ALL;
        }
        for (MailFilter value : values()) {
            if (value.name().equalsIgnoreCase(key.trim())) {
                return value;
            }
        }
        return ALL;
    }
}
