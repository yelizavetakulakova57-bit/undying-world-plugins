package ru.undyingparticles.model;

import java.util.UUID;

public class PlayerParticleData {

    private final UUID uuid;
    private String activeParticleId; // ID частицы из config.yml (например, "flame"). Если null — частицы выключены.
    private ParticleShape activeShape;

    public PlayerParticleData(UUID uuid, String activeParticleId, ParticleShape activeShape) {
        this.uuid = uuid;
        this.activeParticleId = activeParticleId;
        this.activeShape = activeShape;
    }

    public UUID getUuid() {
        return uuid;
    }

    public String getActiveParticleId() {
        return activeParticleId;
    }

    public void setActiveParticleId(String activeParticleId) {
        this.activeParticleId = activeParticleId;
    }

    public ParticleShape getActiveShape() {
        return activeShape;
    }

    // null означает, что игрок никогда явно не выбирал форму — для рендера/GUI используем дефолтную
    public ParticleShape getActiveShapeOrDefault() {
        return activeShape != null ? activeShape : ParticleShape.TRAIL;
    }

    public void setActiveShape(ParticleShape activeShape) {
        this.activeShape = activeShape;
    }
}