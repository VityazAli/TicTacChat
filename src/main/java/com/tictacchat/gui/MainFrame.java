package com.tictacchat.gui;

import com.tictacchat.client.MessageListener;
import com.tictacchat.client.NetworkClient;
import com.tictacchat.protocol.Command;
import com.tictacchat.protocol.Message;
import com.tictacchat.protocol.ProtocolException;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;

/**
 * Jendela utama. Mengatur perpindahan layar berdasarkan pesan dari server.
 * Semua field diakses dari thread GUI saja.
 */
public class MainFrame extends JFrame implements CommandSender {

    private enum Phase { LOGIN, LOBBY, GAME }

    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);
    private final LoginPanel login;
    private final LobbyPanel lobby;
    private final GamePanel game;

    private NetworkClient net;
    private Phase phase = Phase.LOGIN;
    private String username;
    private String pendingUser;
    private String pendingPass;
    private boolean registering;

    public MainFrame() {
        super("TicTacChat");
        login = new LoginPanel(this::beginAuth);
        lobby = new LobbyPanel(this, () -> send(Command.LOGOUT));
        game = new GamePanel(this, this::backToLobby);

        root.add(login, "login");
        root.add(lobby, "lobby");
        root.add(game, "game");
        setContentPane(root);

        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(900, 560);
        setMinimumSize(new Dimension(760, 480));
        setLocationRelativeTo(null);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (net != null) {
                    net.disconnect();
                }
            }
        });
        cards.show(root, "login");
    }

    // ---------- koneksi ----------

    /** Satu NetworkClient per koneksi. Callback dari instance lama diabaikan. */
    private NetworkClient newConnection() {
        NetworkClient c = new NetworkClient();
        c.setListener(new MessageListener() {
            @Override
            public void onMessage(Message m) {
                SwingUtilities.invokeLater(() -> {
                    if (c == net) {
                        handle(m);
                    }
                });
            }

            @Override
            public void onServerLost(String reason) {
                SwingUtilities.invokeLater(() -> {
                    if (c == net) {
                        serverLost(reason);
                    }
                });
            }
        });
        return c;
    }

    private void beginAuth(String host, int port, String user, String pass, boolean register) {
        pendingUser = user;
        pendingPass = pass;
        registering = register;
        login.setBusy(true, "Menghubungkan ke " + host + ":" + port + " ...");

        NetworkClient c = newConnection();
        net = c;
        Thread connector = new Thread(() -> {
            try {
                c.connect(host, port);   // bisa memakan beberapa detik, jangan di thread GUI
            } catch (IOException e) {
                SwingUtilities.invokeLater(() -> {
                    if (c == net) {
                        login.fail("Tidak bisa terhubung ke " + host + ":" + port
                                + " (" + e.getMessage() + ")");
                    }
                });
                return;
            }
            SwingUtilities.invokeLater(() -> {
                if (c == net) {
                    login.setBusy(true, register ? "Mendaftar ..." : "Masuk ...");
                    send(register ? Command.REGISTER : Command.LOGIN, user, pass);
                }
            });
        }, "connector");
        connector.setDaemon(true);
        connector.start();
    }

    @Override
    public void send(Command command, String... args) {
        try {
            net.send(Message.of(command, args));
        } catch (ProtocolException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(), "Pesan tidak valid",
                    JOptionPane.ERROR_MESSAGE);
        } catch (IOException e) {
            // koneksi putus: NetworkClient sudah memicu onServerLost
        }
    }

    // ---------- pesan dari server ----------

    private void handle(Message m) {
        switch (m.command()) {
            case OK -> onOk(m.arg(0));
            case ERR -> onError(m.arg(0), m.arg(1));
            case PLAYERS -> lobby.setPlayers(m.arg(0), username);
            case LEADERBOARD -> lobby.setLeaderboard(m.arg(0));
            case INVITE -> lobby.showInvite(m.arg(0));
            case INVITE_DECLINED -> lobby.inviteEnded(m.arg(0));
            case START -> startGame(m.arg(0), m.arg(1));
            case BOARD -> game.setBoard(m.arg(0));
            case TURN -> game.setTurn(m.arg(0));
            case RESULT -> game.showResult(m.arg(0), m.arg(1));
            case OPPONENT_LEFT -> game.opponentLeft();
            case CHAT_ALL -> lobby.chat().append(m.arg(0), m.arg(1));
            case CHAT_ROOM -> game.chat().append(m.arg(0), m.arg(1));
            default -> { }   // SHUTDOWN dan lainnya: onServerLost menyusul
        }
    }

    private void onOk(String forCommand) {
        switch (forCommand) {
            case "REGISTER" -> {
                if (registering) {
                    registering = false;
                    login.setBusy(true, "Akun dibuat, masuk ...");
                    send(Command.LOGIN, pendingUser, pendingPass);
                }
            }
            case "LOGIN" -> enterLobby();
            case "LOGOUT" -> toLogin("Kamu sudah keluar.");
            default -> { }   // OK CHALLENGE tidak perlu aksi, lobby sudah menampilkan status
        }
    }

    private void onError(String code, String reason) {
        String text = reason.isEmpty() ? "Error " + code : reason;
        switch (phase) {
            case LOGIN -> {
                login.fail(text);
                net.disconnect();   // percobaan berikutnya memakai koneksi baru
            }
            case LOBBY -> {
                lobby.showStatus(text);
                if (code.equals("301") || code.equals("302") || code.equals("102")) {
                    lobby.clearWaiting();
                }
            }
            case GAME -> game.showStatus(text);
        }
    }

    // ---------- perpindahan layar ----------

    private void enterLobby() {
        username = pendingUser;
        pendingPass = null;
        phase = Phase.LOBBY;
        lobby.reset(username);
        cards.show(root, "lobby");
        send(Command.LEADERBOARD);
    }

    private void startGame(String symbol, String opponent) {
        lobby.gameStarted();
        game.startGame(symbol, opponent);
        phase = Phase.GAME;
        cards.show(root, "game");
    }

    private void backToLobby() {
        phase = Phase.LOBBY;
        cards.show(root, "lobby");
        send(Command.LIST);
        send(Command.LEADERBOARD);
    }

    private void toLogin(String message) {
        if (net != null) {
            net.disconnect();
        }
        phase = Phase.LOGIN;
        username = null;
        pendingPass = null;
        lobby.reset("");
        game.reset();
        login.reset(message);
        cards.show(root, "login");
    }

    /** Server mati atau koneksi putus. Dipanggil tepat sekali per koneksi. */
    private void serverLost(String reason) {
        if (phase == Phase.LOGIN) {
            login.fail("Koneksi terputus: " + reason);
            return;
        }
        JOptionPane.showMessageDialog(this,
                "Koneksi ke server hilang.\n" + reason,
                "Koneksi terputus", JOptionPane.WARNING_MESSAGE);
        toLogin("Koneksi terputus: " + reason);
    }
}
