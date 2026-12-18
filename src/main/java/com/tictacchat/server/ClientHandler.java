package com.tictacchat.server;

import com.tictacchat.db.DataAccessException;
import com.tictacchat.db.UserStats;
import com.tictacchat.db.UserStore;
import com.tictacchat.protocol.Command;
import com.tictacchat.protocol.ErrorCode;
import com.tictacchat.protocol.LineReader;
import com.tictacchat.protocol.Message;
import com.tictacchat.protocol.Protocol;
import com.tictacchat.protocol.ProtocolException;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Melayani satu client. Berjalan di thread sendiri. */
public class ClientHandler implements Runnable {

    public enum State { CONNECTED, LOBBY, PENDING, IN_GAME, CLOSED }

    private static final Logger LOG = Logger.getLogger(ClientHandler.class.getName());

    /** Perintah yang diizinkan pada tiap state (sesuai dokumen spesifikasi bagian 5.5). */
    private static final Map<State, Set<Command>> ALLOWED = new EnumMap<>(State.class);

    static {
        ALLOWED.put(State.CONNECTED, EnumSet.of(Command.REGISTER, Command.LOGIN, Command.PING));
        ALLOWED.put(State.LOBBY, EnumSet.of(Command.LIST, Command.CHAT_ALL, Command.CHALLENGE,
                Command.LEADERBOARD, Command.LOGOUT, Command.PING));
        ALLOWED.put(State.PENDING, EnumSet.of(Command.ACCEPT, Command.DECLINE,
                Command.PING, Command.CHAT_ALL));
        ALLOWED.put(State.IN_GAME, EnumSet.of(Command.MOVE, Command.RESIGN,
                Command.CHAT_ROOM, Command.PING));
        ALLOWED.put(State.CLOSED, EnumSet.noneOf(Command.class));
    }

    private final Socket socket;
    private final RoomManager rooms;
    private final UserStore store;
    private final String remote;
    private final Writer out;
    private final Object writeLock = new Object();

    private volatile State state = State.CONNECTED;
    private volatile String username;

    public ClientHandler(Socket socket, RoomManager rooms, UserStore store) throws IOException {
        this.socket = socket;
        this.rooms = rooms;
        this.store = store;
        this.remote = String.valueOf(socket.getRemoteSocketAddress());
        this.out = new BufferedWriter(
                new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
    }

    // ---------- siklus hidup ----------

    @Override
    public void run() {
        rooms.register(this);
        LOG.info("Koneksi masuk dari " + remote);
        try {
            socket.setSoTimeout(Protocol.SERVER_TIMEOUT_MS);
            LineReader reader = new LineReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                try {
                    handle(Protocol.parseFromClient(line));
                } catch (ProtocolException e) {
                    send(Message.error(e.getErrorCode(), e.getMessage()));
                } catch (RuntimeException e) {
                    LOG.log(Level.WARNING, "Kesalahan tak terduga dari " + remote, e);
                    send(Message.error(ErrorCode.SERVER_ERROR));
                }
            }
            LOG.info(remote + " menutup koneksi");
        } catch (SocketTimeoutException e) {
            LOG.info(remote + " tidak mengirim data, dianggap mati");
        } catch (IOException e) {
            LOG.info(remote + " koneksi terputus: " + e.getMessage());
        } finally {
            rooms.leave(this);
            rooms.unregister(this);
            state = State.CLOSED;
            close();
        }
    }

    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // sudah tertutup
        }
    }

    // ---------- kirim pesan ----------

    /** Aman dipanggil dari thread mana pun. Jika gagal menulis, koneksi ditutup. */
    public void send(Message message) {
        String line;
        try {
            line = Protocol.formatToClient(message);
        } catch (ProtocolException e) {
            LOG.warning("Gagal menyusun pesan " + message + ": " + e.getMessage());
            return;
        }
        synchronized (writeLock) {
            try {
                out.write(line);
                out.write('\n');
                out.flush();
            } catch (IOException e) {
                LOG.info("Gagal menulis ke " + remote + ": " + e.getMessage());
                close();
            }
        }
    }

    // ---------- penanganan perintah ----------

    private void handle(Message m) throws ProtocolException {
        Command c = m.command();
        if (!ALLOWED.get(state).contains(c)) {
            throw new ProtocolException(ErrorCode.NOT_ALLOWED,
                    "Perintah " + c + " tidak diizinkan pada state " + state);
        }
        switch (c) {
            case PING:
                send(Message.of(Command.PONG));
                break;
            case REGISTER:
                doRegister(m);
                break;
            case LOGIN:
                doLogin(m);
                break;
            case LOGOUT:
                rooms.leave(this);
                send(Message.ok(Command.LOGOUT));
                break;
            case LIST:
                send(rooms.playersMessage());
                break;
            case LEADERBOARD:
                send(Message.of(Command.LEADERBOARD, leaderboardData()));
                break;
            case CHAT_ALL:
                rooms.chatAll(this, m.arg(0));
                break;
            case CHAT_ROOM:
                rooms.chatRoom(this, m.arg(0));
                break;
            case CHALLENGE:
                rooms.challenge(this, m.arg(0));
                break;
            case ACCEPT:
                rooms.accept(this, m.arg(0));
                break;
            case DECLINE:
                rooms.decline(this, m.arg(0));
                break;
            case MOVE:
                rooms.move(this, m.intArg(0), m.intArg(1));
                break;
            case RESIGN:
                rooms.resign(this);
                break;
            default:
                throw new ProtocolException(ErrorCode.UNKNOWN_COMMAND,
                        "Perintah tidak dikenal: " + c);
        }
    }

    private void doRegister(Message m) throws ProtocolException {
        String user = m.arg(0);
        String pass = m.arg(1);
        if (!Protocol.isValidUsername(user)) {
            throw new ProtocolException(ErrorCode.BAD_FORMAT,
                    "Username 3-16 karakter, hanya huruf dan angka");
        }
        if (!Protocol.isValidPassword(pass)) {
            throw new ProtocolException(ErrorCode.BAD_FORMAT,
                    "Password 4-32 karakter tanpa spasi");
        }
        boolean created;
        try {
            created = store.createUser(user, pass);
        } catch (DataAccessException e) {
            throw storeFailure(e);
        }
        if (!created) {
            throw new ProtocolException(ErrorCode.USERNAME_TAKEN,
                    ErrorCode.USERNAME_TAKEN.defaultMessage());
        }
        send(Message.ok(Command.REGISTER));
    }

    private void doLogin(Message m) throws ProtocolException {
        String user = m.arg(0);
        String pass = m.arg(1);
        boolean valid;
        try {
            valid = Protocol.isValidUsername(user) && store.authenticate(user, pass);
        } catch (DataAccessException e) {
            throw storeFailure(e);
        }
        if (!valid) {
            throw new ProtocolException(ErrorCode.INVALID_CREDENTIALS,
                    ErrorCode.INVALID_CREDENTIALS.defaultMessage());
        }
        if (!rooms.login(this, user)) {
            throw new ProtocolException(ErrorCode.ALREADY_LOGGED_IN,
                    ErrorCode.ALREADY_LOGGED_IN.defaultMessage());
        }
        LOG.info(user + " login dari " + remote);
        rooms.broadcastPlayers();
    }

    private String leaderboardData() throws ProtocolException {
        try {
            StringJoiner joiner = new StringJoiner(",");
            for (UserStats s : store.topPlayers(10)) {
                joiner.add(s.username() + ":" + s.wins() + ":" + s.losses() + ":" + s.draws());
            }
            return joiner.toString();
        } catch (DataAccessException e) {
            throw storeFailure(e);
        }
    }

    private ProtocolException storeFailure(DataAccessException e) {
        LOG.log(Level.SEVERE, "Database bermasalah", e);
        return new ProtocolException(ErrorCode.SERVER_ERROR, ErrorCode.SERVER_ERROR.defaultMessage());
    }

    // ---------- dipakai RoomManager ----------

    public State getState() {
        return state;
    }

    void setState(State state) {
        this.state = state;
    }

    public String getUsername() {
        return username;
    }

    /** Dipanggil RoomManager saat login sukses. */
    void setIdentity(String username) {
        this.username = username;
        this.state = State.LOBBY;
    }

    /** Dipanggil RoomManager saat logout atau disconnect. */
    void clearIdentity() {
        this.username = null;
        this.state = State.CONNECTED;
    }
}
