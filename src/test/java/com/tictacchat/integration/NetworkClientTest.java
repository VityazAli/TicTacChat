package com.tictacchat.integration;

import static org.junit.jupiter.api.Assertions.*;

import com.tictacchat.client.NetworkClient;
import com.tictacchat.protocol.Command;
import com.tictacchat.protocol.Message;
import com.tictacchat.protocol.ProtocolException;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Ditulis dari sudut pandang GUI sebagai pemakai NetworkClient, dengan server palsu. */
class NetworkClientTest {

    /** Server palsu: menerima satu koneksi, lalu menjalankan perilaku yang diberikan. */
    private interface Behavior {
        void run(Socket s) throws Exception;
    }

    private static void fakeServer(ServerSocket ss, Behavior behavior) {
        Thread t = new Thread(() -> {
            try (Socket s = ss.accept()) {
                behavior.run(s);
            } catch (Exception ignored) {
                // server palsu berhenti
            }
        });
        t.setDaemon(true);
        t.start();
    }

    @Test
    void connectToClosedPortFailsWithIOException() throws Exception {
        int port;
        try (ServerSocket ss = new ServerSocket(0)) {
            port = ss.getLocalPort();
        }
        NetworkClient c = new NetworkClient();
        assertThrows(IOException.class, () -> c.connect("localhost", port));
        assertFalse(c.isConnected());
    }

    @Test
    void silentServerIsDetectedByTimeout() throws Exception {
        try (ServerSocket ss = new ServerSocket(0)) {
            fakeServer(ss, s -> Thread.sleep(5_000));   // menerima tapi tidak pernah menjawab
            RecordingListener l = new RecordingListener();
            NetworkClient c = new NetworkClient(100, 500);
            c.setListener(l);
            c.connect("localhost", ss.getLocalPort());

            assertTrue(l.awaitLost(3_000));
            assertTrue(l.lostReason().contains("tidak merespons"), l.lostReason());
            assertFalse(c.isConnected());
        }
    }

    @Test
    void serverClosingConnectionIsDetected() throws Exception {
        try (ServerSocket ss = new ServerSocket(0)) {
            fakeServer(ss, s -> { /* langsung ditutup */ });
            RecordingListener l = new RecordingListener();
            NetworkClient c = new NetworkClient(100, 2_000);
            c.setListener(l);
            c.connect("localhost", ss.getLocalPort());

            assertTrue(l.awaitLost(3_000));
        }
    }

    @Test
    void deliberateDisconnectDoesNotReportLoss() throws Exception {
        try (ServerSocket ss = new ServerSocket(0)) {
            fakeServer(ss, s -> Thread.sleep(2_000));
            RecordingListener l = new RecordingListener();
            NetworkClient c = new NetworkClient(100, 2_000);
            c.setListener(l);
            c.connect("localhost", ss.getLocalPort());

            c.disconnect();
            assertFalse(l.awaitLost(500));
            assertFalse(c.isConnected());
        }
    }

    @Test
    void sendsPingAutomatically() throws Exception {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        try (ServerSocket ss = new ServerSocket(0)) {
            fakeServer(ss, s -> {
                BufferedReader in = new BufferedReader(
                        new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                received.add(in.readLine());
                Thread.sleep(500);
            });
            NetworkClient c = new NetworkClient(100, 5_000);
            c.connect("localhost", ss.getLocalPort());
            try {
                assertEquals("PING", received.poll(2, TimeUnit.SECONDS));
            } finally {
                c.disconnect();
            }
        }
    }

    @Test
    void sendWhenNotConnectedFails() {
        NetworkClient c = new NetworkClient();
        assertThrows(IOException.class, () -> c.send(Message.of(Command.PING)));
    }

    @Test
    void sendRejectsInvalidMessage() throws Exception {
        try (ServerSocket ss = new ServerSocket(0)) {
            fakeServer(ss, s -> Thread.sleep(1_000));
            NetworkClient c = new NetworkClient(1_000, 5_000);
            c.connect("localhost", ss.getLocalPort());
            try {
                assertThrows(ProtocolException.class,
                        () -> c.send(Message.of(Command.LOGIN, "an di", "rahasia")));
            } finally {
                c.disconnect();
            }
        }
    }
}
