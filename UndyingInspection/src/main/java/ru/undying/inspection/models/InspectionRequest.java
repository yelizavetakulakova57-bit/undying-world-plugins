package ru.undying.inspection.models;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import java.util.UUID;

public class InspectionRequest {
    private final UUID uuid;
    private final String playerName;
    private final String description;
    private final String world;
    private final double x, y, z;
    private final float yaw, pitch;
    private String status;
    private String rejectReason;

    public InspectionRequest(UUID uuid, String playerName, String description, Location location, String status, String rejectReason) {
        this.uuid = uuid;
        this.playerName = playerName;
        this.description = description;
        this.world = location.getWorld().getName();
        this.x = location.getX();
        this.y = location.getY();
        this.z = location.getZ();
        this.yaw = location.getYaw();
        this.pitch = location.getPitch();
        this.status = status;
        this.rejectReason = rejectReason;
    }

    public InspectionRequest(UUID uuid, String playerName, String description, String world, double x, double y, double z, float yaw, float pitch, String status, String rejectReason) {
        this.uuid = uuid;
        this.playerName = playerName;
        this.description = description;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.status = status;
        this.rejectReason = rejectReason;
    }

    public UUID getUuid() { return uuid; }
    public String getPlayerName() { return playerName; }
    public String getDescription() { return description; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }

    public Location getLocation() {
        return new Location(Bukkit.getWorld(world), x, y, z, yaw, pitch);
    }
}