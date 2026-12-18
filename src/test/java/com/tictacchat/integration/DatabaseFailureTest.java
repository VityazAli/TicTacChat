package com.tictacchat.integration;

import static org.junit.jupiter.api.Assertions.*;

import com.tictacchat.client.NetworkClient;
import com.tictacchat.db.DataAccessException;
import com.tictacchat.db.InMemoryUserStore;
import com.tictacchat.db.UserStore;
import com.tictacchat.protocol.Command;
import com.tictacchat.protocol.Message;
import com.tictacchat.server.GameServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

class DatabaseFailureTest {

    private GameServer server;
    private final List<NetworkClient> clients = Collections.synchronizedList(new ArrayList<>());

    @AfterEach
    void cleanUp() {
        clients.forEach(NetworkClient::disconnect);
        if (server != null) {
            server.stop();
        }
    }

    private void startWith(UserStore store) throws IOException {
        server = new GameServer(0, store);
        server.start();
    }

    private NetworkClient connect(RecordingListener listener) throws IOException {
        NetworkClient c = new NetworkClient();
        c.setListener(listener);
        c.connect("localhost", server.getPort());
        clients.add(c);
        return c;
    }

    private NetworkClient login(String name, RecordingListener events) throws Exception {
        NetworkClient c = connect(events);
        c.send(Message.of(Command.REGISTER, name, "rahasia"));
        events.awaitOk(Command.REGISTER);
        c.send(Message.of(Command.LOGIN, name, "rahasia"));
        events.awaitOk(Command.LOGIN);
        return c;
    }

    @Test
    void databaseDownDuringLoginGivesError500AndConnectionSurvives() throws Exception {
        startWith(new InMemoryUserStore() {
            @Override
            public boolean authenticate(String username, String password) {
                throw new DataAccessException("simulasi database mati", null);
            }
        });
        RecordingListener events = new RecordingListener();
        NetworkClient c = connect(events);

        c.send(Message.of(Command.LOGIN, "andi", "rahasia"));
        assertEquals("500", events.await(Command.ERR).arg(0));

        c.send(Message.of(Command.LOGIN, "andi", "rahasia"));   // server masih hidup dan menjawab
        assertEquals("500", events.await(Command.ERR).arg(0));
    }

    @Test
    void failureWhileSavingScoreDoesNotBreakTheGame() throws Exception {
        startWith(new InMemoryUserStore() {
            @Override
            public void recordResult(String winner, String loser, boolean draw) {
                throw new DataAccessException("simulasi database penuh", null);
            }
        });
        RecordingListener andiEvents = new RecordingListener();
        RecordingListener budiEvents = new RecordingListener();
        NetworkClient andi = login("andi", andiEvents);
        NetworkClient budi = login("budi", budiEvents);

        andi.send(Message.of(Command.CHALLENGE, "budi"));
        budiEvents.await(Command.INVITE);
        budi.send(Message.of(Command.ACCEPT, "andi"));
        andiEvents.await(Command.START);
        budiEvents.await(Command.START);

        andi.send(Message.of(Command.RESIGN));
        assertEquals("LOSE", andiEvents.await(Command.RESULT).arg(0));
        assertEquals("WIN", budiEvents.await(Command.RESULT).arg(0));

        // keduanya kembali ke lobby, jadi bisa bermain lagi
        andi.send(Message.of(Command.CHALLENGE, "budi"));
        budiEvents.await(Command.INVITE);
    }
}
