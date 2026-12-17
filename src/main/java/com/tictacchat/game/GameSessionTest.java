package com.tictacchat.game;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Ditulis dari sudut pandang server (ClientHandler) sebagai pemakai GameSession. */
class GameSessionTest {

    private GameSession game;

    @BeforeEach
    void setUp() {
        game = new GameSession("andi", "budi");
    }

    @Test
    void xStartsFirst() {
        assertEquals(Symbol.X, game.currentTurn());
        assertEquals("andi", game.currentTurnPlayer());
    }

    @Test
    void turnAlternatesAfterValidMove() throws Exception {
        assertEquals(MoveStatus.CONTINUE, game.move("andi", 1, 1));
        assertEquals("budi", game.currentTurnPlayer());
        assertEquals("....X....", game.boardString());
    }

    @Test
    void movingOutOfTurnGivesCode303AndKeepsTurn() {
        IllegalMoveException e = assertThrows(IllegalMoveException.class,
                () -> game.move("budi", 0, 0));
        assertEquals(303, e.getCode());
        assertEquals("andi", game.currentTurnPlayer());
    }

    @Test
    void illegalMoveDoesNotChangeTurn() throws Exception {
        game.move("andi", 0, 0);
        assertThrows(IllegalMoveException.class, () -> game.move("budi", 0, 0));
        assertEquals("budi", game.currentTurnPlayer());
    }

    @Test
    void strangerCannotMoveGivesCode306() {
        IllegalMoveException e = assertThrows(IllegalMoveException.class,
                () -> game.move("cici", 0, 0));
        assertEquals(306, e.getCode());
    }

    @Test
    void playerXWinsWithTopRow() throws Exception {
        game.move("andi", 0, 0);
        game.move("budi", 1, 0);
        game.move("andi", 0, 1);
        game.move("budi", 1, 1);
        assertEquals(MoveStatus.WIN, game.move("andi", 0, 2));
        assertTrue(game.isFinished());
        assertEquals("andi", game.getWinnerName());
    }

    @Test
    void drawWhenBoardFillsUp() throws Exception {
        // urutan yang berakhir seri
        int[][] moves = {
                {0, 0}, {0, 1}, {0, 2},
                {1, 1}, {1, 0}, {1, 2},
                {2, 1}, {2, 0}, {2, 2}
        };
        MoveStatus last = null;
        for (int i = 0; i < moves.length; i++) {
            String p = (i % 2 == 0) ? "andi" : "budi";
            last = game.move(p, moves[i][0], moves[i][1]);
        }
        assertEquals(MoveStatus.DRAW, last);
        assertTrue(game.isFinished());
        assertNull(game.getWinnerName());
    }

    @Test
    void noMovesAfterGameFinished() throws Exception {
        game.resign("budi");
        IllegalMoveException e = assertThrows(IllegalMoveException.class,
                () -> game.move("andi", 0, 0));
        assertEquals(102, e.getCode());
    }

    @Test
    void resignGivesWinToOpponent() throws Exception {
        game.resign("andi");
        assertTrue(game.isFinished());
        assertEquals("budi", game.getWinnerName());
    }

    @Test
    void forfeitGivesWinToOpponent() {
        game.forfeit("budi");
        assertTrue(game.isFinished());
        assertEquals("andi", game.getWinnerName());
    }

    @Test
    void forfeitAfterFinishDoesNotChangeResult() throws Exception {
        game.resign("andi");
        game.forfeit("budi");
        assertEquals("budi", game.getWinnerName());
    }

    @Test
    void samePlayerTwiceIsRejectedInConstructor() {
        assertThrows(IllegalArgumentException.class,
                () -> new GameSession("andi", "andi"));
    }
}
