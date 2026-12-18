package com.tictacchat.protocol;

/** Kode kesalahan, sama persis dengan tabel kode di dokumen protokol. */
public enum ErrorCode {
    BAD_FORMAT(100, "Format pesan salah"),
    UNKNOWN_COMMAND(101, "Perintah tidak dikenal"),
    NOT_ALLOWED(102, "Perintah tidak diizinkan saat ini"),
    INVALID_CREDENTIALS(201, "Username atau password salah"),
    USERNAME_TAKEN(202, "Username sudah dipakai"),
    ALREADY_LOGGED_IN(203, "Akun sudah login di tempat lain"),
    PLAYER_NOT_FOUND(301, "Pemain tidak ditemukan atau tidak online"),
    PLAYER_BUSY(302, "Pemain sedang sibuk"),
    NOT_YOUR_TURN(303, "Bukan giliranmu"),
    CELL_OCCUPIED(304, "Sel sudah terisi"),
    OUT_OF_BOUNDS(305, "Posisi di luar papan"),
    NOT_IN_ROOM(306, "Kamu tidak sedang berada dalam room"),
    SERVER_ERROR(500, "Terjadi kesalahan di server");

    private final int code;
    private final String defaultMessage;

    ErrorCode(int code, String defaultMessage) {
        this.code = code;
        this.defaultMessage = defaultMessage;
    }

    public int code() {
        return code;
    }

    public String defaultMessage() {
        return defaultMessage;
    }

    /** Null jika kode tidak dikenal. */
    public static ErrorCode fromCode(int code) {
        for (ErrorCode e : values()) {
            if (e.code == code) return e;
        }
        return null;
    }
}
