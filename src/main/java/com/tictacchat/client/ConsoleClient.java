package com.tictacchat.client;

import com.tictacchat.game.Board;
import com.tictacchat.game.Symbol;
import com.tictacchat.protocol.Message;
import com.tictacchat.protocol.Protocol;
import com.tictacchat.protocol.ProtocolException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/** Client konsol untuk uji manual. Pemakaian: ConsoleClient [host] [port] */
public class ConsoleClient implements MessageListener {

    private final NetworkClient net = new NetworkClient();

    public static void main(String[] args) throws IOException {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : Protocol.DEFAULT_PORT;
        new ConsoleClient().run(host, port);
    }

    private void run(String host, int port) throws IOException {
        net.setListener(this);
        try {
            net.connect(host, port);
        } catch (IOException e) {
            System.out.println("Tidak bisa terhubung ke " + host + ":" + port + " (" + e.getMessage() + ")");
            return;
        }
        System.out.println("Terhubung. Ketik perintah protokol, misalnya: LOGIN andi rahasia");
        System.out.println("Ketik /quit untuk keluar.");

        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        String line;
        while ((line = in.readLine()) != null) {
            if (line.equals("/quit")) {
                break;
            }
            if (line.isBlank()) {
                continue;
            }
            try {
                net.send(Protocol.parseFromClient(line));
            } catch (ProtocolException e) {
                System.out.println("[format salah] " + e.getMessage());
            } catch (IOException e) {
                System.out.println("[tidak terkirim] " + e.getMessage());
                break;
            }
        }
        net.disconnect();
    }

    @Override
    public void onMessage(Message m) {
        switch (m.command()) {
            case BOARD -> printBoard(m.arg(0));
            case ERR -> System.out.println("[error " + m.arg(0) + "] " + m.arg(1));
            case START -> System.out.println(">> Game dimulai. Kamu " + m.arg(0)
                    + ", lawanmu " + m.arg(1));
            case TURN -> System.out.println(">> Giliran " + m.arg(0));
            case RESULT -> System.out.println(">> Hasil: " + m.arg(0) + " (" + m.arg(1) + ")");
            case OPPONENT_LEFT -> System.out.println(">> Lawan meninggalkan permainan");
            default -> System.out.println("<< " + m.command() + " " + String.join(" ", m.args()));
        }
    }

    @Override
    public void onServerLost(String reason) {
        System.out.println("*** Server hilang: " + reason);
        System.exit(0);
    }

    private static void printBoard(String encoded) {
        try {
            Board b = Board.parse(encoded);
            for (int r = 0; r < Board.SIZE; r++) {
                StringBuilder sb = new StringBuilder(" ");
                for (int c = 0; c < Board.SIZE; c++) {
                    Symbol s = b.get(r, c);
                    sb.append(s == null ? '.' : s.toChar());
                    if (c < Board.SIZE - 1) sb.append(" | ");
                }
                System.out.println(sb);
                if (r < Board.SIZE - 1) System.out.println(" ---------");
            }
        } catch (IllegalArgumentException e) {
            System.out.println("[papan rusak] " + encoded);
        }
    }
}
