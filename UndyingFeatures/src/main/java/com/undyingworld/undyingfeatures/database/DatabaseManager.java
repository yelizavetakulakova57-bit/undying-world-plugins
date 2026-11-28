package com.undyingworld.undyingfeatures.database;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseManager {

    private final UndyingFeatures plugin;
    private HikariDataSource dataSource;

    public DatabaseManager(UndyingFeatures plugin) {
        this.plugin = plugin;
    }

    public void connect() {
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.exists()) {
            dataFolder.mkdirs();
        }

        File databaseFile = new File(dataFolder, "database.db");

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:sqlite:" + databaseFile.getAbsolutePath());
        config.setDriverClassName("org.sqlite.JDBC");
        config.setPoolName("UndyingFeatures-SQLitePool");

        // Оптимизация для SQLite: 1 соединение для избежания Database Locked при записи
        config.setMaximumPoolSize(1);
        config.setConnectionTimeout(10000);

        // Включение режима WAL для безопасного асинхронного чтения/записи
        config.addDataSourceProperty("journal_mode", "WAL");
        config.addDataSourceProperty("synchronous", "NORMAL");

        this.dataSource = new HikariDataSource(config);
        createTables();
    }

    private void createTables() {
        String createTableSQL = "CREATE TABLE IF NOT EXISTS user_profiles (" +
                "uuid VARCHAR(36) PRIMARY KEY, " +
                "active_nick VARCHAR(16), " +
                "scale_value DOUBLE DEFAULT 1.0, " +
                "chunkload_time_left BIGINT DEFAULT 18000, " +
                "chunkload_last_reset BIGINT DEFAULT 0, " +
                "chunkload_is_active BOOLEAN DEFAULT FALSE, " +
                "chunkload_world VARCHAR(64), " +
                "chunkload_x DOUBLE, " +
                "chunkload_y DOUBLE, " +
                "chunkload_z DOUBLE, " +
                "radius_enabled BOOLEAN DEFAULT FALSE, " +
                "torch_enabled BOOLEAN DEFAULT FALSE, " +
                "architect_mode VARCHAR(32) DEFAULT 'DEBUG', " +
                "architect_size INT DEFAULT 16, " +
                "scoreboard_enabled BOOLEAN DEFAULT NULL" +
                ");";

        try (Connection connection = getConnection();
             Statement statement = connection.createStatement()) {

            statement.execute(createTableSQL);

            // Безопасная миграция с проверкой существования колонки
            addColumnIfNotExists(connection, "active_nick", "VARCHAR(16)");
            addColumnIfNotExists(connection, "scale_value", "DOUBLE DEFAULT 1.0");
            addColumnIfNotExists(connection, "chunkload_time_left", "BIGINT DEFAULT 18000");
            addColumnIfNotExists(connection, "chunkload_last_reset", "BIGINT DEFAULT 0");
            addColumnIfNotExists(connection, "chunkload_is_active", "BOOLEAN DEFAULT FALSE");
            addColumnIfNotExists(connection, "chunkload_world", "VARCHAR(64)");
            addColumnIfNotExists(connection, "chunkload_x", "DOUBLE");
            addColumnIfNotExists(connection, "chunkload_y", "DOUBLE");
            addColumnIfNotExists(connection, "chunkload_z", "DOUBLE");
            addColumnIfNotExists(connection, "radius_enabled", "BOOLEAN DEFAULT FALSE");
            addColumnIfNotExists(connection, "torch_enabled", "BOOLEAN DEFAULT FALSE");
            addColumnIfNotExists(connection, "architect_mode", "VARCHAR(32) DEFAULT 'DEBUG'");
            addColumnIfNotExists(connection, "architect_size", "INT DEFAULT 16");
            addColumnIfNotExists(connection, "scoreboard_enabled", "BOOLEAN DEFAULT NULL");

        } catch (SQLException e) {
            plugin.getLogger().severe("Критическая ошибка инициализации БД: " + e.getMessage());
        }
    }

    private void addColumnIfNotExists(Connection conn, String columnName, String columnDef) {
        String checkSQL = "SELECT COUNT(*) FROM pragma_table_info('user_profiles') WHERE name = ?";
        try (PreparedStatement ps = conn.prepareStatement(checkSQL)) {
            ps.setString(1, columnName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt(1) == 0) {
                    try (Statement st = conn.createStatement()) {
                        st.execute("ALTER TABLE user_profiles ADD COLUMN " + columnName + " " + columnDef);
                    }
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Не удалось проверить/добавить колонку " + columnName + ": " + e.getMessage());
        }
    }

    public Connection getConnection() throws SQLException {
        if (dataSource == null || dataSource.isClosed()) {
            throw new SQLException("База данных не подключена.");
        }
        return dataSource.getConnection();
    }

    public void disconnect() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }
}