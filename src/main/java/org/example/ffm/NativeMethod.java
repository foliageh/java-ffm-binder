package org.example.ffm;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;

final class NativeMethod {
    private static final Object[] EMPTY_ARGS = new Object[0];

    private final MethodHandle handle;
    private final boolean[] stringParams;
    private final boolean hasStrings;

    NativeMethod(MethodHandle handle, Class<?>[] parameterTypes) {
        this.handle = handle;
        this.stringParams = new boolean[parameterTypes.length];
        boolean foundString = false;
        for (int i = 0; i < parameterTypes.length; i++) {
            if (parameterTypes[i] == String.class) {
                this.stringParams[i] = true;
                foundString = true;
            }
        }
        this.hasStrings = foundString;
    }

    Object invoke(Object[] args) {
        // Для методов без аргументов Proxy передаёт args == null
        if (args == null || args.length == 0) {
            return invokeHandle(EMPTY_ARGS);
        }
        if (!hasStrings) {
            return invokeHandle(args);
        }

        try (Arena callArena = Arena.ofConfined()) {
            Object[] nativeArgs = new Object[args.length];
            for (int i = 0; i < args.length; i++) {
                nativeArgs[i] = stringParams[i]
                        ? allocateAsciiString((String) args[i], callArena)
                        : args[i];
            }
            return invokeHandle(nativeArgs);
        }
    }

    private Object invokeHandle(Object[] nativeArgs) {
        try {
            return handle.invokeWithArguments(nativeArgs);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new NativeBindingException("Failed to invoke native function", t);
        }
    }

    private static MemorySegment allocateAsciiString(String text, Arena arena) {
        if (text == null) {
            throw new IllegalArgumentException("String argument must not be null");
        }
        // US_ASCII молча заменяет чужие символы на '?', а встроенный '\0' обрежет C-строку
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\0') {
                throw new IllegalArgumentException("String must not contain NUL character at index " + i);
            }
            if (c > 0x7F) {
                throw new IllegalArgumentException(
                        String.format("String contains non-ASCII character (U+%04X) at index %d", (int) c, i));
            }
        }
        return arena.allocateFrom(text, StandardCharsets.US_ASCII);
    }
}
