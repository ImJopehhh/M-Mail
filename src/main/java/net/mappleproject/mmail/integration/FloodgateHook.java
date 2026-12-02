package net.mappleproject.mmail.integration;

import org.bukkit.Bukkit;
import org.geysermc.cumulus.form.Form;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.UUID;

public class FloodgateHook {

    private final boolean available;

    public FloodgateHook() {
        this.available = Bukkit.getPluginManager().isPluginEnabled("floodgate");
    }

    public boolean isAvailable() {
        return available;
    }

    public boolean isBedrockPlayer(UUID uuid) {
        if (!available || uuid == null) {
            return false;
        }
        try {
            return FloodgateApi.getInstance().isFloodgatePlayer(uuid);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public void sendForm(UUID uuid, Form form) {
        if (!available || uuid == null || form == null) {
            return;
        }
        FloodgateApi.getInstance().sendForm(uuid, form);
    }
}
