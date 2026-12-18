package com.tictacchat.db;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Implementasi di memori. Dipakai sebagai stub test dan untuk menjalankan server sebelum ada SQLite. */
public class InMemoryUserStore implements UserStore {

    private static final class Account {
        final String salt;
        final String hash;
        int wins;
        int losses;
        int draws;

        Account(String salt, String hash) {
            this.salt = salt;
            this.hash = hash;
        }
    }

    private final Map<String, Account> accounts = new HashMap<>();

    @Override
    public synchronized boolean createUser(String username, String password) {
        if (accounts.containsKey(username)) {
            return false;
        }
        String salt = PasswordHasher.newSalt();
        accounts.put(username, new Account(salt, PasswordHasher.hash(password, salt)));
        return true;
    }

    @Override
    public synchronized boolean authenticate(String username, String password) {
        Account a = accounts.get(username);
        return a != null && PasswordHasher.matches(password, a.salt, a.hash);
    }

    @Override
    public synchronized void recordResult(String winner, String loser, boolean draw) {
        Account w = accounts.get(winner);
        Account l = accounts.get(loser);
        if (draw) {
            if (w != null) w.draws++;
            if (l != null) l.draws++;
        } else {
            if (w != null) w.wins++;
            if (l != null) l.losses++;
        }
    }

    @Override
    public synchronized List<UserStats> topPlayers(int n) {
        List<UserStats> all = new ArrayList<>();
        for (Map.Entry<String, Account> e : accounts.entrySet()) {
            Account a = e.getValue();
            all.add(new UserStats(e.getKey(), a.wins, a.losses, a.draws));
        }
        all.sort(Comparator.comparingInt(UserStats::wins).reversed()
                .thenComparingInt(UserStats::losses)
                .thenComparing(UserStats::username));
        return all.size() > n ? new ArrayList<>(all.subList(0, n)) : all;
    }
}
