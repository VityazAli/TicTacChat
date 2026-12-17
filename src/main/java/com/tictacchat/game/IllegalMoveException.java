package com.tictacchat.game;

/**
 * Dilempar saat langkah tidak sah. Membawa kode error yang sama dengan
 * tabel kode kesalahan di dokumen protokol, jadi server tinggal
 * meneruskannya sebagai "ERR kode alasan".
 */
public class IllegalMoveException extends Exception {

    public static final int GAME_NOT_ACTIVE = 102;
    public static final int NOT_YOUR_TURN   = 303;
    public static final int CELL_OCCUPIED   = 304;
    public static final int OUT_OF_BOUNDS   = 305;
    public static final int NOT_IN_ROOM     = 306;

    private final int code;

    public IllegalMoveException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
