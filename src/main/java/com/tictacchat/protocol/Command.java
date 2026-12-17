package com.tictacchat.protocol;

/**
 * Semua nama perintah di protokol TicTacChat. Beberapa nama dipakai di dua
 * arah (CHAT_ALL, CHAT_ROOM, LEADERBOARD) dengan jumlah argumen berbeda,
 * jadi aturan argumen ditentukan oleh {@link Direction}, bukan oleh enum ini.
 */
public enum Command {
    // client ke server
    REGISTER, LOGIN, LOGOUT, LIST, CHALLENGE, ACCEPT, DECLINE,
    MOVE, RESIGN, PING,
    // server ke client
    OK, ERR, PLAYERS, INVITE, INVITE_DECLINED, START, BOARD, TURN,
    RESULT, OPPONENT_LEFT, PONG, SHUTDOWN,
    // dua arah
    CHAT_ALL, CHAT_ROOM, LEADERBOARD;

    /** Mencari perintah berdasarkan nama persis (huruf besar). Null jika tidak ada. */
    public static Command fromName(String name) {
        for (Command c : values()) {
            if (c.name().equals(name)) return c;
        }
        return null;
    }
}
