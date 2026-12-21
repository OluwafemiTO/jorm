package dev.jorm.runtime;
public class JormException extends RuntimeException {
    public JormException(String message) { super(message); }
    public JormException(String message, Throwable cause) { super(message, cause); }
}
