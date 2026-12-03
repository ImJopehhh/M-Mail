package net.mappleproject.mmail.model;

public enum MailCategory {
    PLAYER("PLAYER MAIL", false),
    STAFF_NOTICE("OFFICIAL STAFF NOTICE", false),
    PUNISHMENT("STAFF SANCTION NOTICE", true),
    ADMIN_BROADCAST("SERVER ANNOUNCEMENT", false),
    ADMIN_COMPENSATION("SERVER COMPENSATION", false);

    private final String label;
    private final boolean defaultRequiresAck;

    MailCategory(String label, boolean defaultRequiresAck) {
        this.label = label;
        this.defaultRequiresAck = defaultRequiresAck;
    }

    public String label() {
        return label;
    }

    public boolean defaultRequiresAck() {
        return defaultRequiresAck;
    }

    public boolean isStaffOrSystem() {
        return this == STAFF_NOTICE || this == PUNISHMENT || this == ADMIN_BROADCAST || this == ADMIN_COMPENSATION;
    }

    public boolean isStaffCategory() {
        return this == STAFF_NOTICE || this == PUNISHMENT;
    }

    public boolean isBroadcastCategory() {
        return this == ADMIN_BROADCAST || this == ADMIN_COMPENSATION;
    }
}
