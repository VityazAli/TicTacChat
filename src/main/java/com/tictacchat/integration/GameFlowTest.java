package com.tictacchat.integration;

import static org.junit.jupiter.api.Assertions.*;

import com.tictacchat.client.NetworkClient;
import com.tictacchat.db.InMemoryUserStore;
import com.tictacchat.protocol.Command;
import com.tictacchat.protocol.Message;
import com.tictacchat.server.GameServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Menguji server dan client bersama-sama lewat socket sungguhan. */
class GameFlowTest {

    private GameServer server;
    private final List<NetworkClient> clients = Collections.synchronizedList(new ArrayList<>());

    private record Player(String name, NetworkClient net, RecordingListener events) {
        void send(Command command, String... args) throws Exception {
            net.send(Message.of(command, args));
        }
    }

    @BeforeEach
    void startServer() throws IOException {
        server = new GameServer(0, new InMemoryUserStore());
        server.start();
    }

    @AfterEach
    void cleanUp() {
        for (NetworkClient c : clients) {
            c.disconnect();
        }
        server.stop();
    }

    private NetworkClient connect(RecordingListener listener) throws IOException {
        NetworkClient c = new NetworkClient();
        c.setListener(listener);
        c.connect("localhost", server.getPort());
        clients.add(c);
        return c;
    }

    private Player join(String name) throws Exception {
        RecordingListener events = new RecordingListener();
        NetworkClient net = connect(events);
        Player p = new Player(name, net, events);
        p.send(Command.REGISTER, name, "rahasia");
        events.awaitOk(Command.REGISTER);
        p.send(Command.LOGIN, name, "rahasia");
        events.awaitOk(Command.LOGIN);
        return p;
    }

    /** x menantang o, o menerima, lalu keduanya menerima START. */
    private void startGame(Player x, Player o) throws Exception {
        x.send(Command.CHALLENGE, o.name());
        o.events().await(Command.INVITE);
        o.send(Command.ACCEPT, x.name());
        x.events().await(Command.START);
        o.events().await(Command.START);
    }

    /** Menunggu giliran simbol ini, baru melangkah. Menghindari balapan antar thread test. */
    private void play(Player p, String symbol, int row, int col) throws Exception {
        p.events().await(m -> m.command() == Command.TURN && m.arg(0).equals(symbol));
        p.send(Command.MOVE, String.valueOf(row), String.valueOf(col));
    }

    @Test
    void playerXWinsAndLeaderboardIsUpdated() throws Exception {
        Player andi = join("andi");
        Player budi = join("budi");
        startGame(andi, budi);

        play(andi, "X", 0, 0);
        play(budi, "O", 1, 0);
        play(andi, "X", 0, 1);
        play(budi, "O", 1, 1);
        play(andi, "X", 0, 2);

        Message won = andi.events().await(Command.RESULT);
        assertEquals("WIN", won.arg(0));
        assertEquals("NORMAL", won.arg(1));
        assertEquals("LOSE", budi.events().await(Command.RESULT).arg(0));

        andi.send(Command.LEADERBOARD);
        Message lb = andi.events().await(Command.LEADERBOARD);
        assertTrue(lb.arg(0).contains("andi:1:0:0"), lb.arg(0));
        assertTrue(lb.arg(0).contains("budi:0:1:0"), lb.arg(0));
    }

    @Test
    void movingOutOfTurnGetsError303() throws Exception {
        Player andi = join("andi");
        Player budi = join("budi");
        startGame(andi, budi);

        budi.send(Command.MOVE, "0", "0");
        assertEquals("303", budi.events().await(Command.ERR).arg(0));
    }

    @Test
    void occupiedCellGetsError304() throws Exception {
        Player andi = join("andi");
        Player budi = join("budi");
        startGame(andi, budi);

        play(andi, "X", 1, 1);
        play(budi, "O", 1, 1);
        assertEquals("304", budi.events().await(Command.ERR).arg(0));
    }

    @Test
    void resignGivesWinToOpponent() throws Exception {
        Player andi = join("andi");
        Player budi = join("budi");
        startGame(andi, budi);

        andi.send(Command.RESIGN);
        assertEquals("LOSE", andi.events().await(Command.RESULT).arg(0));
        Message r = budi.events().await(Command.RESULT);
        assertEquals("WIN", r.arg(0));
        assertEquals("RESIGN", r.arg(1));
    }

    @Test
    void serverKnowsWhenClientDiesAndTellsOpponent() throws Exception {
        Player andi = join("andi");
        Player budi = join("budi");
        startGame(andi, budi);

        budi.net().disconnect();   // client mati tiba-tiba di tengah game

        andi.events().await(Command.OPPONENT_LEFT);
        Message r = andi.events().await(Command.RESULT);
        assertEquals("WIN", r.arg(0));
        assertEquals("DISCONNECT", r.arg(1));
    }

    @Test
    void clientKnowsWhenServerStops() throws Exception {
        Player andi = join("andi");
        server.stop();
        assertTrue(andi.events().awaitLost(3_000));
        assertFalse(andi.net().isConnected());
    }

    @Test
    void secondLoginWithSameAccountGetsError203() throws Exception {
        join("andi");
        RecordingListener second = new RecordingListener();
        NetworkClient c = connect(second);
        c.send(Message.of(Command.LOGIN, "andi", "rahasia"));
        assertEquals("203", second.await(Command.ERR).arg(0));
    }

    @Test
    void wrongPasswordGetsError201() throws Exception {
        join("andi");
        RecordingListener second = new RecordingListener();
        NetworkClient c = connect(second);
        c.send(Message.of(Command.LOGIN, "andi", "salahsalah"));
        assertEquals("201", second.await(Command.ERR).arg(0));
    }

    @Test
    void duplicateRegistrationGetsError202() throws Exception {
        join("andi");
        RecordingListener second = new RecordingListener();
        NetworkClient c = connect(second);
        c.send(Message.of(Command.REGISTER, "andi", "lainnya"));
        assertEquals("202", second.await(Command.ERR).arg(0));
    }

    @Test
    void commandBeforeLoginGetsError102() throws Exception {
        RecordingListener l = new RecordingListener();
        NetworkClient c = connect(l);
        c.send(Message.of(Command.CHALLENGE, "budi"));
        assertEquals("102", l.await(Command.ERR).arg(0));
    }

    @Test
    void challengingOfflinePlayerGetsError301() throws Exception {
        Player andi = join("andi");
        andi.send(Command.CHALLENGE, "hantu");
        assertEquals("301", andi.events().await(Command.ERR).arg(0));
    }

    @Test
    void declinedChallengeReturnsBothToLobby() throws Exception {
        Player andi = join("andi");
        Player budi = join("budi");
        andi.send(Command.CHALLENGE, "budi");
        budi.events().await(Command.INVITE);
        budi.send(Command.DECLINE, "andi");
        assertEquals("budi", andi.events().await(Command.INVITE_DECLINED).arg(0));

        // setelah ditolak, penantang bisa menantang lagi
        andi.send(Command.CHALLENGE, "budi");
        budi.events().await(Command.INVITE);
    }

    @Test
    void garbageLineDoesNotKillTheConnection() throws Exception {
        try (Socket s = new Socket("localhost", server.getPort())) {
            s.setSoTimeout(3_000);
            BufferedReader in = new BufferedReader(
                    new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            OutputStream out = s.getOutputStream();
            out.write("blah blah\nPING\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            assertTrue(in.readLine().startsWith("ERR 101"));
            assertEquals("PONG", in.readLine());
        }
    }

    @Test
    void thirtyClientsLoginAtTheSameTime() throws Exception {
        int n = 30;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        List<Future<Player>> futures = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String name = "pemain" + i;
            futures.add(pool.submit(() -> join(name)));
        }
        Player any = null;
        for (Future<Player> f : futures) {
            any = f.get(10, TimeUnit.SECONDS);
            assertNotNull(any);
        }
        pool.shutdown();

        any.send(Command.LIST);
        Message list = any.events().await(
                m -> m.command() == Command.PLAYERS && m.arg(0).split(",").length == n);
        assertEquals(n, list.arg(0).split(",").length);
    }
}
