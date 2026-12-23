package org.example.ffm;

public class NativeBindingException extends RuntimeException {
    public NativeBindingException(String message) {
        super(message);
    }

    public NativeBindingException(String message, Throwable cause) {
        super(message, cause);
    }
}
