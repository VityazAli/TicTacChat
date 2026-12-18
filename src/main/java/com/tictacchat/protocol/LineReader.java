package com.tictacchat.protocol;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;

/**
 * Membaca satu baris per panggilan, tetapi hanya menyimpan sampai
 * MAX_LINE_LENGTH + 1 karakter. Sisanya dibuang. Baris yang kepanjangan
 * tetap lewat dan akan ditolak oleh Protocol.parse (kode 100).
 */
public final class LineReader {

    private final Reader reader;

    public LineReader(Reader reader) {
        this.reader = (reader instanceof BufferedReader) ? reader : new BufferedReader(reader);
    }

    /** Mengembalikan null jika koneksi sudah ditutup. */
    public String readLine() throws IOException {
        StringBuilder sb = new StringBuilder();
        boolean any = false;
        int ch;
        while ((ch = reader.read()) != -1) {
            any = true;
            if (ch == '\n') {
                return strip(sb);
            }
            if (sb.length() <= Protocol.MAX_LINE_LENGTH) {
                sb.append((char) ch);
            }
        }
        return any ? strip(sb) : null;
    }

    private static String strip(StringBuilder sb) {
        int len = sb.length();
        if (len > 0 && sb.charAt(len - 1) == '\r') {
            sb.setLength(len - 1);
        }
        return sb.toString();
    }
}
