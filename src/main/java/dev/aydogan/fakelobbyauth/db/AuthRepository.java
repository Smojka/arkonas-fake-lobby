package dev.aydogan.fakelobbyauth.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import dev.aydogan.fakelobbyauth.config.PluginConfig;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public final class AuthRepository implements AutoCloseable {
    private final HikariDataSource dataSource;
    private final PluginConfig.AuthMeConfig authme;
    private final String authTable;
    private final boolean h2Mode;

    public AuthRepository(PluginConfig config) {
        this.authme = config.authme();
        HikariConfig hikari = new HikariConfig();
        hikari.setJdbcUrl(config.database().jdbcUrl());
        hikari.setUsername(config.database().username());
        hikari.setPassword(config.database().password());
        hikari.setMaximumPoolSize(config.database().poolSize());
        hikari.setPoolName("FakeLobbyAuth");
        this.dataSource = new HikariDataSource(hikari);
        this.authTable = SqlNames.quote(authme.table());
        this.h2Mode = config.database().jdbcUrl().startsWith("jdbc:h2:");
    }

    public void initializePluginTables() throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            String suffix = h2Mode ? "" : " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";
            statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS `fake_lobby_approved_ips` (
                  `username` VARCHAR(64) NOT NULL,
                  `ip` VARCHAR(128) NOT NULL,
                  `approved_by` VARCHAR(64) NOT NULL,
                  `approved_at` BIGINT NOT NULL,
                  PRIMARY KEY (`username`, `ip`)
                )
                """ + suffix);
            statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS `fake_lobby_pending_approvals` (
                  `token` VARCHAR(64) NOT NULL PRIMARY KEY,
                  `player_uuid` VARCHAR(36) NOT NULL,
                  `username` VARCHAR(64) NOT NULL,
                  `realname` VARCHAR(64) NOT NULL,
                  `ip` VARCHAR(128) NOT NULL,
                  `requested_at` BIGINT NOT NULL,
                  `expires_at` BIGINT NOT NULL,
                  `status` VARCHAR(16) NOT NULL,
                  `acted_by` VARCHAR(64),
                  `acted_at` BIGINT
                )
                """ + suffix);
            statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS `fake_lobby_audit_log` (
                  `id` BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                  `username` VARCHAR(64) NOT NULL,
                  `ip` VARCHAR(128) NOT NULL,
                  `action` VARCHAR(32) NOT NULL,
                  `actor` VARCHAR(64) NOT NULL,
                  `created_at` BIGINT NOT NULL
                )
                """ + suffix);
        }
    }

    public Optional<AuthAccount> findByUsername(String username) throws SQLException {
        String saltProjection = authme.saltColumn().isBlank()
            ? "NULL AS salt"
            : SqlNames.quote(authme.saltColumn()) + " AS salt";
        String sql = "SELECT "
            + SqlNames.quote(authme.usernameColumn()) + " AS username, "
            + SqlNames.quote(authme.realNameColumn()) + " AS realname, "
            + SqlNames.quote(authme.passwordColumn()) + " AS password, "
            + saltProjection + ", "
            + SqlNames.quote(authme.ipColumn()) + " AS ip "
            + "FROM " + authTable
            + " WHERE LOWER(" + SqlNames.quote(authme.usernameColumn()) + ") = ?"
            + " OR LOWER(" + SqlNames.quote(authme.realNameColumn()) + ") = ?"
            + " LIMIT 1";
        String normalized = normalize(username);
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalized);
            statement.setString(2, normalized);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new AuthAccount(
                    rs.getString("username"),
                    rs.getString("realname"),
                    rs.getString("password"),
                    rs.getString("salt"),
                    rs.getString("ip")
                ));
            }
        }
    }

    public void createAccount(String username, PasswordHash passwordHash, String ip) throws SQLException {
        String columns = SqlNames.quote(authme.usernameColumn()) + ", "
            + SqlNames.quote(authme.realNameColumn()) + ", "
            + SqlNames.quote(authme.passwordColumn()) + ", "
            + SqlNames.quote(authme.ipColumn()) + ", "
            + SqlNames.quote(authme.lastLoginColumn()) + ", "
            + SqlNames.quote(authme.loggedColumn());
        String placeholders = "?, ?, ?, ?, ?, ?";
        boolean hasSalt = !authme.saltColumn().isBlank();
        if (hasSalt) {
            columns += ", " + SqlNames.quote(authme.saltColumn());
            placeholders += ", ?";
        }
        String sql = "INSERT INTO " + authTable + " (" + columns + ") VALUES (" + placeholders + ")";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalize(username));
            statement.setString(2, username);
            statement.setString(3, passwordHash.hash());
            statement.setString(4, ip);
            statement.setLong(5, Instant.now().toEpochMilli());
            statement.setInt(6, 1);
            if (hasSalt) {
                statement.setString(7, passwordHash.salt());
            }
            statement.executeUpdate();
        }
    }

    public void markLoggedIn(String username, String ip) throws SQLException {
        String sql = "UPDATE " + authTable
            + " SET " + SqlNames.quote(authme.ipColumn()) + " = ?, "
            + SqlNames.quote(authme.lastLoginColumn()) + " = ?, "
            + SqlNames.quote(authme.loggedColumn()) + " = 1"
            + " WHERE LOWER(" + SqlNames.quote(authme.usernameColumn()) + ") = ?"
            + " OR LOWER(" + SqlNames.quote(authme.realNameColumn()) + ") = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, ip);
            statement.setLong(2, Instant.now().toEpochMilli());
            statement.setString(3, normalize(username));
            statement.setString(4, normalize(username));
            statement.executeUpdate();
        }
    }

    public void markLoggedOut(String username) throws SQLException {
        String sql = "UPDATE " + authTable
            + " SET " + SqlNames.quote(authme.loggedColumn()) + " = 0"
            + " WHERE LOWER(" + SqlNames.quote(authme.usernameColumn()) + ") = ?"
            + " OR LOWER(" + SqlNames.quote(authme.realNameColumn()) + ") = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalize(username));
            statement.setString(2, normalize(username));
            statement.executeUpdate();
        }
    }

    public boolean isIpApproved(String username, String ip) throws SQLException {
        String sql = "SELECT 1 FROM `fake_lobby_approved_ips` WHERE `username` = ? AND `ip` = ? LIMIT 1";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalize(username));
            statement.setString(2, ip);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    public void approveIp(String username, String ip, String actor) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            if (h2Mode) {
                try (PreparedStatement statement = connection.prepareStatement(
                    "MERGE INTO `fake_lobby_approved_ips` (`username`, `ip`, `approved_by`, `approved_at`) KEY (`username`, `ip`) VALUES (?, ?, ?, ?)")) {
                    statement.setString(1, normalize(username));
                    statement.setString(2, ip);
                    statement.setString(3, actor);
                    statement.setLong(4, Instant.now().toEpochMilli());
                    statement.executeUpdate();
                }
            } else {
                try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO `fake_lobby_approved_ips` (`username`, `ip`, `approved_by`, `approved_at`)
                    VALUES (?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE `approved_by` = VALUES(`approved_by`), `approved_at` = VALUES(`approved_at`)
                    """)) {
                    statement.setString(1, normalize(username));
                    statement.setString(2, ip);
                    statement.setString(3, actor);
                    statement.setLong(4, Instant.now().toEpochMilli());
                    statement.executeUpdate();
                }
            }
            audit(connection, username, ip, "APPROVED_IP", actor);
        }
    }

    public PendingApproval createPendingApproval(UUID playerUuid, String username, String realName, String ip, long ttlSeconds)
        throws SQLException {
        long now = Instant.now().toEpochMilli();
        PendingApproval pending = new PendingApproval(
            UUID.randomUUID().toString().replace("-", ""),
            playerUuid,
            normalize(username),
            realName,
            ip,
            now,
            now + ttlSeconds * 1000L
        );
        String sql = """
            INSERT INTO `fake_lobby_pending_approvals`
            (`token`, `player_uuid`, `username`, `realname`, `ip`, `requested_at`, `expires_at`, `status`)
            VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING')
            """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, pending.token());
            statement.setString(2, pending.playerUuid().toString());
            statement.setString(3, pending.username());
            statement.setString(4, pending.realName());
            statement.setString(5, pending.ip());
            statement.setLong(6, pending.requestedAt());
            statement.setLong(7, pending.expiresAt());
            statement.executeUpdate();
            audit(connection, username, ip, "REQUESTED_APPROVAL", "system");
        }
        return pending;
    }

    public Optional<PendingApproval> findPending(String token) throws SQLException {
        String sql = """
            SELECT `token`, `player_uuid`, `username`, `realname`, `ip`, `requested_at`, `expires_at`
            FROM `fake_lobby_pending_approvals`
            WHERE `token` = ? AND `status` = 'PENDING'
            """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, token);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new PendingApproval(
                    rs.getString("token"),
                    UUID.fromString(rs.getString("player_uuid")),
                    rs.getString("username"),
                    rs.getString("realname"),
                    rs.getString("ip"),
                    rs.getLong("requested_at"),
                    rs.getLong("expires_at")
                ));
            }
        }
    }

    public boolean resolvePending(String token, String status, String actor) throws SQLException {
        String sql = """
            UPDATE `fake_lobby_pending_approvals`
            SET `status` = ?, `acted_by` = ?, `acted_at` = ?
            WHERE `token` = ? AND `status` = 'PENDING'
            """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status);
            statement.setString(2, actor);
            statement.setLong(3, Instant.now().toEpochMilli());
            statement.setString(4, token);
            return statement.executeUpdate() == 1;
        }
    }

    public void recordAudit(String username, String ip, String action, String actor) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            audit(connection, username, ip, action, actor);
        }
    }

    private void audit(Connection connection, String username, String ip, String action, String actor) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
            INSERT INTO `fake_lobby_audit_log` (`username`, `ip`, `action`, `actor`, `created_at`)
            VALUES (?, ?, ?, ?, ?)
            """)) {
            statement.setString(1, normalize(username));
            statement.setString(2, ip);
            statement.setString(3, action);
            statement.setString(4, actor);
            statement.setLong(5, Instant.now().toEpochMilli());
            statement.executeUpdate();
        }
    }

    public static String normalize(String username) {
        return username.toLowerCase(Locale.ROOT);
    }

    @Override
    public void close() {
        dataSource.close();
    }
}
