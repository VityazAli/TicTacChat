package com.tictacchat.server;

import com.tictacchat.db.DataAccessException;
import com.tictacchat.db.UserStore;
import com.tictacchat.game.GameSession;
import com.tictacchat.game.IllegalMoveException;
import com.tictacchat.game.MoveStatus;
import com.tictacchat.protocol.Command;
import com.tictacchat.protocol.ErrorCode;
import com.tictacchat.protocol.Message;
import com.tictacchat.protocol.Protocol;
import com.tictacchat.protocol.ProtocolException;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Menyimpan siapa yang online, tantangan yang menggantung, dan permainan
 * yang berjalan. Semua method publik memakai satu lock (this).
 */
public class RoomManager {

    private static final Logger LOG = Logger.getLogger(RoomManager.class.getName());

    private static final class Invite {
        final String challenger;
        final String target;
        ScheduledFuture<?> timeout;

        Invite(String challenger, String target) {
            this.challenger = challenger;
            this.target = target;
        }

        String other(String me) {
            return challenger.equals(me) ? target : challenger;
        }
    }

    private final UserStore store;
    private final Set<ClientHandler> connections = new HashSet<>();
    private final Map<String, ClientHandler> online = new LinkedHashMap<>();
    private final Map<String, Invite> invites = new HashMap<>();      // kunci: challenger dan target
    private final Map<String, GameSession> sessions = new HashMap<>(); // kunci: kedua pemain
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "invite-timer");
        t.setDaemon(true);
        return t;
    });

    public RoomManager(UserStore store) {
        this.store = store;
    }

    // ---------- koneksi ----------

    public synchronized void register(ClientHandler h) {
        connections.add(h);
    }

    public synchronized void unregister(ClientHandler h) {
        connections.remove(h);
    }

    /** Dipanggil saat server berhenti terencana. */
    public synchronized void shutdownAll() {
        for (ClientHandler h : connections) {
            h.send(Message.of(Command.SHUTDOWN));
            h.close();
        }
    }

    public void close() {
        timer.shutdownNow();
    }

    // ---------- login dan logout ----------

    /** Mengembalikan false jika akun sudah online. Jika sukses, OK LOGIN langsung dikirim. */
    public synchronized boolean login(ClientHandler h, String username) {
        if (online.containsKey(username)) {
            return false;
        }
        online.put(username, h);
        h.setIdentity(username);
        h.send(Message.ok(Command.LOGIN));
        return true;
    }

    /**
     * Dipakai untuk LOGOUT maupun disconnect. Membatalkan tantangan,
     * menyerahkan kemenangan ke lawan jika sedang bermain, lalu menghapus
     * pemain dari daftar online.
     */
    public synchronized void leave(ClientHandler h) {
        String user = h.getUsername();
        if (user == null || online.get(user) != h) {
            return;
        }

        Invite inv = invites.get(user);
        if (inv != null) {
            cancelInvite(inv);
            ClientHandler other = online.get(inv.other(user));
            if (other != null) {
                other.setState(ClientHandler.State.LOBBY);
                other.send(Message.of(Command.INVITE_DECLINED, user));
            }
        }

        GameSession g = sessions.get(user);
        if (g != null && !g.isFinished()) {
            String opponent = g.opponentOf(user);
            g.forfeit(user);
            sendTo(opponent, Message.of(Command.OPPONENT_LEFT));
            sendTo(opponent, result("WIN", "DISCONNECT"));
            endGame(g, opponent, user, false);
            LOG.info(user + " putus saat bermain, " + opponent + " menang");
        }

        online.remove(user);
        h.clearIdentity();
        LOG.info(user + " keluar");
        broadcastPlayers();
    }

    // ---------- daftar pemain dan chat ----------

    public synchronized Message playersMessage() {
        StringJoiner joiner = new StringJoiner(",");
        for (Map.Entry<String, ClientHandler> e : online.entrySet()) {
            boolean free = e.getValue().getState() == ClientHandler.State.LOBBY;
            joiner.add(e.getKey() + ":" + (free ? "FREE" : "BUSY"));
        }
        return Message.of(Command.PLAYERS, joiner.toString());
    }

    public synchronized void broadcastPlayers() {
        Message m = playersMessage();
        for (ClientHandler h : online.values()) {
            h.send(m);
        }
    }

    /** Chat lobby. Pemain yang sedang bermain tidak ikut menerima. */
    public synchronized void chatAll(ClientHandler h, String text) {
        Message m = Message.of(Command.CHAT_ALL, h.getUsername(), text);
        for (ClientHandler other : online.values()) {
            if (other.getState() != ClientHandler.State.IN_GAME) {
                other.send(m);
            }
        }
    }

    public synchronized void chatRoom(ClientHandler h, String text) throws ProtocolException {
        GameSession g = requireSession(h);
        sendToPlayers(g, Message.of(Command.CHAT_ROOM, h.getUsername(), text));
    }

    // ---------- tantangan ----------

    public synchronized void challenge(ClientHandler h, String targetName) throws ProtocolException {
        String me = h.getUsername();
        if (me == null || h.getState() != ClientHandler.State.LOBBY) {
            throw error(ErrorCode.NOT_ALLOWED);
        }
        if (me.equals(targetName)) {
            throw new ProtocolException(ErrorCode.NOT_ALLOWED, "Tidak bisa menantang diri sendiri");
        }
        ClientHandler target = online.get(targetName);
        if (target == null) {
            throw error(ErrorCode.PLAYER_NOT_FOUND);
        }
        if (target.getState() != ClientHandler.State.LOBBY) {
            throw error(ErrorCode.PLAYER_BUSY);
        }

        Invite inv = new Invite(me, targetName);
        inv.timeout = timer.schedule(() -> expireInvite(inv),
                Protocol.INVITE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        invites.put(me, inv);
        invites.put(targetName, inv);
        h.setState(ClientHandler.State.PENDING);
        target.setState(ClientHandler.State.PENDING);

        h.send(Message.ok(Command.CHALLENGE));
        target.send(Message.of(Command.INVITE, me));
        broadcastPlayers();
    }

    public synchronized void accept(ClientHandler h, String challengerName) throws ProtocolException {
        String me = h.getUsername();
        Invite inv = requireInviteFor(me, challengerName);
        ClientHandler challenger = online.get(inv.challenger);
        cancelInvite(inv);
        if (challenger == null) {
            h.setState(ClientHandler.State.LOBBY);
            throw error(ErrorCode.PLAYER_NOT_FOUND);
        }

        GameSession g = new GameSession(inv.challenger, me);   // penantang jadi X
        sessions.put(inv.challenger, g);
        sessions.put(me, g);
        challenger.setState(ClientHandler.State.IN_GAME);
        h.setState(ClientHandler.State.IN_GAME);

        challenger.send(Message.of(Command.START, "X", me));
        h.send(Message.of(Command.START, "O", inv.challenger));
        sendToPlayers(g, Message.of(Command.BOARD, g.boardString()));
        sendToPlayers(g, Message.of(Command.TURN, String.valueOf(g.currentTurn().toChar())));
        LOG.info("Game dimulai: " + inv.challenger + " (X) melawan " + me + " (O)");
        broadcastPlayers();
    }

    public synchronized void decline(ClientHandler h, String challengerName) throws ProtocolException {
        String me = h.getUsername();
        Invite inv = requireInviteFor(me, challengerName);
        cancelInvite(inv);
        h.setState(ClientHandler.State.LOBBY);
        ClientHandler challenger = online.get(inv.challenger);
        if (challenger != null) {
            challenger.setState(ClientHandler.State.LOBBY);
            challenger.send(Message.of(Command.INVITE_DECLINED, me));
        }
        broadcastPlayers();
    }

    private Invite requireInviteFor(String me, String challengerName) throws ProtocolException {
        Invite inv = invites.get(me);
        if (inv == null || !inv.target.equals(me) || !inv.challenger.equals(challengerName)) {
            throw new ProtocolException(ErrorCode.NOT_ALLOWED,
                    "Tidak ada tantangan dari " + challengerName);
        }
        return inv;
    }

    private void cancelInvite(Invite inv) {
        if (inv.timeout != null) {
            inv.timeout.cancel(false);
        }
        invites.remove(inv.challenger);
        invites.remove(inv.target);
    }

    /** Dipanggil timer setelah INVITE_TIMEOUT_MS. Kedua pihak diberi tahu. */
    private synchronized void expireInvite(Invite inv) {
        if (invites.get(inv.challenger) != inv) {
            return;   // sudah diterima, ditolak, atau dibatalkan
        }
        cancelInvite(inv);
        for (String name : new String[] {inv.challenger, inv.target}) {
            ClientHandler h = online.get(name);
            if (h != null) {
                h.setState(ClientHandler.State.LOBBY);
                h.send(Message.of(Command.INVITE_DECLINED, inv.other(name)));
            }
        }
        broadcastPlayers();
    }

    // ---------- permainan ----------

    public synchronized void move(ClientHandler h, int row, int col) throws ProtocolException {
        GameSession g = requireSession(h);
        String user = h.getUsername();

        MoveStatus status;
        try {
            status = g.move(user, row, col);
        } catch (IllegalMoveException e) {
            ErrorCode code = ErrorCode.fromCode(e.getCode());
            throw new ProtocolException(code != null ? code : ErrorCode.NOT_ALLOWED, e.getMessage());
        }

        sendToPlayers(g, Message.of(Command.BOARD, g.boardString()));
        switch (status) {
            case CONTINUE -> sendToPlayers(g,
                    Message.of(Command.TURN, String.valueOf(g.currentTurn().toChar())));
            case WIN -> {
                String loser = g.opponentOf(user);
                sendTo(user, result("WIN", "NORMAL"));
                sendTo(loser, result("LOSE", "NORMAL"));
                endGame(g, user, loser, false);
                broadcastPlayers();
            }
            case DRAW -> {
                sendToPlayers(g, result("DRAW", "NORMAL"));
                endGame(g, user, g.opponentOf(user), true);
                broadcastPlayers();
            }
        }
    }

    public synchronized void resign(ClientHandler h) throws ProtocolException {
        GameSession g = requireSession(h);
        String user = h.getUsername();
        try {
            g.resign(user);
        } catch (IllegalMoveException e) {
            ErrorCode code = ErrorCode.fromCode(e.getCode());
            throw new ProtocolException(code != null ? code : ErrorCode.NOT_ALLOWED, e.getMessage());
        }
        String winner = g.opponentOf(user);
        sendTo(user, result("LOSE", "RESIGN"));
        sendTo(winner, result("WIN", "RESIGN"));
        endGame(g, winner, user, false);
        broadcastPlayers();
    }

    /** Menghapus sesi, mengembalikan pemain ke lobby, dan mencatat skor. */
    private void endGame(GameSession g, String winner, String loser, boolean draw) {
        for (String name : new String[] {g.getPlayerX(), g.getPlayerO()}) {
            sessions.remove(name);
            ClientHandler h = online.get(name);
            if (h != null) {
                h.setState(ClientHandler.State.LOBBY);
            }
        }
        try {
            store.recordResult(winner, loser, draw);
        } catch (DataAccessException e) {
            LOG.log(Level.SEVERE, "Gagal mencatat skor " + winner + " vs " + loser, e);
        }
        LOG.info(draw ? "Game seri: " + winner + " dan " + loser
                      : "Game selesai, pemenang " + winner + ", kalah " + loser);
    }

    // ---------- helper ----------

    private GameSession requireSession(ClientHandler h) throws ProtocolException {
        GameSession g = h.getUsername() == null ? null : sessions.get(h.getUsername());
        if (g == null) {
            throw error(ErrorCode.NOT_IN_ROOM);
        }
        return g;
    }

    private void sendTo(String username, Message m) {
        ClientHandler h = online.get(username);
        if (h != null) {
            h.send(m);
        }
    }

    private void sendToPlayers(GameSession g, Message m) {
        sendTo(g.getPlayerX(), m);
        sendTo(g.getPlayerO(), m);
    }

    private static Message result(String outcome, String reason) {
        return Message.of(Command.RESULT, outcome, reason);
    }

    private static ProtocolException error(ErrorCode code) {
        return new ProtocolException(code, code.defaultMessage());
    }
}
