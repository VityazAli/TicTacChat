package com.tictacchat.game;

/** Simbol pemain pada papan. X selalu jalan lebih dulu. */
public enum Symbol {
    X, O;

    public Symbol opposite() {
        return this == X ? O : X;
    }

    /** Karakter yang dipakai di protokol, misalnya pada pesan BOARD. */
    public char toChar() {
        return this == X ? 'X' : 'O';
    }
}
