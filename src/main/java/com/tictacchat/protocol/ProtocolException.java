package com.tictacchat.protocol;

/** Dilempar saat pesan tidak sesuai aturan protokol. */
public class ProtocolException extends Exception {

    private final ErrorCode errorCode;

    public ProtocolException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
