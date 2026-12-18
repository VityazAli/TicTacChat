package com.tictacchat.db;

import java.util.List;

/** Kontrak penyimpanan akun dan skor. Server hanya mengenal interface ini. */
public interface UserStore {

    /** Mengembalikan false jika username sudah ada. */
    boolean createUser(String username, String password);

    boolean authenticate(String username, String password);

    /**
     * Mencatat hasil satu pertandingan. Jika draw true, kedua pemain mendapat
     * satu seri (urutan winner dan loser tidak berpengaruh). Jika tidak,
     * winner mendapat satu menang dan loser satu kalah.
     */
    void recordResult(String winner, String loser, boolean draw);

    /** Pemain teratas, diurutkan dari jumlah menang terbanyak. */
    List<UserStats> topPlayers(int n);
}
