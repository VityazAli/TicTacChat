package com.tictacchat.gui;

import com.tictacchat.protocol.Command;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;

/** Layar lobby: pemain online, leaderboard, undangan, dan chat umum. */
public class LobbyPanel extends JPanel {

    private record Entry(String name, boolean free) {
        @Override
        public String toString() {
            return name + (free ? "   (bebas)" : "   (sibuk)");
        }
    }

    private final CommandSender sender;
    private final JLabel header = new JLabel(" ");
    private final JLabel status = new JLabel(" ");
    private final DefaultListModel<Entry> model = new DefaultListModel<>();
    private final JList<Entry> list = new JList<>(model);
    private final JButton challengeButton = new JButton("Tantang");
    private final JTextArea board = new JTextArea();
    private final ChatPanel chat;
    private final JPanel inviteBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
    private final JLabel inviteLabel = new JLabel();

    private String inviteFrom;      // null jika tidak ada undangan masuk
    private boolean waiting;        // true selama menunggu jawaban atas tantanganku

    public LobbyPanel(CommandSender sender, Runnable onLogout) {
        this.sender = sender;
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        // ----- bagian atas -----
        JButton logoutButton = new JButton("Keluar");
        logoutButton.addActionListener(e -> onLogout.run());
        header.setFont(header.getFont().deriveFont(Font.BOLD, 15f));
        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.add(header, BorderLayout.WEST);
        top.add(logoutButton, BorderLayout.EAST);

        JButton acceptButton = new JButton("Terima");
        JButton declineButton = new JButton("Tolak");
        inviteBar.setBackground(new Color(255, 245, 200));
        inviteBar.add(inviteLabel);
        inviteBar.add(acceptButton);
        inviteBar.add(declineButton);
        inviteBar.setVisible(false);
        acceptButton.addActionListener(e -> answerInvite(true));
        declineButton.addActionListener(e -> answerInvite(false));

        JPanel north = new JPanel(new BorderLayout(0, 4));
        north.add(top, BorderLayout.NORTH);
        north.add(inviteBar, BorderLayout.CENTER);
        north.add(status, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        // ----- kiri: pemain dan leaderboard -----
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.addListSelectionListener(e -> updateButtons());
        challengeButton.addActionListener(e -> challengeSelected());

        JPanel players = new JPanel(new BorderLayout(0, 6));
        players.setBorder(BorderFactory.createTitledBorder("Pemain online"));
        players.add(new JScrollPane(list), BorderLayout.CENTER);
        players.add(challengeButton, BorderLayout.SOUTH);

        board.setEditable(false);
        board.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane boardScroll = new JScrollPane(board);
        boardScroll.setBorder(BorderFactory.createTitledBorder("Leaderboard (M-K-S)"));
        boardScroll.setPreferredSize(new Dimension(240, 190));

        JPanel west = new JPanel(new BorderLayout(0, 8));
        west.add(players, BorderLayout.CENTER);
        west.add(boardScroll, BorderLayout.SOUTH);
        west.setPreferredSize(new Dimension(260, 100));
        add(west, BorderLayout.WEST);

        // ----- tengah: chat umum -----
        chat = new ChatPanel("Chat lobby", text -> sender.send(Command.CHAT_ALL, text));
        add(chat, BorderLayout.CENTER);

        updateButtons();
    }

    // ---------- dipanggil MainFrame ----------

    public void reset(String username) {
        model.clear();
        chat.clear();
        board.setText("");
        inviteFrom = null;
        waiting = false;
        inviteBar.setVisible(false);
        header.setText("Masuk sebagai " + username);
        status.setText(" ");
        updateButtons();
    }

    /** data berbentuk "andi:FREE,budi:BUSY". Pemain sendiri tidak ditampilkan. */
    public void setPlayers(String data, String me) {
        Entry selected = list.getSelectedValue();
        String selectedName = selected == null ? null : selected.name();

        model.clear();
        int reselect = -1;
        for (String item : data.split(",")) {
            String[] parts = item.split(":");
            if (parts.length != 2 || parts[0].equals(me)) {
                continue;
            }
            model.addElement(new Entry(parts[0], parts[1].equals("FREE")));
            if (parts[0].equals(selectedName)) {
                reselect = model.size() - 1;
            }
        }
        if (reselect >= 0) {
            list.setSelectedIndex(reselect);
        }
        updateButtons();
    }

    /** data berbentuk "andi:5:2:1,budi:3:3:0" (menang, kalah, seri). */
    public void setLeaderboard(String data) {
        StringBuilder sb = new StringBuilder();
        int rank = 1;
        for (String item : data.split(",")) {
            String[] p = item.split(":");
            if (p.length != 4) {
                continue;
            }
            sb.append(String.format("%2d. %-12s %s-%s-%s%n", rank++, p[0], p[1], p[2], p[3]));
        }
        board.setText(sb.toString());
        board.setCaretPosition(0);
    }

    public void showInvite(String from) {
        inviteFrom = from;
        inviteLabel.setText(from + " menantangmu bermain.");
        inviteBar.setVisible(true);
        updateButtons();
        revalidate();
    }

    /** Tantangan berakhir: ditolak, kedaluwarsa, atau pihak lain keluar. */
    public void inviteEnded(String other) {
        inviteFrom = null;
        waiting = false;
        inviteBar.setVisible(false);
        status.setText("Tantangan dengan " + other + " berakhir (ditolak atau kedaluwarsa).");
        updateButtons();
        revalidate();
    }

    public void gameStarted() {
        inviteFrom = null;
        waiting = false;
        inviteBar.setVisible(false);
        status.setText(" ");
        updateButtons();
    }

    public void clearWaiting() {
        waiting = false;
        updateButtons();
    }

    public void showStatus(String text) {
        status.setText(text);
    }

    public ChatPanel chat() {
        return chat;
    }

    // ---------- aksi pengguna ----------

    private void challengeSelected() {
        Entry e = list.getSelectedValue();
        if (e == null || !e.free() || waiting || inviteFrom != null) {
            return;
        }
        waiting = true;
        status.setText("Menunggu jawaban " + e.name() + " ...");
        updateButtons();
        sender.send(Command.CHALLENGE, e.name());
    }

    private void answerInvite(boolean accept) {
        if (inviteFrom == null) {
            return;
        }
        String from = inviteFrom;
        inviteFrom = null;
        inviteBar.setVisible(false);
        updateButtons();
        revalidate();
        sender.send(accept ? Command.ACCEPT : Command.DECLINE, from);
    }

    private void updateButtons() {
        Entry e = list.getSelectedValue();
        challengeButton.setEnabled(e != null && e.free() && !waiting && inviteFrom == null);
    }
}
