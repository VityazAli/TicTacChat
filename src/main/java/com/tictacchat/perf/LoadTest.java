package com.tictacchat.perf;

import com.tictacchat.client.MessageListener;
import com.tictacchat.client.NetworkClient;
import com.tictacchat.db.Database;
import com.tictacchat.db.InMemoryUserStore;
import com.tictacchat.db.UserDao;
import com.tictacchat.protocol.Message;
import com.tictacchat.server.GameServer;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Pengukuran performa TicTacChat.
 *
 * Tanpa argumen: menyalakan server sendiri (SQLite sementara) di JVM yang sama.
 * Dengan argumen "host port [ukuran]": mengukur server yang sudah berjalan,
 * misalnya di komputer lain. Contoh ukuran: 10,25,50
 */
public class LoadTest {

    private static final String PASSWORD = "rahasia";
    private static final long WAIT_MS = 10_000;
    private static final int PINGS_PER_CLIENT = 30;
    private static final int CHAT_ROUNDS = 15;
    private static final int ABRUPT_REPEATS = 10;
    private static final int[][] X_MOVES = {{0, 0}, {0, 1}, {0, 2}};   // X menang di langkah ketiga
    private static final int[][] O_MOVES = {{1, 0}, {1, 1}};

    private static final StringBuilder REPORT = new StringBuilder();
    private static final String RUN_ID = String.valueOf(System.currentTimeMillis() % 100_000);

    private static String host;
    private static int port;
    private static boolean embedded;

    private record Line(String text, long nanos) { }

    private record LoginResult(String name, RawClient client, long nanos) { }

    // ------------------------------------------------------------------
    // main
    // ------------------------------------------------------------------

    public static void main(String[] args) throws Exception {
        Logger.getLogger("").setLevel(Level.WARNING);

        int[] sizes = {10, 25, 50};
        if (args.length >= 3) {
            String[] parts = args[2].split(",");
            sizes = new int[parts.length];
            for (int i = 0; i < parts.length; i++) {
                sizes[i] = Integer.parseInt(parts[i].trim());
            }
        }

        GameServer server = null;
        Path dbFile = null;
        if (args.length >= 2) {
            host = args[0];
            port = Integer.parseInt(args[1]);
            embedded = false;
        } else {
            dbFile = Files.createTempFile("tictacchat-perf", ".db");
            server = new GameServer(0, new UserDao(new Database(dbFile.toString())));
            server.start();
            host = "localhost";
            port = server.getPort();
            embedded = true;
        }

        try {
            printEnvironment();
            out("\n## Pengukuran beban\n");
            for (int n : sizes) {
                runScale(n);
            }
            out("\n## Pengukuran deteksi kegagalan\n");
            runFailureTests();
        } finally {
            if (server != null) {
                server.stop();
            }
            if (dbFile != null) {
                Files.deleteIfExists(dbFile);
                Files.deleteIfExists(Path.of(dbFile + "-wal"));
                Files.deleteIfExists(Path.of(dbFile + "-shm"));
            }
        }

        Path report = Path.of("perf-results.md");
        Files.writeString(report, REPORT.toString());
        System.out.println("\nLaporan tersimpan di " + report.toAbsolutePath());
        System.exit(0);
    }

    private static void printEnvironment() {
        out("# Hasil pengukuran performa TicTacChat\n");
        out("- Tanggal: " + java.time.LocalDateTime.now().withNano(0));
        out("- Java: " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")");
        out("- OS: " + System.getProperty("os.name") + " " + System.getProperty("os.version")
                + " (" + System.getProperty("os.arch") + ")");
        out("- CPU: " + Runtime.getRuntime().availableProcessors() + " core logis");
        out("- Memori maksimum JVM: " + Runtime.getRuntime().maxMemory() / (1024 * 1024) + " MB");
        out("- Mode: " + (embedded
                ? "server tertanam dengan SQLite, satu JVM dengan semua client"
                : "server jarak jauh " + host + ":" + port));
    }

    // ------------------------------------------------------------------
    // beban: n client bersamaan
    // ------------------------------------------------------------------

    private static void runScale(int n) throws Exception {
        out("\n### " + n + " client bersamaan\n");
        ExecutorService pool = Executors.newFixedThreadPool(n);
        List<LoginResult> clients = new ArrayList<>();
        try {
            // 1. register dan login serentak
            List<Future<LoginResult>> logins = new ArrayList<>();
            long start = System.nanoTime();
            for (int i = 0; i < n; i++) {
                String name = uname("s" + n + "c", i);
                logins.add(pool.submit(() -> connectAndLogin(name)));
            }
            List<Long> loginTimes = new ArrayList<>();
            int loginFailed = 0;
            for (Future<LoginResult> f : logins) {
                try {
                    LoginResult r = f.get(30, TimeUnit.SECONDS);
                    clients.add(r);
                    loginTimes.add(r.nanos());
                } catch (Exception e) {
                    loginFailed++;
                }
            }
            double loginTotalSec = (System.nanoTime() - start) / 1e9;
            Thread.sleep(500);   // beri waktu siaran PLAYERS habis dibaca
            clients.forEach(c -> c.client().clear());

            // 2. PING ke PONG, semua client sekaligus
            List<Future<List<Long>>> pingFutures = new ArrayList<>();
            for (LoginResult c : clients) {
                pingFutures.add(pool.submit(() -> pingSeries(c.client())));
            }
            List<Long> pings = new ArrayList<>();
            for (Future<List<Long>> f : pingFutures) {
                pings.addAll(f.get(60, TimeUnit.SECONDS));
            }
            int pingExpected = clients.size() * PINGS_PER_CLIENT;

            // 3. chat lobby: satu pengirim, semua lainnya menerima
            List<Long> chatEach = new ArrayList<>();
            List<Long> chatRound = new ArrayList<>();
            int chatLost = 0;
            int chatExpected = 0;
            if (clients.size() >= 2) {
                LoginResult sender = clients.get(0);
                for (int r = 0; r < CHAT_ROUNDS; r++) {
                    String marker = "m" + r;
                    String prefix = "CHAT_ALL " + sender.name() + " " + marker;
                    List<Future<Line>> receivers = new ArrayList<>();
                    for (int i = 1; i < clients.size(); i++) {
                        RawClient rc = clients.get(i).client();
                        receivers.add(pool.submit(() -> rc.await(prefix, WAIT_MS)));
                    }
                    long t0 = System.nanoTime();
                    sender.client().send("CHAT_ALL " + marker);
                    long worst = -1;
                    for (Future<Line> f : receivers) {
                        chatExpected++;
                        Line l = f.get(WAIT_MS + 5_000, TimeUnit.MILLISECONDS);
                        if (l == null) {
                            chatLost++;
                        } else {
                            long d = l.nanos() - t0;
                            chatEach.add(d);
                            worst = Math.max(worst, d);
                        }
                    }
                    if (worst >= 0) {
                        chatRound.add(worst);
                    }
                    Thread.sleep(50);
                }
            }

            // 4. game serentak: pemain 2k menantang 2k+1
            int pairs = clients.size() / 2;
            List<Long> gameTimes = new ArrayList<>();
            int gamesOk = 0;
            if (pairs > 0) {
                clients.forEach(c -> c.client().clear());
                List<Future<Long>> xs = new ArrayList<>();
                List<Future<Boolean>> os = new ArrayList<>();
                for (int p = 0; p < pairs; p++) {
                    LoginResult x = clients.get(2 * p);
                    LoginResult o = clients.get(2 * p + 1);
                    xs.add(pool.submit(() -> playAsX(x, o.name())));
                    os.add(pool.submit(() -> playAsO(o, x.name())));
                }
                for (int p = 0; p < pairs; p++) {
                    long d = xs.get(p).get(60, TimeUnit.SECONDS);
                    boolean oOk = os.get(p).get(60, TimeUnit.SECONDS);
                    if (d >= 0 && oOk) {
                        gamesOk++;
                        gameTimes.add(d);
                    }
                }
            }

            out("- Login berhasil: " + clients.size() + " dari " + n + " (gagal: " + loginFailed + ")");
            out(String.format(Locale.ROOT, "- Waktu sampai semua client masuk lobby: %.2f detik", loginTotalSec));
            out("- PING tanpa jawaban: " + (pingExpected - pings.size()) + " dari " + pingExpected);
            out("- Pesan chat yang tidak sampai: " + chatLost + " dari " + chatExpected);
            out("- Game selesai: " + gamesOk + " dari " + pairs + " game serentak\n");
            tableHeader();
            statsRow("Register + login per client", loginTimes);
            statsRow("PING ke PONG", pings);
            statsRow("Chat lobby, per penerima", chatEach);
            statsRow("Chat lobby, sampai ke semua penerima", chatRound);
            statsRow("Satu game penuh (5 langkah)", gameTimes);
        } finally {
            for (LoginResult c : clients) {
                c.client().close();
            }
            pool.shutdownNow();
        }
    }

    private static List<Long> pingSeries(RawClient c) throws Exception {
        List<Long> result = new ArrayList<>();
        for (int i = 0; i < PINGS_PER_CLIENT; i++) {
            long t0 = System.nanoTime();
            c.send("PING");
            Line l = c.await("PONG", 5_000);
            if (l != null) {
                result.add(l.nanos() - t0);
            }
        }
        return result;
    }

    private static long playAsX(LoginResult x, String opponent) throws Exception {
        long t0 = System.nanoTime();
        x.client().send("CHALLENGE " + opponent);
        boolean ok = playScripted(x.client(), "X", X_MOVES);
        return ok ? System.nanoTime() - t0 : -1;
    }

    private static boolean playAsO(LoginResult o, String challenger) throws Exception {
        if (o.client().await("INVITE ", WAIT_MS) == null) {
            return false;
        }
        o.client().send("ACCEPT " + challenger);
        return playScripted(o.client(), "O", O_MOVES);
    }

    /** Melangkah setiap kali server memberi giliran, sampai RESULT diterima. */
    private static boolean playScripted(RawClient me, String symbol, int[][] moves) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        int idx = 0;
        while (true) {
            long left = deadline - System.nanoTime();
            if (left <= 0) {
                return false;
            }
            Line l = me.poll(left);
            if (l == null) {
                return false;
            }
            if (l.text().startsWith("TURN " + symbol) && idx < moves.length) {
                me.send("MOVE " + moves[idx][0] + " " + moves[idx][1]);
                idx++;
            } else if (l.text().startsWith("RESULT ")) {
                return true;
            } else if (l.text().startsWith("ERR ")) {
                return false;
            }
        }
    }

    // ------------------------------------------------------------------
    // deteksi kegagalan, dengan nilai timeout asli
    // ------------------------------------------------------------------

    private static void runFailureTests() throws Exception {
        out("| Skenario | Terukur | Target |");
        out("|---|---|---|");

        // A1. server berhenti terencana (menyiarkan SHUTDOWN)
        if (embedded) {
            GameServer s = new GameServer(0, new InMemoryUserStore());
            s.start();
            LostProbe probe = new LostProbe();
            NetworkClient c = new NetworkClient();
            c.setListener(probe);
            c.connect("localhost", s.getPort());
            Thread.sleep(300);
            long t0 = System.nanoTime();
            s.stop();
            boolean ok = probe.lost.await(15, TimeUnit.SECONDS);
            out("| Server berhenti terencana (SHUTDOWN) | "
                    + (ok ? String.format(Locale.ROOT, "%.0f ms", ms(probe.lostAt - t0)) : "tidak terdeteksi")
                    + " | segera |");
            c.disconnect();
        }

        // A2. server membeku: menerima koneksi tetapi tidak pernah menjawab
        try (ServerSocket fake = new ServerSocket(0)) {
            Thread holder = new Thread(() -> {
                try (Socket ignored = fake.accept()) {
                    Thread.sleep(60_000);
                } catch (Exception e) {
                    // selesai
                }
            }, "fake-server");
            holder.setDaemon(true);
            holder.start();
            LostProbe probe = new LostProbe();
            NetworkClient c = new NetworkClient();
            c.setListener(probe);
            c.connect("localhost", fake.getLocalPort());
            long t0 = System.nanoTime();
            boolean ok = probe.lost.await(30, TimeUnit.SECONDS);
            out("| Server membeku (tanpa respons) | "
                    + (ok ? String.format(Locale.ROOT, "%.2f detik", (probe.lostAt - t0) / 1e9) : "tidak terdeteksi")
                    + " | maksimal 10 detik |");
            c.disconnect();
        }

        // B1. client mati mendadak (soket ditutup) saat bermain
        List<Long> abrupt = new ArrayList<>();
        for (int i = 0; i < ABRUPT_REPEATS; i++) {
            LoginResult x = connectAndLogin(uname("fx", i));
            LoginResult o = connectAndLogin(uname("fo", i));
            try {
                startGame(x, o);
                long t0 = System.nanoTime();
                o.client().close();
                Line l = x.client().await("OPPONENT_LEFT", WAIT_MS);
                if (l != null) {
                    abrupt.add(l.nanos() - t0);
                }
            } finally {
                x.client().close();
                o.client().close();
            }
        }
        if (abrupt.isEmpty()) {
            out("| Client mati mendadak saat bermain | tidak terdeteksi | segera |");
        } else {
            double avg = abrupt.stream().mapToLong(Long::longValue).average().orElse(0);
            long max = Collections.max(abrupt);
            out(String.format(Locale.ROOT,
                    "| Client mati mendadak saat bermain (%d percobaan) | rata-rata %.1f ms, maks %.1f ms | segera |",
                    abrupt.size(), ms(avg), ms(max)));
        }

        // B2. client diam: soket terbuka tetapi tidak mengirim apa pun
        LoginResult x = connectAndLogin(uname("gx", 0));
        LoginResult o = connectAndLogin(uname("go", 0));
        ScheduledExecutorService keepAlive = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "keepalive");
            t.setDaemon(true);
            return t;
        });
        try {
            startGame(x, o);
            keepAlive.scheduleAtFixedRate(() -> {
                try {
                    x.client().send("PING");   // x tetap hidup, hanya o yang diam
                } catch (IOException ignored) {
                    // abaikan
                }
            }, 5, 5, TimeUnit.SECONDS);
            long t0 = o.client().lastSend();   // data terakhir dari o
            Line l = x.client().await("OPPONENT_LEFT", 40_000);
            out("| Client diam tanpa data | "
                    + (l != null ? String.format(Locale.ROOT, "%.2f detik", (l.nanos() - t0) / 1e9) : "tidak terdeteksi")
                    + " | maksimal 15 detik |");
        } finally {
            keepAlive.shutdownNow();
            x.client().close();
            o.client().close();
        }
    }

    private static void startGame(LoginResult x, LoginResult o) throws Exception {
        x.client().send("CHALLENGE " + o.name());
        require(o.client().await("INVITE ", WAIT_MS), "INVITE");
        o.client().send("ACCEPT " + x.name());
        require(x.client().await("START ", WAIT_MS), "START untuk penantang");
        require(o.client().await("START ", WAIT_MS), "START untuk penerima");
    }

    private static final class LostProbe implements MessageListener {
        final CountDownLatch lost = new CountDownLatch(1);
        volatile long lostAt;

        @Override
        public void onMessage(Message message) {
            // tidak dipakai
        }

        @Override
        public void onServerLost(String reason) {
            lostAt = System.nanoTime();
            lost.countDown();
        }
    }

    // ------------------------------------------------------------------
    // bantuan
    // ------------------------------------------------------------------

    private static LoginResult connectAndLogin(String name) throws Exception {
        long t0 = System.nanoTime();
        RawClient c = new RawClient(host, port);
        try {
            c.send("REGISTER " + name + " " + PASSWORD);
            require(c.await("OK REGISTER", WAIT_MS), "REGISTER " + name);
            c.send("LOGIN " + name + " " + PASSWORD);
            require(c.await("OK LOGIN", WAIT_MS), "LOGIN " + name);
        } catch (Exception e) {
            c.close();
            throw e;
        }
        return new LoginResult(name, c, System.nanoTime() - t0);
    }

    private static void require(Object value, String what) throws IOException {
        if (value == null) {
            throw new IOException("Tidak ada jawaban untuk " + what);
        }
    }

    private static String uname(String tag, int i) {
        return "p" + RUN_ID + tag + i;
    }

    private static void out(String s) {
        System.out.println(s);
        REPORT.append(s).append('\n');
    }

    private static void tableHeader() {
        out("| Pengukuran | Sampel | Min (ms) | Rata-rata (ms) | Median (ms) | P95 (ms) | P99 (ms) | Maks (ms) |");
        out("|---|---|---|---|---|---|---|---|");
    }

    private static void statsRow(String label, List<Long> nanos) {
        if (nanos.isEmpty()) {
            out("| " + label + " | 0 | - | - | - | - | - | - |");
            return;
        }
        List<Long> s = new ArrayList<>(nanos);
        Collections.sort(s);
        double mean = s.stream().mapToLong(Long::longValue).average().orElse(0);
        out(String.format(Locale.ROOT, "| %s | %d | %.2f | %.2f | %.2f | %.2f | %.2f | %.2f |",
                label, s.size(), ms(s.get(0)), ms(mean), ms(percentile(s, 50)),
                ms(percentile(s, 95)), ms(percentile(s, 99)), ms(s.get(s.size() - 1))));
    }

    private static long percentile(List<Long> sorted, double p) {
        int idx = (int) Math.ceil(p / 100.0 * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(idx, sorted.size() - 1)));
    }

    private static double ms(double nanos) {
        return nanos / 1_000_000.0;
    }

    /** Client mentah: thread pembaca selalu menguras soket, jadi server tidak pernah tertahan. */
    private static final class RawClient {
        private final Socket socket;
        private final BufferedWriter writer;
        private final BlockingQueue<Line> queue = new LinkedBlockingQueue<>();
        private volatile long lastSend;

        RawClient(String host, int port) throws IOException {
            socket = new Socket(host, port);
            socket.setTcpNoDelay(true);
            writer = new BufferedWriter(
                    new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            Thread t = new Thread(() -> {
                try {
                    String s;
                    while ((s = in.readLine()) != null) {
                        queue.add(new Line(s, System.nanoTime()));
                    }
                } catch (IOException ignored) {
                    // koneksi ditutup
                }
                queue.add(new Line("<EOF>", System.nanoTime()));
            }, "raw-reader");
            t.setDaemon(true);
            t.start();
        }

        synchronized void send(String line) throws IOException {
            writer.write(line);
            writer.write('\n');
            writer.flush();
            lastSend = System.nanoTime();
        }

        long lastSend() {
            return lastSend;
        }

        void clear() {
            queue.clear();
        }

        Line poll(long timeoutNanos) throws InterruptedException {
            return queue.poll(timeoutNanos, TimeUnit.NANOSECONDS);
        }

        /** Menunggu baris berawalan tertentu, baris lain dibuang. Null jika waktu habis. */
        Line await(String prefix, long timeoutMs) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
            while (true) {
                long left = deadline - System.nanoTime();
                if (left <= 0) {
                    return null;
                }
                Line l = queue.poll(left, TimeUnit.NANOSECONDS);
                if (l == null) {
                    return null;
                }
                if (l.text().startsWith(prefix)) {
                    return l;
                }
            }
        }

        void close() {
            try {
                socket.close();
            } catch (IOException ignored) {
                // sudah tertutup
            }
        }
    }
}
