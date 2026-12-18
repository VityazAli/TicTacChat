package com.tictacchat.gui;

import javax.swing.SwingUtilities;

/** Titik masuk aplikasi client dengan GUI. */
public class TicTacChatApp {

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new MainFrame().setVisible(true));
    }
}
