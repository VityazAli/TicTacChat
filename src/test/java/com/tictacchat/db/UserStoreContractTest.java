package com.tictacchat.db;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Kontrak perilaku UserStore. Dijalankan oleh subclass untuk tiap implementasi. */
abstract class UserStoreContractTest {

    protected UserStore store;

    protected abstract UserStore create() throws Exception;

    @BeforeEach
    void setUp() throws Exception {
        store = create();
    }

    private UserStats statsOf(String username) {
        return store.topPlayers(1000).stream()
                .filter(s -> s.username().equals(username))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Tidak ada di leaderboard: " + username));
    }

    @Test
    void createUserSucceedsOnlyOncePerUsername() {
        assertTrue(store.createUser("andi", "rahasia"));
        assertFalse(store.createUser("andi", "lainnya"));
    }

    @Test
    void authenticateAcceptsCorrectPasswordOnly() {
        store.createUser("andi", "rahasia");
        assertTrue(store.authenticate("andi", "rahasia"));
        assertFalse(store.authenticate("andi", "salah"));
        assertFalse(store.authenticate("hantu", "rahasia"));
    }

    @Test
    void usernamesAreCaseSensitive() {
        store.createUser("andi", "rahasia");
        assertFalse(store.authenticate("ANDI", "rahasia"));
        assertTrue(store.createUser("Andi", "rahasia"));
    }

    @Test
    void winAndLossAreRecorded() {
        store.createUser("andi", "rahasia");
        store.createUser("budi", "rahasia");
        store.recordResult("andi", "budi", false);

        assertEquals(new UserStats("andi", 1, 0, 0), statsOf("andi"));
        assertEquals(new UserStats("budi", 0, 1, 0), statsOf("budi"));
    }

    @Test
    void drawIsRecordedForBothPlayers() {
        store.createUser("andi", "rahasia");
        store.createUser("budi", "rahasia");
        store.recordResult("andi", "budi", true);

        assertEquals(1, statsOf("andi").draws());
        assertEquals(1, statsOf("budi").draws());
        assertEquals(0, statsOf("andi").wins());
    }

    @Test
    void leaderboardIsSortedAndLimited() {
        for (String u : new String[] {"andi", "budi", "cici", "dodi"}) {
            store.createUser(u, "rahasia");
        }
        store.recordResult("andi", "budi", false);
        store.recordResult("andi", "budi", false);
        store.recordResult("cici", "dodi", false);
        store.recordResult("budi", "dodi", false);
        // andi 2-0, cici 1-0, budi 1-2, dodi 0-2

        List<UserStats> top = store.topPlayers(3);
        assertEquals(3, top.size());
        assertEquals("andi", top.get(0).username());
        assertEquals("cici", top.get(1).username());
        assertEquals("budi", top.get(2).username());
    }

    @Test
    void unknownPlayerInResultDoesNotBreakTheOtherSide() {
        store.createUser("andi", "rahasia");
        store.recordResult("hantu", "andi", false);
        assertEquals(1, statsOf("andi").losses());
    }

    @Test
    void concurrentRegistrationsAllSucceed() throws Exception {
        int n = 20;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String name = "pemain" + i;
            results.add(pool.submit(() -> store.createUser(name, "rahasia")));
        }
        for (Future<Boolean> f : results) {
            assertTrue(f.get(15, TimeUnit.SECONDS));
        }
        pool.shutdown();
        assertEquals(n, store.topPlayers(100).size());
    }

    @Test
    void concurrentDuplicateRegistrationHasExactlyOneWinner() throws Exception {
        int n = 10;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            results.add(pool.submit(() -> store.createUser("andi", "rahasia")));
        }
        int success = 0;
        for (Future<Boolean> f : results) {
            if (f.get(15, TimeUnit.SECONDS)) success++;
        }
        pool.shutdown();
        assertEquals(1, success);
    }

    @Test
    void concurrentResultsAreNotLost() throws Exception {
        store.createUser("andi", "rahasia");
        store.createUser("budi", "rahasia");
        int n = 20;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        List<Future<?>> tasks = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            tasks.add(pool.submit(() -> store.recordResult("andi", "budi", false)));
        }
        for (Future<?> f : tasks) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertEquals(n, statsOf("andi").wins());
        assertEquals(n, statsOf("budi").losses());
    }
}
