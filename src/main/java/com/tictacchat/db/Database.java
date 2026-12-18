package com.tictacchat.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** Pintu masuk ke berkas SQLite. Membuat tabel jika belum ada. */
public final class Database {

    private static final String CREATE_USERS =
            "CREATE TABLE IF NOT EXISTS users ("
            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
            + " username TEXT NOT NULL UNIQUE,"
            + " password_hash TEXT NOT NULL,"
            + " salt TEXT NOT NULL,"
            + " wins INTEGER NOT NULL DEFAULT 0,"
            + " losses INTEGER NOT NULL DEFAULT 0,"
            + " draws INTEGER NOT NULL DEFAULT 0,"
            + " created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP"
            + ")";

    private final String url;

    /** Membuka (atau membuat) berkas database. DataAccessException jika gagal. */
    public Database(String filePath) {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new DataAccessException(
                    "Driver SQLite tidak ditemukan, periksa dependensi sqlite-jdbc", e);
        }
        this.url = "jdbc:sqlite:" + filePath;
        try (Connection c = open(); Statement st = c.createStatement()) {
            st.execute("PRAGMA journal_mode = WAL");
            st.execute(CREATE_USERS);
        } catch (SQLException e) {
            throw new DataAccessException("Gagal membuka database " + filePath, e);
        }
    }

    /** Koneksi baru. Pemanggil wajib menutupnya (try-with-resources). */
    public Connection open() throws SQLException {
        Connection c = DriverManager.getConnection(url);
        try (Statement st = c.createStatement()) {
            st.execute("PRAGMA busy_timeout = 5000");
        } catch (SQLException e) {
            c.close();
            throw e;
        }
        return c;
    }
}
