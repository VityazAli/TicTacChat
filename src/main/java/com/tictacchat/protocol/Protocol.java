package com.tictacchat.protocol;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Aturan format protokol TicTacChat: mengubah baris teks menjadi
 * {@link Message} dan sebaliknya. Dipakai bersama oleh server dan client,
 * jadi perubahan format cukup dilakukan di sini.
 *
 * Satu pesan satu baris, kolom dipisah tepat satu spasi, maksimal 512
 * karakter. Perintah ditulis huruf besar dan bersifat case-sensitive.
 */
public final class Protocol {

    public static final int DEFAULT_PORT = 5000;
    public static final int MAX_LINE_LENGTH = 4096;

    /** Client mengirim PING tiap interval ini. */
    public static final int PING_INTERVAL_MS = 5_000;
    /** Client menyatakan server mati jika tidak ada data selama ini. */
    public static final int CLIENT_TIMEOUT_MS = 10_000;
    /** Server menyatakan client mati jika tidak ada data selama ini. */
    public static final int SERVER_TIMEOUT_MS = 15_000;
    /** Tantangan kedaluwarsa setelah waktu ini. */
    public static final int INVITE_TIMEOUT_MS = 30_000;

    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9]{3,16}");
    private static final Pattern PASSWORD = Pattern.compile("\\S{4,32}");

    private enum TextMode { NONE, OPTIONAL, REQUIRED }

    /** fixed: jumlah argumen satu kata. text: apakah ada sisa baris berupa teks bebas. */
    private record Spec(int fixed, TextMode text) {
        int argCount() {
            return fixed + (text == TextMode.NONE ? 0 : 1);
        }
    }

    private static final Map<Command, Spec> CLIENT_SPECS = new EnumMap<>(Command.class);
    private static final Map<Command, Spec> SERVER_SPECS = new EnumMap<>(Command.class);

    static {
        client(Command.REGISTER, 2, TextMode.NONE);
        client(Command.LOGIN, 2, TextMode.NONE);
        client(Command.LOGOUT, 0, TextMode.NONE);
        client(Command.LIST, 0, TextMode.NONE);
        client(Command.CHALLENGE, 1, TextMode.NONE);
        client(Command.ACCEPT, 1, TextMode.NONE);
        client(Command.DECLINE, 1, TextMode.NONE);
        client(Command.MOVE, 2, TextMode.NONE);
        client(Command.RESIGN, 0, TextMode.NONE);
        client(Command.CHAT_ALL, 0, TextMode.REQUIRED);
        client(Command.CHAT_ROOM, 0, TextMode.REQUIRED);
        client(Command.LEADERBOARD, 0, TextMode.NONE);
        client(Command.PING, 0, TextMode.NONE);

        server(Command.OK, 1, TextMode.NONE);
        server(Command.ERR, 1, TextMode.OPTIONAL);
        server(Command.PLAYERS, 0, TextMode.OPTIONAL);
        server(Command.INVITE, 1, TextMode.NONE);
        server(Command.INVITE_DECLINED, 1, TextMode.NONE);
        server(Command.START, 2, TextMode.NONE);
        server(Command.BOARD, 1, TextMode.NONE);
        server(Command.TURN, 1, TextMode.NONE);
        server(Command.RESULT, 2, TextMode.NONE);
        server(Command.OPPONENT_LEFT, 0, TextMode.NONE);
        server(Command.CHAT_ALL, 1, TextMode.REQUIRED);
        server(Command.CHAT_ROOM, 1, TextMode.REQUIRED);
        server(Command.LEADERBOARD, 0, TextMode.OPTIONAL);
        server(Command.PONG, 0, TextMode.NONE);
        server(Command.SHUTDOWN, 0, TextMode.NONE);
    }

    private static void client(Command c, int fixed, TextMode t) {
        CLIENT_SPECS.put(c, new Spec(fixed, t));
    }

    private static void server(Command c, int fixed, TextMode t) {
        SERVER_SPECS.put(c, new Spec(fixed, t));
    }

    private Protocol() { }

    // ---------- pintasan yang dipakai server dan client ----------

    /** Dipakai server untuk membaca baris dari client. */
    public static Message parseFromClient(String line) throws ProtocolException {
        return parse(line, Direction.CLIENT_TO_SERVER);
    }

    /** Dipakai client untuk membaca baris dari server. */
    public static Message parseFromServer(String line) throws ProtocolException {
        return parse(line, Direction.SERVER_TO_CLIENT);
    }

    /** Dipakai client untuk menyusun baris yang akan dikirim ke server. */
    public static String formatToServer(Message m) throws ProtocolException {
        return format(m, Direction.CLIENT_TO_SERVER);
    }

    /** Dipakai server untuk menyusun baris yang akan dikirim ke client. */
    public static String formatToClient(Message m) throws ProtocolException {
        return format(m, Direction.SERVER_TO_CLIENT);
    }

    // ---------- inti ----------

    public static Message parse(String line, Direction direction) throws ProtocolException {
        if (line == null) {
            throw bad("Baris kosong");
        }
        while (line.endsWith("\r") || line.endsWith("\n")) {
            line = line.substring(0, line.length() - 1);
        }
        if (line.isEmpty()) {
            throw bad("Baris kosong");
        }
        if (line.length() > MAX_LINE_LENGTH) {
            throw bad("Baris lebih dari " + MAX_LINE_LENGTH + " karakter");
        }
        if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) {
            throw bad("Pesan tidak boleh berisi newline");
        }

        int firstSpace = line.indexOf(' ');
        String name = firstSpace < 0 ? line : line.substring(0, firstSpace);
        String remaining = firstSpace < 0 ? null : line.substring(firstSpace + 1);

        Command command = Command.fromName(name);
        Spec spec = command == null ? null : specs(direction).get(command);
        if (spec == null) {
            throw new ProtocolException(ErrorCode.UNKNOWN_COMMAND,
                    "Perintah tidak dikenal: " + name);
        }

        List<String> args = new ArrayList<>(spec.argCount());
        for (int i = 0; i < spec.fixed(); i++) {
            if (remaining == null || remaining.isEmpty()) {
                throw bad("Argumen kurang untuk " + name);
            }
            int space = remaining.indexOf(' ');
            String token;
            if (space < 0) {
                token = remaining;
                remaining = null;
            } else {
                token = remaining.substring(0, space);
                remaining = remaining.substring(space + 1);
            }
            if (token.isEmpty()) {
                throw bad("Spasi ganda pada " + name);
            }
            args.add(token);
        }

        switch (spec.text()) {
            case NONE:
                if (remaining != null) {
                    throw bad("Argumen berlebih untuk " + name);
                }
                break;
            case REQUIRED:
                if (remaining == null || remaining.isBlank()) {
                    throw bad("Teks wajib diisi untuk " + name);
                }
                args.add(remaining);
                break;
            case OPTIONAL:
                args.add(remaining == null ? "" : remaining);
                break;
        }
        return new Message(command, args);
    }

    public static String format(Message message, Direction direction) throws ProtocolException {
        Spec spec = specs(direction).get(message.command());
        if (spec == null) {
            throw new ProtocolException(ErrorCode.UNKNOWN_COMMAND,
                    message.command() + " tidak valid untuk arah " + direction);
        }
        if (message.argCount() != spec.argCount()) {
            throw bad(message.command() + " butuh " + spec.argCount()
                    + " argumen, diberi " + message.argCount());
        }

        StringBuilder sb = new StringBuilder(message.command().name());
        for (int i = 0; i < spec.fixed(); i++) {
            String a = message.arg(i);
            if (a.isEmpty() || containsWhitespace(a)) {
                throw bad("Argumen ke-" + (i + 1) + " tidak boleh kosong atau berspasi");
            }
            sb.append(' ').append(a);
        }
        if (spec.text() != TextMode.NONE) {
            String t = message.arg(spec.fixed());
            if (t.indexOf('\n') >= 0 || t.indexOf('\r') >= 0) {
                throw bad("Teks tidak boleh berisi newline");
            }
            if (spec.text() == TextMode.REQUIRED && t.isBlank()) {
                throw bad("Teks wajib diisi");
            }
            if (!t.isEmpty()) {
                sb.append(' ').append(t);
            }
        }
        if (sb.length() > MAX_LINE_LENGTH) {
            throw bad("Pesan lebih dari " + MAX_LINE_LENGTH + " karakter");
        }
        return sb.toString();
    }

    // ---------- validasi akun ----------

    /** 3 sampai 16 karakter, hanya huruf dan angka. */
    public static boolean isValidUsername(String s) {
        return s != null && USERNAME.matcher(s).matches();
    }

    /** 4 sampai 32 karakter tanpa spasi. */
    public static boolean isValidPassword(String s) {
        return s != null && PASSWORD.matcher(s).matches();
    }

    // ---------- helper ----------

    private static Map<Command, Spec> specs(Direction d) {
        return d == Direction.CLIENT_TO_SERVER ? CLIENT_SPECS : SERVER_SPECS;
    }

    private static boolean containsWhitespace(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) return true;
        }
        return false;
    }

    private static ProtocolException bad(String why) {
        return new ProtocolException(ErrorCode.BAD_FORMAT, why);
    }
}
