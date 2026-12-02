package net.mappleproject.mmail.model;

public enum MailFilter {
    ALL("Semua"),
    UNREAD("Belum Dibaca"),
    HAS_ITEM("Berisi Item"),
    STAFF("Surat Staf"),
    BROADCAST("Pengumuman & Kompensasi");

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
