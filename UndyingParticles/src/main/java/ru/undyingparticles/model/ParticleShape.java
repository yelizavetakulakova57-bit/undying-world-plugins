package ru.undyingparticles.model;

import org.bukkit.configuration.file.FileConfiguration;
import ru.undyingparticles.UndyingParticles;

public enum ParticleShape {
    TRAIL,
    HALO,
    WINGS,
    SPIRAL;

    public String getDisplayName() {
        FileConfiguration config = UndyingParticles.getInstance().getConfigManager().getConfig();
        return config.getString("shapes." + this.name() + ".name", this.name());
    }

    public String getPermission() {
        FileConfiguration config = UndyingParticles.getInstance().getConfigManager().getConfig();
        return config.getString("shapes." + this.name() + ".permission", "undyingparticles.shape." + this.name().toLowerCase());
    }
}