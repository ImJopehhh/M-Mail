package net.mappleproject.mmail.model;

public enum MailCategory {
    PLAYER("SURAT PEMAIN", false),
    STAFF_NOTICE("SURAT RESMI STAF", false),
    PUNISHMENT("SURAT SANKSI STAF", true),
    ADMIN_BROADCAST("PENGUMUMAN SERVER", false),
    ADMIN_COMPENSATION("KOMPENSASI SERVER", false);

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
