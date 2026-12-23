package org.example.ffm;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NativeTest {
    private static final Path EXAMPLE_LIB = Path.of(System.getProperty("example.library"));

    public interface ExampleLibrary {
        double calculate(int a, double b, float c);

        long identity64(long value);

        float half(float value);

        void store_value(int value);

        int read_value();

        @NativeName("store_value")
        void store(int value);

        @NativeName("read_value")
        int read();

        @NativeName("ascii_length")
        long asciiLength(String text);
    }

    public interface MathLibrary {
        double sqrt(double x);

        double pow(double x, double y);

        double hypot(double x, double y);
    }

    public interface StandardLibrary {
        int abs(int value);

        int getpid();

        @NativeName("getpid")
        int getProcessId();

        @NativeName("abs")
        int absoluteValue(int value);
    }

    public interface MissingSymbolLibrary {
        int no_such_function();
    }

    public interface UnsupportedParamLibrary {
        int calculate(boolean flag);
    }

    public interface UnsupportedReturnLibrary {
        @NativeName("read_value")
        String readAsString();
    }

    @Test
    void callsExampleLibraryFunctionsAndNativeName() {
        ExampleLibrary example = Native.load(EXAMPLE_LIB, ExampleLibrary.class);

        assertEquals(16.0, example.calculate(2, 3.5, 4.0f), 1e-9);
        assertEquals(5_000_000_000L, example.identity64(5_000_000_000L));
        assertEquals(-1.25f, example.half(-2.5f), 1e-6f);

        example.store_value(123);
        assertEquals(123, example.read_value());

        example.store(-456);
        assertEquals(-456, example.read());
    }

    @Test
    void callsMultipleSystemLibrariesAndRepeatedInvocations() {
        MathLibrary math = Native.load("libm.so.6", MathLibrary.class);
        StandardLibrary libc = Native.load("libc.so.6", StandardLibrary.class);
        ExampleLibrary example = Native.load(EXAMPLE_LIB, ExampleLibrary.class);

        assertEquals(4.0, math.sqrt(16.0), 1e-9);
        assertEquals(1024.0, math.pow(2.0, 10.0), 1e-9);
        assertEquals(5.0, math.hypot(3.0, 4.0), 1e-9);

        assertEquals(42, libc.abs(-42));
        assertEquals(42, libc.absoluteValue(-42));
        assertEquals(ProcessHandle.current().pid(), libc.getpid());
        assertEquals(libc.getpid(), libc.getProcessId());

        for (int i = 1; i <= 50; i++) {
            assertEquals(i, math.sqrt(i * (double) i), 1e-9);
            assertEquals(i, libc.abs(-i));
            example.store(i * 10);
            assertEquals(i * 10, example.read());
        }
    }

    @Test
    void passesAsciiStringsAndRejectsInvalidOnes() {
        ExampleLibrary example = Native.load(EXAMPLE_LIB, ExampleLibrary.class);

        assertEquals(5L, example.asciiLength("Hello"));
        assertEquals(0L, example.asciiLength(""));
        assertEquals(13L, example.asciiLength("Hello, World!"));

        assertThrows(IllegalArgumentException.class, () -> example.asciiLength("abc\0def"));
        assertThrows(IllegalArgumentException.class, () -> example.asciiLength("Привет"));
        assertThrows(IllegalArgumentException.class, () -> example.asciiLength("café"));
        assertThrows(IllegalArgumentException.class, () -> example.asciiLength(null));
    }

    @Test
    void throwsClearExceptionsOnBindingErrors() {
        NativeBindingException missingLib = assertThrows(
                NativeBindingException.class,
                () -> Native.load("lib_does_not_exist.so", MathLibrary.class));
        assertTrue(missingLib.getMessage().contains("lib_does_not_exist.so"));

        NativeBindingException missingSymbol = assertThrows(
                NativeBindingException.class,
                () -> Native.load(EXAMPLE_LIB, MissingSymbolLibrary.class));
        assertTrue(missingSymbol.getMessage().contains("no_such_function"));

        assertThrows(
                NativeBindingException.class,
                () -> Native.load(EXAMPLE_LIB, UnsupportedParamLibrary.class));

        assertThrows(
                NativeBindingException.class,
                () -> Native.load(EXAMPLE_LIB, UnsupportedReturnLibrary.class));
    }
}
