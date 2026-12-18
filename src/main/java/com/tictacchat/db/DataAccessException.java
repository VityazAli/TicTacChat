package com.tictacchat.db;

/** Kegagalan akses data. Unchecked supaya interface UserStore tetap ringkas. */
public class DataAccessException extends RuntimeException {

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
