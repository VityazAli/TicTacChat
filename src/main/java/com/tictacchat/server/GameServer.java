package com.tictacchat.server;

import com.tictacchat.db.Database;
import com.tictacchat.db.DataAccessException;
import com.tictacchat.db.UserDao;
import com.tictacchat.db.UserStore;
import com.tictacchat.protocol.Protocol;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Titik masuk server: menerima koneksi dan menyerahkan tiap client ke ClientHandler. */
public class GameServer {

    private static final Logger LOG = Logger.getLogger(GameServer.class.getName());

    private final int port;
    private final UserStore store;
    private final RoomManager rooms;
    private final ExecutorService pool = Executors.newCachedThreadPool();

    private ServerSocket serverSocket;
    private volatile boolean running;

    public GameServer(int port, UserStore store) {
        this.port = port;
        this.store = store;
        this.rooms = new RoomManager(store);
    }

    /** Membuka port lalu menerima koneksi di thread terpisah. Port 0 memilih port bebas (berguna untuk test). */
    public void start() throws IOException {
        serverSocket = new ServerSocket(port);
        running = true;
        new Thread(this::acceptLoop, "acceptor").start();
        LOG.info("Server berjalan di port " + getPort());
    }

    public int getPort() {
        return serverSocket.getLocalPort();
    }

    private void acceptLoop() {
        while (running) {
            Socket socket;
            try {
                socket = serverSocket.accept();
            } catch (SocketException e) {
                if (running) {
                    LOG.log(Level.WARNING, "Server socket error", e);
                }
                break;
            } catch (IOException e) {
                LOG.log(Level.WARNING, "Accept gagal", e);
                continue;
            }
            try {
                pool.execute(new ClientHandler(socket, rooms, store));
            } catch (IOException e) {
                LOG.log(Level.WARNING, "Gagal menyiapkan client", e);
                try {
                    socket.close();
                } catch (IOException ignored) {
                    // abaikan
                }
            }
        }
    }

    public void stop() {
        if (!running) {
            return;
        }
        running = false;
        rooms.shutdownAll();   // client menerima SHUTDOWN lalu koneksi ditutup
        try {
            serverSocket.close();
        } catch (IOException ignored) {
            // abaikan
        }
        pool.shutdownNow();
        rooms.close();
        LOG.info("Server berhenti");
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : Protocol.DEFAULT_PORT;
        String dbFile = args.length > 1 ? args[1] : "tictacchat.db";

        UserStore store;
        try {
            store = new UserDao(new Database(dbFile));
        } catch (DataAccessException e) {
            System.err.println("Database tidak bisa dibuka: " + e.getMessage());
            System.exit(1);
            return;
        }

        GameServer server = new GameServer(port, store);
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "shutdown-hook"));
    }
}
