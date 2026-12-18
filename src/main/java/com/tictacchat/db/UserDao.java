package com.tictacchat.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Implementasi UserStore di atas SQLite. Mencakup akun dan statistik (peran StatsDao di spesifikasi). */
public class UserDao implements UserStore {

    private static final String INSERT_USER =
            "INSERT OR IGNORE INTO users(username, password_hash, salt) VALUES(?, ?, ?)";
    private static final String SELECT_AUTH =
            "SELECT password_hash, salt FROM users WHERE username = ?";
    private static final String BUMP_WINS =
            "UPDATE users SET wins = wins + 1 WHERE username = ?";
    private static final String BUMP_LOSSES =
            "UPDATE users SET losses = losses + 1 WHERE username = ?";
    private static final String BUMP_DRAWS =
            "UPDATE users SET draws = draws + 1 WHERE username = ?";
    private static final String TOP =
            "SELECT username, wins, losses, draws FROM users"
            + " ORDER BY wins DESC, losses ASC, username ASC LIMIT ?";

    private final Database db;

    public UserDao(Database db) {
        this.db = db;
    }

    @Override
    public boolean createUser(String username, String password) {
        String salt = PasswordHasher.newSalt();
        String hash = PasswordHasher.hash(password, salt);
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(INSERT_USER)) {
            ps.setString(1, username);
            ps.setString(2, hash);
            ps.setString(3, salt);
            return ps.executeUpdate() == 1;   // 0 berarti username sudah ada
        } catch (SQLException e) {
            throw new DataAccessException("Gagal membuat user " + username, e);
        }
    }

    @Override
    public boolean authenticate(String username, String password) {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(SELECT_AUTH)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        && PasswordHasher.matches(password, rs.getString("salt"), rs.getString("password_hash"));
            }
        } catch (SQLException e) {
            throw new DataAccessException("Gagal memeriksa login " + username, e);
        }
    }

    @Override
    public void recordResult(String winner, String loser, boolean draw) {
        try (Connection c = db.open()) {
            c.setAutoCommit(false);
            try {
                if (draw) {
                    bump(c, BUMP_DRAWS, winner);
                    bump(c, BUMP_DRAWS, loser);
                } else {
                    bump(c, BUMP_WINS, winner);
                    bump(c, BUMP_LOSSES, loser);
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();   // kedua pembaruan berhasil bersama, atau tidak sama sekali
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Gagal mencatat hasil " + winner + " vs " + loser, e);
        }
    }

    private static void bump(Connection c, String sql, String username) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.executeUpdate();   // user tidak dikenal: 0 baris berubah, tidak dianggap error
        }
    }

    @Override
    public List<UserStats> topPlayers(int n) {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(TOP)) {
            ps.setInt(1, n);
            List<UserStats> result = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new UserStats(rs.getString("username"),
                            rs.getInt("wins"), rs.getInt("losses"), rs.getInt("draws")));
                }
            }
            return result;
        } catch (SQLException e) {
            throw new DataAccessException("Gagal membaca leaderboard", e);
        }
    }
}
