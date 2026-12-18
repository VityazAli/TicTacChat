package com.tictacchat.db;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

class UserDaoTest extends UserStoreContractTest {

    @TempDir
    Path dir;

    private String dbFile() {
        return dir.resolve("test.db").toString();
    }

    @Override
    protected UserStore create() {
        return new UserDao(new Database(dbFile()));
    }

    private String[] hashAndSaltOf(String username) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dbFile());
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT password_hash, salt FROM users WHERE username = '" + username + "'")) {
            assertTrue(rs.next());
            return new String[] {rs.getString(1), rs.getString(2)};
        }
    }

    @Test
    void passwordIsNotStoredAsPlainText() throws Exception {
        store.createUser("andi", "rahasia123");
        String[] row = hashAndSaltOf("andi");
        assertFalse(row[0].contains("rahasia123"));
        assertEquals(64, row[0].length());     // SHA-256 dalam heksadesimal
        assertFalse(row[1].isEmpty());
    }

    @Test
    void samePasswordGetsDifferentHashesBecauseOfSalt() throws Exception {
        store.createUser("andi", "samapass");
        store.createUser("budi", "samapass");
        assertNotEquals(hashAndSaltOf("andi")[0], hashAndSaltOf("budi")[0]);
    }

    @Test
    void sqlInjectionAttemptIsTreatedAsPlainText() {
        store.createUser("andi", "rahasia");
        assertFalse(store.authenticate("andi' OR '1'='1", "apa saja"));
        assertTrue(store.authenticate("andi", "rahasia"));
    }

    @Test
    void dataSurvivesReopeningTheFile() {
        store.createUser("andi", "rahasia");
        store.recordResult("andi", "hantu", false);

        UserStore reopened = new UserDao(new Database(dbFile()));
        assertTrue(reopened.authenticate("andi", "rahasia"));
        assertEquals(1, reopened.topPlayers(10).get(0).wins());
    }

    @Test
    void unopenablePathThrowsDataAccessException() {
        String bad = dir.resolve("folder-tidak-ada").resolve("x.db").toString();
        assertThrows(DataAccessException.class, () -> new Database(bad));
    }
}
