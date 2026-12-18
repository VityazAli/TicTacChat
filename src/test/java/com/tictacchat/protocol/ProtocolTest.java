package com.tictacchat.protocol;

import static org.junit.jupiter.api.Assertions.*;

import com.tictacchat.game.Board;
import com.tictacchat.game.IllegalMoveException;
import org.junit.jupiter.api.Test;

/**
 * Metode berawalan "server_" ditulis dari sudut pandang server sebagai
 * pemakai Protocol. Berawalan "client_" dari sudut pandang client.
 * Berawalan "format_" menguji penyusunan pesan.
 */
class ProtocolTest {

    private static int codeOfClientLine(String line) {
        return assertThrows(ProtocolException.class,
                () -> Protocol.parseFromClient(line)).getErrorCode().code();
    }

    private static int codeOfServerLine(String line) {
        return assertThrows(ProtocolException.class,
                () -> Protocol.parseFromServer(line)).getErrorCode().code();
    }

    // ---------- sudut pandang server ----------

    @Test
    void server_parsesLogin() throws Exception {
        Message m = Protocol.parseFromClient("LOGIN andi rahasia");
        assertEquals(Command.LOGIN, m.command());
        assertEquals("andi", m.arg(0));
        assertEquals("rahasia", m.arg(1));
    }

    @Test
    void server_parsesMoveWithIntegerArgs() throws Exception {
        Message m = Protocol.parseFromClient("MOVE 1 2");
        assertEquals(1, m.intArg(0));
        assertEquals(2, m.intArg(1));
    }

    @Test
    void server_intArgRejectsNonNumber() throws Exception {
        Message m = Protocol.parseFromClient("MOVE a b");
        ProtocolException e = assertThrows(ProtocolException.class, () -> m.intArg(0));
        assertEquals(100, e.getErrorCode().code());
    }

    @Test
    void server_chatKeepsSpacesInsideText() throws Exception {
        Message m = Protocol.parseFromClient("CHAT_ALL halo  semua   orang");
        assertEquals(1, m.argCount());
        assertEquals("halo  semua   orang", m.arg(0));
    }

    @Test
    void server_parsesZeroArgCommands() throws Exception {
        assertEquals(Command.PING, Protocol.parseFromClient("PING").command());
        assertEquals(Command.LOGOUT, Protocol.parseFromClient("LOGOUT").command());
        assertEquals(Command.RESIGN, Protocol.parseFromClient("RESIGN").command());
    }

    @Test
    void server_stripsTrailingCarriageReturn() throws Exception {
        assertEquals(Command.PING, Protocol.parseFromClient("PING\r").command());
    }

    @Test
    void server_rejectsEmptyAndNullLine() {
        assertEquals(100, codeOfClientLine(""));
        assertEquals(100, codeOfClientLine(null));
    }

    @Test
    void server_rejectsUnknownCommandWithCode101() {
        assertEquals(101, codeOfClientLine("DANCE now"));
    }

    @Test
    void server_rejectsLowercaseCommand() {
        assertEquals(101, codeOfClientLine("login andi rahasia"));
    }

    @Test
    void server_rejectsServerOnlyCommandFromClient() {
        assertEquals(101, codeOfClientLine("START X budi"));
        assertEquals(101, codeOfClientLine("BOARD ........."));
    }

    @Test
    void server_rejectsMissingArgument() {
        assertEquals(100, codeOfClientLine("LOGIN andi"));
        assertEquals(100, codeOfClientLine("MOVE 1"));
        assertEquals(100, codeOfClientLine("CHALLENGE"));
    }

    @Test
    void server_rejectsExtraArgumentAndTrailingSpace() {
        assertEquals(100, codeOfClientLine("PING now"));
        assertEquals(100, codeOfClientLine("PING "));
        assertEquals(100, codeOfClientLine("LOGIN a b c"));
    }

    @Test
    void server_rejectsDoubleSpaceBetweenFixedArgs() {
        assertEquals(100, codeOfClientLine("LOGIN  andi rahasia"));
    }

    @Test
    void server_rejectsEmptyChat() {
        assertEquals(100, codeOfClientLine("CHAT_ALL"));
        assertEquals(100, codeOfClientLine("CHAT_ROOM    "));
    }

    @Test
    void server_lineLengthBoundary() throws Exception {
        String prefix = "CHAT_ALL ";
        String ok = prefix + "a".repeat(Protocol.MAX_LINE_LENGTH - prefix.length());
        assertEquals(Protocol.MAX_LINE_LENGTH, ok.length());
        assertEquals(Command.CHAT_ALL, Protocol.parseFromClient(ok).command());
        assertEquals(100, codeOfClientLine(ok + "a"));
    }

    @Test
    void server_garbageDoesNotThrowRuntimeException() {
        String[] junk = {" ", "   ", "\u0000", "LOGIN\u0000 a b", "\t", "CHAT_ALL\t", "😀", "MOVE -1 -1x"};
        for (String line : junk) {
            try {
                Protocol.parseFromClient(line);
            } catch (ProtocolException expected) {
                // yang penting bukan exception lain
            }
        }
    }

    // ---------- sudut pandang client ----------

    @Test
    void client_parsesStart() throws Exception {
        Message m = Protocol.parseFromServer("START X budi");
        assertEquals(Command.START, m.command());
        assertEquals("X", m.arg(0));
        assertEquals("budi", m.arg(1));
    }

    @Test
    void client_boardPayloadFeedsBoardParse() throws Exception {
        Message m = Protocol.parseFromServer("BOARD ....X...O");
        Board b = Board.parse(m.arg(0));
        assertEquals("....X...O", b.toString());
    }

    @Test
    void client_parsesErrWithReasonText() throws Exception {
        Message m = Protocol.parseFromServer("ERR 303 Bukan giliranmu");
        assertEquals("303", m.arg(0));
        assertEquals("Bukan giliranmu", m.arg(1));
        assertEquals(303, m.intArg(0));
    }

    @Test
    void client_parsesErrWithoutReason() throws Exception {
        Message m = Protocol.parseFromServer("ERR 303");
        assertEquals("303", m.arg(0));
        assertEquals("", m.arg(1));
    }

    @Test
    void client_parsesEmptyPlayersList() throws Exception {
        Message m = Protocol.parseFromServer("PLAYERS");
        assertEquals(1, m.argCount());
        assertEquals("", m.arg(0));
    }

    @Test
    void client_parsesPlayersList() throws Exception {
        Message m = Protocol.parseFromServer("PLAYERS andi:FREE,budi:BUSY");
        assertEquals("andi:FREE,budi:BUSY", m.arg(0));
    }

    @Test
    void client_parsesChatWithSenderAndText() throws Exception {
        Message m = Protocol.parseFromServer("CHAT_ALL andi halo semua");
        assertEquals("andi", m.arg(0));
        assertEquals("halo semua", m.arg(1));
    }

    @Test
    void client_parsesResultAndLeaderboard() throws Exception {
        Message r = Protocol.parseFromServer("RESULT WIN DISCONNECT");
        assertEquals("WIN", r.arg(0));
        assertEquals("DISCONNECT", r.arg(1));
        Message lb = Protocol.parseFromServer("LEADERBOARD andi:5:2:1,budi:3:3:0");
        assertEquals("andi:5:2:1,budi:3:3:0", lb.arg(0));
    }

    @Test
    void client_rejectsClientOnlyCommandFromServer() {
        assertEquals(101, codeOfServerLine("MOVE 0 0"));
        assertEquals(101, codeOfServerLine("LOGIN a b"));
    }

    @Test
    void client_unknownServerCommandIsReportedNotCrashing() {
        assertEquals(101, codeOfServerLine("HELLO world"));
    }

    // ---------- penyusunan pesan ----------

    @Test
    void format_loginRoundTrip() throws Exception {
        Message m = Message.of(Command.LOGIN, "andi", "rahasia");
        String line = Protocol.formatToServer(m);
        assertEquals("LOGIN andi rahasia", line);
        assertEquals(m, Protocol.parseFromClient(line));
    }

    @Test
    void format_serverMessagesRoundTrip() throws Exception {
        Message[] samples = {
                Message.of(Command.START, "O", "andi"),
                Message.of(Command.BOARD, "xo.......".toUpperCase()),
                Message.of(Command.TURN, "X"),
                Message.of(Command.RESULT, "DRAW", "NORMAL"),
                Message.of(Command.CHAT_ROOM, "budi", "ayo lanjut"),
                Message.of(Command.OPPONENT_LEFT),
                Message.of(Command.PONG)
        };
        for (Message m : samples) {
            String line = Protocol.formatToClient(m);
            assertEquals(m, Protocol.parseFromServer(line));
        }
    }

    @Test
    void format_errorFactoryUsesDefaultMessage() throws Exception {
        String line = Protocol.formatToClient(Message.error(ErrorCode.NOT_YOUR_TURN));
        assertEquals("ERR 303 Bukan giliranmu", line);
    }

    @Test
    void format_okFactory() throws Exception {
        assertEquals("OK LOGIN", Protocol.formatToClient(Message.ok(Command.LOGIN)));
    }

    @Test
    void format_emptyOptionalTextHasNoTrailingSpace() throws Exception {
        assertEquals("PLAYERS", Protocol.formatToClient(Message.of(Command.PLAYERS, "")));
        assertEquals("LEADERBOARD", Protocol.formatToClient(Message.of(Command.LEADERBOARD, "")));
    }

    @Test
    void format_rejectsNewlineInChat() {
        Message m = Message.of(Command.CHAT_ALL, "baris1\nbaris2");
        assertEquals(100, assertThrows(ProtocolException.class,
                () -> Protocol.formatToServer(m)).getErrorCode().code());
    }

    @Test
    void format_rejectsSpaceInFixedArgument() {
        Message m = Message.of(Command.LOGIN, "an di", "rahasia");
        assertThrows(ProtocolException.class, () -> Protocol.formatToServer(m));
    }

    @Test
    void format_rejectsWrongArgumentCount() {
        assertThrows(ProtocolException.class,
                () -> Protocol.formatToServer(Message.of(Command.MOVE, "1")));
        assertThrows(ProtocolException.class,
                () -> Protocol.formatToServer(Message.of(Command.PING, "x")));
    }

    @Test
    void format_rejectsCommandOfWrongDirection() {
        assertThrows(ProtocolException.class,
                () -> Protocol.formatToServer(Message.of(Command.PONG)));
        assertThrows(ProtocolException.class,
                () -> Protocol.formatToClient(Message.of(Command.LOGIN, "a", "b")));
    }

    @Test
    void format_rejectsOverlongMessage() {
        Message m = Message.of(Command.CHAT_ALL, "a".repeat(Protocol.MAX_LINE_LENGTH + 100));
        assertThrows(ProtocolException.class, () -> Protocol.formatToServer(m));
    }

    // ---------- validasi dan kode error ----------

    @Test
    void usernameValidation() {
        assertTrue(Protocol.isValidUsername("andi"));
        assertTrue(Protocol.isValidUsername("User123"));
        assertFalse(Protocol.isValidUsername("ab"));
        assertFalse(Protocol.isValidUsername("a".repeat(17)));
        assertFalse(Protocol.isValidUsername("an di"));
        assertFalse(Protocol.isValidUsername("andi!"));
        assertFalse(Protocol.isValidUsername(null));
    }

    @Test
    void passwordValidation() {
        assertTrue(Protocol.isValidPassword("rahasia"));
        assertFalse(Protocol.isValidPassword("abc"));
        assertFalse(Protocol.isValidPassword("ada spasi"));
        assertFalse(Protocol.isValidPassword("a".repeat(33)));
    }

    @Test
    void everyIllegalMoveCodeMapsToAnErrorCode() {
        int[] codes = {
                IllegalMoveException.GAME_NOT_ACTIVE, IllegalMoveException.NOT_YOUR_TURN,
                IllegalMoveException.CELL_OCCUPIED, IllegalMoveException.OUT_OF_BOUNDS,
                IllegalMoveException.NOT_IN_ROOM
        };
        for (int c : codes) {
            assertNotNull(ErrorCode.fromCode(c));
        }
        assertNull(ErrorCode.fromCode(999));
    }

    @Test
    void format_lobbyWithFiftyPlayersFitsInOneLine() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 50; i++) {
            if (i > 0) sb.append(',');
            sb.append("pemain").append(i).append(":FREE");
        }
        Message m = Message.of(Command.PLAYERS, sb.toString());
        assertEquals(m, Protocol.parseFromServer(Protocol.formatToClient(m)));
    }
}
