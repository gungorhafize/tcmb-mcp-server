package dev.tcmbmcp.evds;

/** EVDS could not be reached, refused the request, or answered something unexpected. */
public class EvdsException extends RuntimeException {

    public EvdsException(String message) {
        super(message);
    }

    public EvdsException(String message, Throwable cause) {
        super(message, cause);
    }
}
