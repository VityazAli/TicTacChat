package com.tictacchat.gui;

import com.tictacchat.protocol.Protocol;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import java.awt.Color;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

/** Layar login dan registrasi. */
public class LoginPanel extends JPanel {

    /** Dipanggil saat pengguna menekan Masuk atau Daftar dengan isian yang lolos pemeriksaan awal. */
    public interface Handler {
        void onSubmit(String host, int port, String user, String pass, boolean register);
    }

    private final Handler handler;
    private final JTextField hostField = new JTextField("localhost", 16);
    private final JTextField portField = new JTextField(String.valueOf(Protocol.DEFAULT_PORT), 6);
    private final JTextField userField = new JTextField(16);
    private final JPasswordField passField = new JPasswordField(16);
    private final JButton loginButton = new JButton("Masuk");
    private final JButton registerButton = new JButton("Daftar");
    private final JLabel status = new JLabel(" ", SwingConstants.CENTER);

    public LoginPanel(Handler handler) {
        this.handler = handler;
        setLayout(new GridBagLayout());
        setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));

        JLabel title = new JLabel("TicTacChat", SwingConstants.CENTER);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 28f));

        addFull(title, 0);
        addRow("Host", hostField, 1);
        addRow("Port", portField, 2);
        addRow("Username", userField, 3);
        addRow("Password", passField, 4);

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 5;
        c.gridwidth = 2;
        c.insets = new Insets(12, 4, 4, 4);
        JPanel buttons = new JPanel();
        buttons.add(loginButton);
        buttons.add(registerButton);
        add(buttons, c);

        addFull(status, 6);

        loginButton.addActionListener(e -> submit(false));
        registerButton.addActionListener(e -> submit(true));
        passField.addActionListener(e -> submit(false));   // Enter di kolom password
    }

    private void addFull(JLabel label, int row) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = row;
        c.gridwidth = 2;
        c.insets = new Insets(6, 4, 6, 4);
        c.fill = GridBagConstraints.HORIZONTAL;
        add(label, c);
    }

    private void addRow(String label, java.awt.Component field, int row) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row;
        c.insets = new Insets(4, 4, 4, 4);
        c.gridx = 0;
        c.anchor = GridBagConstraints.EAST;
        add(new JLabel(label), c);
        c.gridx = 1;
        c.anchor = GridBagConstraints.WEST;
        add(field, c);
    }

    private void submit(boolean register) {
        String host = hostField.getText().trim();
        String user = userField.getText().trim();
        String pass = new String(passField.getPassword());

        if (host.isEmpty()) {
            fail("Host tidak boleh kosong");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            fail("Port harus berupa angka");
            return;
        }
        if (port < 1 || port > 65535) {
            fail("Port harus antara 1 dan 65535");
            return;
        }
        if (!Protocol.isValidUsername(user)) {
            fail("Username 3-16 karakter, hanya huruf dan angka");
            return;
        }
        if (!Protocol.isValidPassword(pass)) {
            fail("Password 4-32 karakter tanpa spasi");
            return;
        }
        handler.onSubmit(host, port, user, pass, register);
    }

    /** Mengunci atau membuka isian saat proses koneksi berlangsung. */
    public void setBusy(boolean busy, String message) {
        hostField.setEnabled(!busy);
        portField.setEnabled(!busy);
        userField.setEnabled(!busy);
        passField.setEnabled(!busy);
        loginButton.setEnabled(!busy);
        registerButton.setEnabled(!busy);
        status.setForeground(Color.DARK_GRAY);
        status.setText(message == null || message.isEmpty() ? " " : message);
    }

    public void fail(String message) {
        setBusy(false, null);
        status.setForeground(Color.RED);
        status.setText(message);
    }

    /** Kembali ke keadaan awal. Password selalu dikosongkan. */
    public void reset(String message) {
        passField.setText("");
        setBusy(false, message);
    }
}
