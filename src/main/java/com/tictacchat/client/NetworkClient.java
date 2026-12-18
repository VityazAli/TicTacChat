package com.tictacchat.client;

import com.tictacchat.protocol.Command;
import com.tictacchat.protocol.LineReader;
import com.tictacchat.protocol.Message;
import com.tictacchat.protocol.Protocol;
import com.tictacchat.protocol.ProtocolException;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Sisi client dari koneksi socket. Mengurus koneksi, pengiriman pesan,
 * thread pembaca, PING otomatis, dan deteksi server mati.
 * GUI tidak pernah menyentuh socket langsung.
 */
public class NetworkClient {

    private static final Logger LOG = Logger.getLogger(NetworkClient.class.getName());
    private static final int CONNECT_TIMEOUT_MS = 5_000;

    private final int pingIntervalMs;
    private final int timeoutMs;
    private final Object writeLock = new Object();
    private final AtomicBoolean active = new AtomicBoolean(false);

    private volatile MessageListener listener;
    private volatile Socket socket;
    private volatile Writer out;
    private volatile ScheduledExecutorService pinger;

    public NetworkClient() {
        this(Protocol.PING_INTERVAL_MS, Protocol.CLIENT_TIMEOUT_MS);
    }

    /** Konstruktor dengan waktu kustom, dipakai test supaya tidak menunggu 10 detik. */
    public NetworkClient(int pingIntervalMs, int timeoutMs) {
        this.pingIntervalMs = pingIntervalMs;
        this.timeoutMs = timeoutMs;
    }

    public void setListener(MessageListener listener) {
        this.listener = listener;
    }

    public boolean isConnected() {
        return active.get();
    }

    /** Gagal dengan IOException (misalnya ConnectException) jika server tidak bisa dihubungi. */
    public synchronized void connect(String host, int port) throws IOException {
        if (active.get()) {
            throw new IllegalStateException("Sudah terhubung");
        }
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
            s.setSoTimeout(timeoutMs);
            s.setTcpNoDelay(true);
        } catch (IOException e) {
            s.close();
            throw e;
        }
        socket = s;
        out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
        LineReader reader = new LineReader(
                new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        active.set(true);

        ScheduledExecutorService ping = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "client-ping");
            t.setDaemon(true);
            return t;
        });
        pinger = ping;
        ping.scheduleAtFixedRate(this::sendPing, pingIntervalMs, pingIntervalMs, TimeUnit.MILLISECONDS);

        Thread t = new Thread(() -> readLoop(reader), "client-reader");
        t.setDaemon(true);
        t.start();
    }

    /** Mengirim satu pesan. ProtocolException jika pesan tidak sah (misalnya username berspasi). */
    public void send(Message message) throws IOException, ProtocolException {
        String line = Protocol.formatToServer(message);
        Writer w = out;
        if (!active.get() || w == null) {
            throw new IOException("Tidak terhubung ke server");
        }
        try {
            synchronized (writeLock) {
                w.write(line);
                w.write('\n');
                w.flush();
            }
        } catch (IOException e) {
            fail("Gagal menulis ke server: " + e.getMessage());
            throw e;
        }
    }

    /** Menutup koneksi atas kemauan pengguna. Tidak memicu onServerLost. */
    public void disconnect() {
        if (active.compareAndSet(true, false)) {
            cleanup();
        }
    }

    // ---------- internal ----------

    private void readLoop(LineReader reader) {
        String reason;
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                Message m;
                try {
                    m = Protocol.parseFromServer(line);
                } catch (ProtocolException e) {
                    LOG.warning("Pesan server tidak valid diabaikan: " + e.getMessage());
                    continue;
                }
                if (m.command() == Command.PONG) {
                    continue;   // cukup untuk me-reset timeout baca
                }
                deliver(m);
                if (m.command() == Command.SHUTDOWN) {
                    fail("Server dimatikan");
                    return;
                }
            }
            reason = "Server menutup koneksi";
        } catch (SocketTimeoutException e) {
            reason = "Server tidak merespons";
        } catch (IOException e) {
            reason = "Koneksi terputus: " + e.getMessage();
        }
        fail(reason);
    }

    private void sendPing() {
        try {
            send(Message.of(Command.PING));
        } catch (IOException | ProtocolException e) {
            fail("Gagal mengirim PING: " + e.getMessage());
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "PING error", e);
        }
    }

    /** Hanya pemanggil pertama yang menang, jadi onServerLost terjadi satu kali. */
    private void fail(String reason) {
        if (active.compareAndSet(true, false)) {
            cleanup();
            MessageListener l = listener;
            if (l != null) {
                try {
                    l.onServerLost(reason);
                } catch (RuntimeException e) {
                    LOG.log(Level.WARNING, "Listener error pada onServerLost", e);
                }
            }
        }
    }

    private void deliver(Message m) {
        MessageListener l = listener;
        if (l != null) {
            try {
                l.onMessage(m);
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "Listener error pada onMessage", e);
            }
        }
    }

    private void cleanup() {
        ScheduledExecutorService p = pinger;
        if (p != null) {
            p.shutdownNow();
        }
        Socket s = socket;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
                // sudah tertutup
            }
        }
    }
}
