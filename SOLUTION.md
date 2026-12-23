# Описание решения (`java-ffm-binder`)

Библиотека для вызова функций из нативных динамических библиотек через Java-интерфейсы на базе **Foreign Function & Memory (FFM) API** (`java.lang.foreign`, JDK 25). Реализованы все обязательные требования из [README.md](README.md) и дополнительное задание по передаче строк.

## Сборка и запуск

### Локально (Linux / WSL)

Требуются **JDK 25** и **Clang**.

```bash
./gradlew test   # компиляция example.c и запуск JUnit-тестов
./gradlew run    # запуск демонстрационного примера (org.example.Main)
./gradlew check  # полная проверка проекта
```

### Через Docker

```bash
docker build -t java-ffm-binder .
docker run --rm java-ffm-binder
```

Отдельные задачи:

```bash
docker run --rm java-ffm-binder ./gradlew --no-daemon test
docker run --rm java-ffm-binder ./gradlew --no-daemon run
```

## Публичный API

Пакет `org.example.ffm` содержит всего три публичных типа:

- `Native.load(String libraryName, Class<T> interfaceType)` — загружает библиотеку по имени (`"libm.so.6"`, `"libc.so.6"`) или пути и возвращает прокси-реализацию интерфейса.
- `Native.load(Path libraryPath, Class<T> interfaceType)` — загружает библиотеку по `Path`.
- `@NativeName("symbol")` — задаёт явное имя нативной функции (если не указано, берётся имя Java-метода).
- `NativeBindingException` — непроверяемое исключение при ошибке загрузки библиотеки, отсутствии символа или неподдерживаемом типе в сигнатуре.

### Пример использования

```java
import org.example.ffm.Native;
import org.example.ffm.NativeName;

public interface MathLibrary {
    double sqrt(double x);
    double pow(double x, double y);
    double hypot(double x, double y);
}

public interface StandardLibrary {
    @NativeName("getpid")
    int getProcessId();

    @NativeName("abs")
    int absoluteValue(int value);
}

MathLibrary math = Native.load("libm.so.6", MathLibrary.class);
StandardLibrary libc = Native.load("libc.so.6", StandardLibrary.class);

math.hypot(3.0, 4.0); // 5.0
libc.getProcessId();
```

## Правила преобразования типов

| Java-тип | Нативное представление (C) | `ValueLayout` | Параметр | Результат |
|---|---|---|---|---|
| `int` | `int32_t` | `ValueLayout.JAVA_INT` | Да | Да |
| `long` | `int64_t` | `ValueLayout.JAVA_LONG` | Да | Да |
| `float` | `float` | `ValueLayout.JAVA_FLOAT` | Да | Да |
| `double` | `double` | `ValueLayout.JAVA_DOUBLE` | Да | Да |
| `void` | `void` | `FunctionDescriptor.ofVoid(...)` | Нет | Да |
| `String` | `const char *` (ASCII без `'\0'`) | `ValueLayout.ADDRESS` | Да | Нет |

- `int` и `long` сопоставляются с целыми фиксированной ширины (`int32_t`, `int64_t`).
- Остальные типы (включая возврат `String`) отклоняются при `Native.load(...)` с `NativeBindingException`.
- При вызове со `String` проверяется отсутствие `null`, `'\0'` и не-ASCII символов (`> 0x7F`, иначе `IllegalArgumentException`), затем строка выделяется с нулевым терминатором во временной `Arena.ofConfined()`, которая закрывается сразу после возврата из C.

## Архитектура

Весь код библиотеки умещается в 4 файлах в `src/main/java/org/example/ffm/`:

- [Native.java](src/main/java/org/example/ffm/Native.java) — загрузка `SymbolLookup` через `Arena.ofAuto()`, сборка `FunctionDescriptor` по рефлексии, связывание символов в `MethodHandle` через `Linker.nativeLinker().downcallHandle(...)` и создание динамического прокси (`Proxy.newProxyInstance`).
- [NativeMethod.java](src/main/java/org/example/ffm/NativeMethod.java) — вызов `MethodHandle.invokeWithArguments(...)` и маршалинг `String` → `MemorySegment` через `Arena.ofConfined()`.
- [NativeName.java](src/main/java/org/example/ffm/NativeName.java) — аннотация явного имени C-символа.
- [NativeBindingException.java](src/main/java/org/example/ffm/NativeBindingException.java) — исключение ошибок загрузки и связывания.

## Известные ограничения

- `String` поддерживается только как входной параметр `const char *` в ASCII без `'\0'`; возврат строк не поддерживается.
- Не поддерживаются структуры, массивы, произвольные указатели, callback-функции и variadic-функции.
- FFM не проверяет соответствие Java-сигнатуры фактической C-сигнатуре; ответственность за точность описания лежит на пользователе.
- Библиотека загружается в `Arena.ofAuto()` и выгружается сборщиком мусора после того, как прокси станет недостижим.
- Системные тесты используют Linux-библиотеки `libm.so.6` и `libc.so.6`.
