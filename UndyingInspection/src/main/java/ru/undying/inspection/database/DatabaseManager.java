package ru.undying.inspection.database;

import org.bukkit.Location;
import org.bukkit.plugin.java.JavaPlugin;
import ru.undying.inspection.models.InspectionRequest;

import java.io.File;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class DatabaseManager {
    private final String url;
    private final JavaPlugin plugin;

    public DatabaseManager(JavaPlugin plugin) {
        this.plugin = plugin;
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.exists()) {
            dataFolder.mkdir();
        }
        this.url = "jdbc:sqlite:" + new File(dataFolder, "database.db").getAbsolutePath();
        initTables();
    }

    private Connection getConnection() throws SQLException {
        return DriverManager.getConnection(url);
    }

    private void initTables() {
        CompletableFuture.runAsync(() -> {
            try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE TABLE IF NOT EXISTS inspection_requests (" +
                        "uuid VARCHAR(36) PRIMARY KEY," +
                        "player_name VARCHAR(16) NOT NULL," +
                        "description TEXT," +
                        "world VARCHAR(64) NOT NULL," +
                        "x DOUBLE NOT NULL," +
                        "y DOUBLE NOT NULL," +
                        "z DOUBLE NOT NULL," +
                        "yaw FLOAT NOT NULL," +
                        "pitch FLOAT NOT NULL," +
                        "status VARCHAR(16) DEFAULT 'PENDING'," +
                        "reject_reason TEXT," +
                        "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");

                stmt.execute("CREATE TABLE IF NOT EXISTS inspection_bans (" +
                        "uuid VARCHAR(36) PRIMARY KEY," +
                        "player_name VARCHAR(16) NOT NULL," +
                        "reason TEXT NOT NULL," +
                        "banned_by VARCHAR(16) NOT NULL," +
                        "expires_at TIMESTAMP NOT NULL)");

                stmt.execute("CREATE TABLE IF NOT EXISTS inspection_rewards (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                        "uuid VARCHAR(36) NOT NULL," +
                        "place INT NOT NULL," +
                        "reward_type VARCHAR(16) NOT NULL," +
                        "reward_data TEXT NOT NULL," +
                        "claimed BOOLEAN DEFAULT 0)");
            } catch (SQLException e) {
                plugin.getLogger().severe("Database init error: " + e.getMessage());
            }
        });
    }

    public CompletableFuture<Void> saveRequest(InspectionRequest req) {
        return CompletableFuture.runAsync(() -> {
            String sql = "INSERT OR REPLACE INTO inspection_requests (uuid, player_name, description, world, x, y, z, yaw, pitch, status, reject_reason) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, req.getUuid().toString());
                pstmt.setString(2, req.getPlayerName());
                pstmt.setString(3, req.getDescription());
                Location loc = req.getLocation();
                pstmt.setString(4, loc.getWorld().getName());
                pstmt.setDouble(5, loc.getX());
                pstmt.setDouble(6, loc.getY());
                pstmt.setDouble(7, loc.getZ());
                pstmt.setFloat(8, loc.getYaw());
                pstmt.setFloat(9, loc.getPitch());
                pstmt.setString(10, req.getStatus());
                pstmt.setString(11, req.getRejectReason());
                pstmt.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Error saving request: " + e.getMessage());
            }
        });
    }

    public CompletableFuture<InspectionRequest> getRequest(UUID uuid) {
        return CompletableFuture.supplyAsync(() -> {
            String sql = "SELECT * FROM inspection_requests WHERE uuid = ?";
            try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, uuid.toString());
                try (ResultSet rs = pstmt.executeQuery()) {
                    if (rs.next()) {
                        return new InspectionRequest(
                                UUID.fromString(rs.getString("uuid")),
                                rs.getString("player_name"),
                                rs.getString("description"),
                                rs.getString("world"),
                                rs.getDouble("x"),
                                rs.getDouble("y"),
                                rs.getDouble("z"),
                                rs.getFloat("yaw"),
                                rs.getFloat("pitch"),
                                rs.getString("status"),
                                rs.getString("reject_reason")
                        );
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Error getting request: " + e.getMessage());
            }
            return null;
        });
    }
    public CompletableFuture<List<InspectionRequest>> getAllRequests() {
        return CompletableFuture.supplyAsync(() -> {
            List<InspectionRequest> requests = new ArrayList<>();
            String sql = "SELECT * FROM inspection_requests";
            try (Connection conn = getConnection(); Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
                while (rs.next()) {
                    requests.add(new InspectionRequest(
                            UUID.fromString(rs.getString("uuid")),
                            rs.getString("player_name"),
                            rs.getString("description"),
                            rs.getString("world"),
                            rs.getDouble("x"),
                            rs.getDouble("y"),
                            rs.getDouble("z"),
                            rs.getFloat("yaw"),
                            rs.getFloat("pitch"),
                            rs.getString("status"),
                            rs.getString("reject_reason")
                    ));
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Error getting all requests: " + e.getMessage());
            }
            return requests;
        });
    }

    public CompletableFuture<Void> updateRequestStatus(UUID uuid, String status, String rejectReason) {
        return CompletableFuture.runAsync(() -> {
            String sql = "UPDATE inspection_requests SET status = ?, reject_reason = ? WHERE uuid = ?";
            try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, status);
                pstmt.setString(2, rejectReason);
                pstmt.setString(3, uuid.toString());
                pstmt.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Error updating request status: " + e.getMessage());
            }
        });
    }

    public CompletableFuture<Void> deleteRequest(UUID uuid) {
        return CompletableFuture.runAsync(() -> {
            String sql = "DELETE FROM inspection_requests WHERE uuid = ?";
            try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, uuid.toString());
                pstmt.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Error deleting request: " + e.getMessage());
            }
        });
    }

    public CompletableFuture<Void> clearAllRequests() {
        return CompletableFuture.runAsync(() -> {
            String sql = "DELETE FROM inspection_requests";
            try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {
                stmt.executeUpdate(sql);
            } catch (SQLException e) {
                plugin.getLogger().severe("Error clearing requests: " + e.getMessage());
            }
        });
    }

    public CompletableFuture<Boolean> isBanned(UUID uuid) {
        return CompletableFuture.supplyAsync(() -> {
            String sql = "SELECT expires_at FROM inspection_bans WHERE uuid = ?";
            try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, uuid.toString());
                try (ResultSet rs = pstmt.executeQuery()) {
                    if (rs.next()) {
                        Timestamp expiresAt = rs.getTimestamp("expires_at");
                        if (expiresAt.after(new Timestamp(System.currentTimeMillis()))) {
                            return true;
                        } else {
                            unbanPlayerSync(uuid, conn);
                            return false;
                        }
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Error checking ban status: " + e.getMessage());
            }
            return false;
        });
    }

    private void unbanPlayerSync(UUID uuid, Connection conn) {
        String sql = "DELETE FROM inspection_bans WHERE uuid = ?";
        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, uuid.toString());
            pstmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("Error removing expired ban: " + e.getMessage());
        }
    }

    public CompletableFuture<Void> saveReward(UUID uuid, int place, String rewardType, String rewardData) {
        return CompletableFuture.runAsync(() -> {
            String sql = "INSERT INTO inspection_rewards (uuid, place, reward_type, reward_data, claimed) VALUES (?, ?, ?, ?, 0)";
            try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, uuid.toString());
                pstmt.setInt(2, place);
                pstmt.setString(3, rewardType);
                pstmt.setString(4, rewardData);
                pstmt.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Error saving reward: " + e.getMessage());
            }
        });
    }
}