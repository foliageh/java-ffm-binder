package org.example;

import org.example.ffm.Native;
import org.example.ffm.NativeName;

import java.nio.file.Path;

public class Main {
    public interface ExampleLibrary {
        double calculate(int a, double b, float c);

        long identity64(long value);

        float half(float value);

        @NativeName("store_value")
        void storeValue(int value);

        @NativeName("read_value")
        int readValue();

        @NativeName("ascii_length")
        long asciiLength(String text);
    }

    public static void main(String[] args) {
        Path libraryPath = Path.of(System.getProperty("example.library"));
        System.out.println("Тестовая библиотека: " + libraryPath);

        ExampleLibrary example = Native.load(libraryPath, ExampleLibrary.class);

        System.out.println("calculate(2, 3.5, 4.0f) = " + example.calculate(2, 3.5, 4.0f));
        System.out.println("identity64(5_000_000_000L) = " + example.identity64(5_000_000_000L));
        System.out.println("half(-2.5f) = " + example.half(-2.5f));

        example.storeValue(42);
        System.out.println("store_value(42) -> read_value() = " + example.readValue());
        System.out.println("ascii_length(\"Hello\") = " + example.asciiLength("Hello"));
    }
}
