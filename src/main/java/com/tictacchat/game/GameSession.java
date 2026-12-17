package com.tictacchat.game;

/**
 * Satu pertandingan antara dua pemain. Server memakai kelas ini sebagai
 * wasit: semua langkah divalidasi di sini. Method dibuat synchronized
 * karena dua ClientHandler (dua thread) bisa mengaksesnya bersamaan.
 */
public class GameSession {

    private final String playerX;
    private final String playerO;
    private final Board board = new Board();

    private Symbol turn = Symbol.X;
    private boolean finished = false;
    private String winnerName = null;   // null berarti seri atau belum selesai

    public GameSession(String playerX, String playerO) {
        if (playerX == null || playerO == null || playerX.equals(playerO)) {
            throw new IllegalArgumentException("Dua pemain harus berbeda");
        }
        this.playerX = playerX;
        this.playerO = playerO;
    }

    public synchronized MoveStatus move(String player, int row, int col)
            throws IllegalMoveException {
        if (finished) {
            throw new IllegalMoveException(IllegalMoveException.GAME_NOT_ACTIVE,
                    "Permainan sudah selesai");
        }
        Symbol symbol = symbolOf(player);
        if (symbol != turn) {
            throw new IllegalMoveException(IllegalMoveException.NOT_YOUR_TURN,
                    "Bukan giliranmu");
        }

        board.place(row, col, symbol);

        if (board.winner() != null) {
            finished = true;
            winnerName = player;
            return MoveStatus.WIN;
        }
        if (board.isFull()) {
            finished = true;
            return MoveStatus.DRAW;
        }
        turn = turn.opposite();
        return MoveStatus.CONTINUE;
    }

    /** Pemain menyerah, lawan menang. */
    public synchronized void resign(String player) throws IllegalMoveException {
        if (finished) {
            throw new IllegalMoveException(IllegalMoveException.GAME_NOT_ACTIVE,
                    "Permainan sudah selesai");
        }
        symbolOf(player); // memastikan pemain memang bagian dari sesi
        finished = true;
        winnerName = opponentOf(player);
    }

    /** Dipanggil server saat salah satu pemain putus koneksi. */
    public synchronized void forfeit(String disconnectedPlayer) {
        if (finished) return;
        finished = true;
        winnerName = opponentOf(disconnectedPlayer);
    }

    public synchronized String boardString() {
        return board.toString();
    }

    public synchronized Symbol currentTurn() {
        return turn;
    }

    public synchronized String currentTurnPlayer() {
        return turn == Symbol.X ? playerX : playerO;
    }

    public synchronized boolean isFinished() {
        return finished;
    }

    /** Nama pemenang, atau null kalau seri atau belum selesai. */
    public synchronized String getWinnerName() {
        return winnerName;
    }

    public String getPlayerX() { return playerX; }
    public String getPlayerO() { return playerO; }

    public boolean hasPlayer(String player) {
        return playerX.equals(player) || playerO.equals(player);
    }

    public String opponentOf(String player) {
        if (playerX.equals(player)) return playerO;
        if (playerO.equals(player)) return playerX;
        throw new IllegalArgumentException("Bukan pemain sesi ini: " + player);
    }

    private Symbol symbolOf(String player) throws IllegalMoveException {
        if (playerX.equals(player)) return Symbol.X;
        if (playerO.equals(player)) return Symbol.O;
        throw new IllegalMoveException(IllegalMoveException.NOT_IN_ROOM,
                "Kamu tidak berada dalam room ini");
    }
}
