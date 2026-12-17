package com.tictacchat.game;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Ditulis dari sudut pandang GameSession sebagai pemakai Board. */
class BoardTest {

    @Test
    void newBoardIsEmptyAndHasNoWinner() {
        Board b = new Board();
        assertEquals(".........", b.toString());
        assertNull(b.winner());
        assertFalse(b.isFull());
    }

    @Test
    void placeStoresSymbol() throws Exception {
        Board b = new Board();
        b.place(1, 1, Symbol.X);
        assertEquals(Symbol.X, b.get(1, 1));
        assertEquals("....X....", b.toString());
    }

    @Test
    void occupiedCellIsRejectedWithCode304() throws Exception {
        Board b = new Board();
        b.place(0, 0, Symbol.X);
        IllegalMoveException e = assertThrows(IllegalMoveException.class,
                () -> b.place(0, 0, Symbol.O));
        assertEquals(304, e.getCode());
    }

    @Test
    void outOfBoundsIsRejectedWithCode305() {
        Board b = new Board();
        assertEquals(305, assertThrows(IllegalMoveException.class,
                () -> b.place(3, 0, Symbol.X)).getCode());
        assertEquals(305, assertThrows(IllegalMoveException.class,
                () -> b.place(0, -1, Symbol.X)).getCode());
    }

    @Test
    void detectsRowWin() throws Exception {
        Board b = new Board();
        for (int c = 0; c < 3; c++) b.place(2, c, Symbol.O);
        assertEquals(Symbol.O, b.winner());
    }

    @Test
    void detectsColumnWin() throws Exception {
        Board b = new Board();
        for (int r = 0; r < 3; r++) b.place(r, 1, Symbol.X);
        assertEquals(Symbol.X, b.winner());
    }

    @Test
    void detectsBothDiagonals() throws Exception {
        Board d1 = new Board();
        for (int i = 0; i < 3; i++) d1.place(i, i, Symbol.X);
        assertEquals(Symbol.X, d1.winner());

        Board d2 = new Board();
        for (int i = 0; i < 3; i++) d2.place(i, 2 - i, Symbol.O);
        assertEquals(Symbol.O, d2.winner());
    }

    @Test
    void fullBoardWithoutWinnerIsDraw() throws Exception {
        // X O X
        // X O O
        // O X X
        Board b = new Board();
        Symbol[][] layout = {
                {Symbol.X, Symbol.O, Symbol.X},
                {Symbol.X, Symbol.O, Symbol.O},
                {Symbol.O, Symbol.X, Symbol.X}
        };
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 3; c++) b.place(r, c, layout[r][c]);
        assertTrue(b.isFull());
        assertNull(b.winner());
    }

    @Test
    void parseIsInverseOfToString() throws Exception {
        Board b = new Board();
        b.place(0, 0, Symbol.X);
        b.place(1, 2, Symbol.O);
        Board copy = Board.parse(b.toString());
        assertEquals(b.toString(), copy.toString());
    }

    @Test
    void parseRejectsBadInput() {
        assertThrows(IllegalArgumentException.class, () -> Board.parse("XO"));
        assertThrows(IllegalArgumentException.class, () -> Board.parse("XO?......"));
        assertThrows(IllegalArgumentException.class, () -> Board.parse(null));
    }
}
