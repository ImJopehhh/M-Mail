package net.mappleproject.mmail.model;

import java.util.Arrays;
import java.util.UUID;

public record MailAttachment(
        long id,
        int slotIndex,
        byte[] itemBytes,
        int dataVersion,
        String materialHint,
        String displayNamePlain,
        int amount,
        Long claimedAt,
        UUID claimedBy
) {
    public MailAttachment {
        itemBytes = itemBytes != null ? Arrays.copyOf(itemBytes, itemBytes.length) : new byte[0];
        materialHint = materialHint != null ? materialHint : "STONE";
        displayNamePlain = displayNamePlain != null ? displayNamePlain : materialHint;
    }

    @Override
    public byte[] itemBytes() {
        return Arrays.copyOf(itemBytes, itemBytes.length);
    }

    public boolean isClaimed() {
        return claimedAt != null;
    }
}
