package com.tictacchat.protocol;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Satu pesan protokol: sebuah perintah dan daftar argumen. Objek ini
 * immutable. Validasi format dilakukan oleh {@link Protocol}.
 *
 * Untuk perintah yang punya bagian teks bebas (chat, alasan error), bagian
 * itu adalah argumen terakhir dan boleh mengandung spasi.
 */
public final class Message {

    private final Command command;
    private final List<String> args;

    public Message(Command command, List<String> args) {
        this.command = Objects.requireNonNull(command);
        this.args = Collections.unmodifiableList(new ArrayList<>(args));
    }

    public static Message of(Command command, String... args) {
        return new Message(command, List.of(args));
    }

    /** OK untuk perintah tertentu, misalnya {@code OK LOGIN}. */
    public static Message ok(Command forCommand) {
        return of(Command.OK, forCommand.name());
    }

    public static Message error(ErrorCode code) {
        return error(code, code.defaultMessage());
    }

    public static Message error(ErrorCode code, String reason) {
        return of(Command.ERR, String.valueOf(code.code()), reason);
    }

    public Command command() {
        return command;
    }

    public List<String> args() {
        return args;
    }

    public int argCount() {
        return args.size();
    }

    public String arg(int index) {
        return args.get(index);
    }

    /** Membaca argumen sebagai bilangan bulat. Gagal dengan kode 100. */
    public int intArg(int index) throws ProtocolException {
        try {
            return Integer.parseInt(args.get(index));
        } catch (NumberFormatException e) {
            throw new ProtocolException(ErrorCode.BAD_FORMAT,
                    "Argumen ke-" + (index + 1) + " harus berupa angka");
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Message)) return false;
        Message other = (Message) o;
        return command == other.command && args.equals(other.args);
    }

    @Override
    public int hashCode() {
        return Objects.hash(command, args);
    }

    @Override
    public String toString() {
        return "Message[" + command + " " + args + "]";
    }
}
