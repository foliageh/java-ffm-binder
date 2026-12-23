package org.example.ffm;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public final class Native {
    private static final Linker LINKER = Linker.nativeLinker();

    private Native() {
    }

    public static <T> T load(String libraryName, Class<T> interfaceType) {
        requireInterface(interfaceType);
        // Библиотека выгрузится через GC, когда прокси перестанет использоваться
        Arena arena = Arena.ofAuto();
        SymbolLookup lookup;
        try {
            lookup = SymbolLookup.libraryLookup(libraryName, arena);
        } catch (IllegalArgumentException e) {
            throw new NativeBindingException("Failed to load library: " + libraryName, e);
        }
        return createProxy(interfaceType, libraryName, arena, lookup);
    }

    public static <T> T load(Path libraryPath, Class<T> interfaceType) {
        requireInterface(interfaceType);
        Arena arena = Arena.ofAuto();
        SymbolLookup lookup;
        try {
            lookup = SymbolLookup.libraryLookup(libraryPath, arena);
        } catch (IllegalArgumentException e) {
            throw new NativeBindingException("Failed to load library: " + libraryPath, e);
        }
        return createProxy(interfaceType, libraryPath.toString(), arena, lookup);
    }

    private static <T> T createProxy(
            Class<T> interfaceType,
            String libraryName,
            Arena arena,
            SymbolLookup lookup) {
        // Связываем все методы сразу (fail-fast), чтобы ошибки ловились при load()
        Map<Method, NativeMethod> boundMethods = new HashMap<>();

        for (Method method : interfaceType.getMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || method.isDefault()) {
                continue;
            }
            boundMethods.put(method, bindMethod(method, libraryName, lookup));
        }

        Object proxy = Proxy.newProxyInstance(
                interfaceType.getClassLoader(),
                new Class<?>[]{interfaceType},
                new LibraryProxyHandler(interfaceType, libraryName, arena, lookup, boundMethods));

        return interfaceType.cast(proxy);
    }

    private static NativeMethod bindMethod(Method method, String libraryName, SymbolLookup lookup) {
        String symbolName = resolveSymbolName(method);
        FunctionDescriptor descriptor = buildDescriptor(method);

        MemorySegment address = lookup.find(symbolName)
                .orElseThrow(() -> new NativeBindingException(
                        "Native symbol '" + symbolName + "' not found in library: " + libraryName));

        MethodHandle handle = LINKER.downcallHandle(address, descriptor);
        return new NativeMethod(handle, method.getParameterTypes());
    }

    private static String resolveSymbolName(Method method) {
        NativeName annotation = method.getAnnotation(NativeName.class);
        return annotation != null ? annotation.value() : method.getName();
    }

    private static FunctionDescriptor buildDescriptor(Method method) {
        Class<?>[] parameterTypes = method.getParameterTypes();
        MemoryLayout[] parameterLayouts = new MemoryLayout[parameterTypes.length];

        for (int i = 0; i < parameterTypes.length; i++) {
            parameterLayouts[i] = mapParameterLayout(parameterTypes[i], method);
        }

        Class<?> returnType = method.getReturnType();
        if (returnType == void.class) {
            return FunctionDescriptor.ofVoid(parameterLayouts);
        }
        return FunctionDescriptor.of(mapReturnLayout(returnType, method), parameterLayouts);
    }

    private static ValueLayout mapParameterLayout(Class<?> type, Method method) {
        if (type == int.class) return ValueLayout.JAVA_INT;
        if (type == long.class) return ValueLayout.JAVA_LONG;
        if (type == float.class) return ValueLayout.JAVA_FLOAT;
        if (type == double.class) return ValueLayout.JAVA_DOUBLE;
        if (type == String.class) return ValueLayout.ADDRESS;
        throw new NativeBindingException(
                "Unsupported parameter type " + type.getTypeName() + " in method " + method.getName());
    }

    private static ValueLayout mapReturnLayout(Class<?> type, Method method) {
        if (type == int.class) return ValueLayout.JAVA_INT;
        if (type == long.class) return ValueLayout.JAVA_LONG;
        if (type == float.class) return ValueLayout.JAVA_FLOAT;
        if (type == double.class) return ValueLayout.JAVA_DOUBLE;
        throw new NativeBindingException(
                "Unsupported return type " + type.getTypeName() + " in method " + method.getName());
    }

    private static void requireInterface(Class<?> interfaceType) {
        if (interfaceType == null || !interfaceType.isInterface()) {
            throw new IllegalArgumentException("Expected a Java interface: " + interfaceType);
        }
    }

    private static final class LibraryProxyHandler implements InvocationHandler {
        private final Class<?> interfaceType;
        private final String libraryName;
        // Удерживаем ссылки, чтобы GC не выгрузил библиотеку, пока жив прокси
        @SuppressWarnings("unused")
        private final Arena arena;
        @SuppressWarnings("unused")
        private final SymbolLookup lookup;
        private final Map<Method, NativeMethod> boundMethods;

        private LibraryProxyHandler(
                Class<?> interfaceType,
                String libraryName,
                Arena arena,
                SymbolLookup lookup,
                Map<Method, NativeMethod> boundMethods) {
            this.interfaceType = interfaceType;
            this.libraryName = libraryName;
            this.arena = arena;
            this.lookup = lookup;
            this.boundMethods = boundMethods;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "toString" -> interfaceType.getSimpleName() + "(" + libraryName + ")";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                };
            }
            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, args);
            }
            return boundMethods.get(method).invoke(args);
        }
    }
}
