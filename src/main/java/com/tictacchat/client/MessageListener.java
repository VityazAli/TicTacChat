package com.tictacchat.client;

import com.tictacchat.protocol.Message;

/**
 * Penerima kejadian dari NetworkClient. Kedua callback dipanggil dari thread
 * pembaca jaringan, BUKAN thread GUI. Kode Swing harus membungkus pembaruan
 * tampilan dengan SwingUtilities.invokeLater.
 */
public interface MessageListener {

    /** Setiap pesan dari server kecuali PONG (PONG diurus NetworkClient). */
    void onMessage(Message message);

    /**
     * Dipanggil tepat satu kali saat server dianggap hilang: koneksi putus,
     * server menutup koneksi, SHUTDOWN, atau tidak ada respons dalam batas
     * waktu. Tidak dipanggil jika pengguna sendiri yang memanggil disconnect().
     */
    void onServerLost(String reason);
}
