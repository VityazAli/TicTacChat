package com.tictacchat.gui;

import com.tictacchat.game.Board;
import com.tictacchat.game.Symbol;
import com.tictacchat.protocol.Command;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;

/** Layar permainan: papan 3x3, info giliran, chat room, tombol menyerah. */
public class GamePanel extends JPanel {

    private static final Color X_COLOR = new Color(30, 100, 200);
    private static final Color O_COLOR = new Color(200, 60, 60);

    private final CommandSender sender;
    private final JButton[][] cells = new JButton[Board.SIZE][Board.SIZE];
    private final JLabel info = new JLabel(" ", SwingConstants.CENTER);
    private final JLabel turn = new JLabel(" ", SwingConstants.CENTER);
    private final JLabel status = new JLabel(" ");
    private final JButton resignButton = new JButton("Menyerah");
    private final JButton backButton = new JButton("Kembali ke lobby");
    private final ChatPanel chat;

    private String mySymbol = "X";
    private boolean active;
    private boolean myTurn;

    public GamePanel(CommandSender sender, Runnable onBackToLobby) {
        this.sender = sender;
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        info.setFont(info.getFont().deriveFont(Font.BOLD, 16f));
        turn.setFont(turn.getFont().deriveFont(14f));
        JPanel north = new JPanel(new GridLayout(2, 1));
        north.add(info);
        north.add(turn);
        add(north, BorderLayout.NORTH);

        JPanel grid = new JPanel(new GridLayout(Board.SIZE, Board.SIZE, 6, 6));
        Font cellFont = new Font(Font.SANS_SERIF, Font.BOLD, 56);
        for (int r = 0; r < Board.SIZE; r++) {
            for (int c = 0; c < Board.SIZE; c++) {
                JButton b = new JButton("");
                b.setFont(cellFont);
                b.setFocusPainted(false);
                b.setPreferredSize(new Dimension(110, 110));
                final int row = r;
                final int col = c;
                b.addActionListener(e -> onCellClicked(row, col));
                cells[r][c] = b;
                grid.add(b);
            }
        }
        add(grid, BorderLayout.CENTER);

        chat = new ChatPanel("Chat room", text -> sender.send(Command.CHAT_ROOM, text));
        chat.setPreferredSize(new Dimension(280, 100));
        add(chat, BorderLayout.EAST);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.add(resignButton);
        buttons.add(backButton);
        JPanel bottom = new JPanel(new BorderLayout(8, 0));
        bottom.add(status, BorderLayout.CENTER);
        bottom.add(buttons, BorderLayout.EAST);
        add(bottom, BorderLayout.SOUTH);

        resignButton.addActionListener(e -> {
            int answer = JOptionPane.showConfirmDialog(this, "Yakin ingin menyerah?",
                    "Menyerah", JOptionPane.YES_NO_OPTION);
            if (answer == JOptionPane.YES_OPTION && active) {
                sender.send(Command.RESIGN);
            }
        });
        backButton.addActionListener(e -> onBackToLobby.run());

        reset();
    }

    // ---------- dipanggil MainFrame ----------

    public void reset() {
        active = false;
        myTurn = false;
        clearCells();
        info.setText(" ");
        turn.setText(" ");
        status.setText(" ");
        resignButton.setEnabled(false);
        backButton.setVisible(false);
        chat.clear();
    }

    public void startGame(String symbol, String opponent) {
        reset();
        mySymbol = symbol;
        active = true;
        info.setText("Kamu bermain " + symbol + " melawan " + opponent);
        resignButton.setEnabled(true);
        chat.appendSystem("Game dimulai melawan " + opponent);
    }

    public void setBoard(String encoded) {
        try {
            Board b = Board.parse(encoded);
            for (int r = 0; r < Board.SIZE; r++) {
                for (int c = 0; c < Board.SIZE; c++) {
                    Symbol s = b.get(r, c);
                    JButton cell = cells[r][c];
                    cell.setText(s == null ? "" : String.valueOf(s.toChar()));
                    cell.setForeground(s == Symbol.X ? X_COLOR : O_COLOR);
                }
            }
        } catch (IllegalArgumentException e) {
            status.setText("Papan dari server tidak terbaca");
        }
    }

    public void setTurn(String symbol) {
        myTurn = symbol.equals(mySymbol);
        turn.setText(myTurn ? "Giliranmu" : "Giliran lawan (" + symbol + ")");
        status.setText(" ");
    }

    public void showResult(String outcome, String reason) {
        active = false;
        myTurn = false;
        String text;
        switch (outcome) {
            case "WIN" -> text = "Kamu menang!";
            case "LOSE" -> text = "Kamu kalah.";
            default -> text = "Permainan seri.";
        }
        switch (reason) {
            case "RESIGN" -> text += outcome.equals("WIN") ? " (lawan menyerah)" : " (kamu menyerah)";
            case "DISCONNECT" -> text += " (lawan terputus)";
            default -> { }
        }
        turn.setText(text);
        status.setText(" ");
        resignButton.setEnabled(false);
        backButton.setVisible(true);
        chat.appendSystem(text);
    }

    public void opponentLeft() {
        status.setText("Lawan meninggalkan permainan");
        chat.appendSystem("Lawan meninggalkan permainan");
    }

    public void showStatus(String text) {
        status.setText(text);
    }

    public ChatPanel chat() {
        return chat;
    }

    // ---------- internal ----------

    private void onCellClicked(int row, int col) {
        if (!active) {
            return;
        }
        if (!myTurn) {
            status.setText("Bukan giliranmu");
            return;
        }
        sender.send(Command.MOVE, String.valueOf(row), String.valueOf(col));
    }

    private void clearCells() {
        for (JButton[] row : cells) {
            for (JButton cell : row) {
                cell.setText("");
            }
        }
    }
}
