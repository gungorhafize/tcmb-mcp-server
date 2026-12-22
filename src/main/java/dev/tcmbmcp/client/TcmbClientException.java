package dev.tcmbmcp.client;

/** TCMB could not be reached or answered with something we could not read. */
public class TcmbClientException extends RuntimeException {

    public TcmbClientException(String message) {
        super(message);
    }

    public TcmbClientException(String message, Throwable cause) {
        super(message, cause);
    }
}
