package com.tictacchat.gui;

import com.tictacchat.protocol.Command;

/** Cara panel GUI mengirim perintah ke server. Diimplementasikan MainFrame. */
public interface CommandSender {

    void send(Command command, String... args);
}
