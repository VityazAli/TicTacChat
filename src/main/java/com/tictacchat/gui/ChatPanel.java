package com.tictacchat.gui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.event.ActionListener;
import java.util.function.Consumer;

/** Kotak obrolan: riwayat di atas, kolom ketik di bawah. Hanya dipanggil dari thread GUI. */
public class ChatPanel extends JPanel {

    private static final int MAX_LENGTH = 400;

    private final JTextArea area = new JTextArea();
    private final JTextField input = new JTextField();
    private final JButton sendButton = new JButton("Kirim");

    public ChatPanel(String title, Consumer<String> onSend) {
        super(new BorderLayout(4, 4));
        setBorder(BorderFactory.createTitledBorder(title));

        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        add(new JScrollPane(area), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(4, 0));
        bottom.add(input, BorderLayout.CENTER);
        bottom.add(sendButton, BorderLayout.EAST);
        add(bottom, BorderLayout.SOUTH);

        ActionListener send = e -> {
            String text = input.getText().trim();
            if (text.isEmpty()) {
                return;
            }
            if (text.length() > MAX_LENGTH) {
                text = text.substring(0, MAX_LENGTH);
            }
            input.setText("");
            onSend.accept(text);
        };
        input.addActionListener(send);      // tombol Enter
        sendButton.addActionListener(send);
    }

    public void append(String sender, String text) {
        area.append(sender + ": " + text + "\n");
        scrollToEnd();
    }

    public void appendSystem(String text) {
        area.append("* " + text + "\n");
        scrollToEnd();
    }

    public void clear() {
        area.setText("");
        input.setText("");
    }

    private void scrollToEnd() {
        area.setCaretPosition(area.getDocument().getLength());
    }
}
