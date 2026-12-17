package com.tictacchat.game;

/**
 * Papan tic-tac-toe 3x3. Kelas ini murni logika: tidak tahu soal
 * jaringan, GUI, maupun database.
 */
public class Board {

    public static final int SIZE = 3;
    private static final char EMPTY = '.';

    private final Symbol[][] cells = new Symbol[SIZE][SIZE];

    /** Menaruh simbol di sel (row, col). Indeks dimulai dari 0. */
    public void place(int row, int col, Symbol symbol) throws IllegalMoveException {
        if (row < 0 || row >= SIZE || col < 0 || col >= SIZE) {
            throw new IllegalMoveException(IllegalMoveException.OUT_OF_BOUNDS,
                    "Posisi di luar papan");
        }
        if (cells[row][col] != null) {
            throw new IllegalMoveException(IllegalMoveException.CELL_OCCUPIED,
                    "Sel sudah terisi");
        }
        cells[row][col] = symbol;
    }

    public Symbol get(int row, int col) {
        return cells[row][col];
    }

    /** Mengembalikan simbol pemenang, atau null kalau belum ada. */
    public Symbol winner() {
        for (int i = 0; i < SIZE; i++) {
            Symbol r = line(cells[i][0], cells[i][1], cells[i][2]);
            if (r != null) return r;
            Symbol c = line(cells[0][i], cells[1][i], cells[2][i]);
            if (c != null) return c;
        }
        Symbol d1 = line(cells[0][0], cells[1][1], cells[2][2]);
        if (d1 != null) return d1;
        return line(cells[0][2], cells[1][1], cells[2][0]);
    }

    private static Symbol line(Symbol a, Symbol b, Symbol c) {
        return (a != null && a == b && b == c) ? a : null;
    }

    public boolean isFull() {
        for (Symbol[] row : cells) {
            for (Symbol s : row) {
                if (s == null) return false;
            }
        }
        return true;
    }

    /** 9 karakter, baris demi baris: '.', 'X', atau 'O'. Format pesan BOARD. */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(SIZE * SIZE);
        for (Symbol[] row : cells) {
            for (Symbol s : row) {
                sb.append(s == null ? EMPTY : s.toChar());
            }
        }
        return sb.toString();
    }

    /** Kebalikan toString, dipakai client untuk membaca pesan BOARD. */
    public static Board parse(String encoded) {
        if (encoded == null || encoded.length() != SIZE * SIZE) {
            throw new IllegalArgumentException("Papan harus 9 karakter");
        }
        Board board = new Board();
        for (int i = 0; i < encoded.length(); i++) {
            char ch = encoded.charAt(i);
            Symbol s;
            switch (ch) {
                case 'X': s = Symbol.X; break;
                case 'O': s = Symbol.O; break;
                case EMPTY: s = null; break;
                default: throw new IllegalArgumentException("Karakter tidak valid: " + ch);
            }
            board.cells[i / SIZE][i % SIZE] = s;
        }
        return board;
    }
}
