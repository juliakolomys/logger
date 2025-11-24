package loggerTests;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class EventLoggerFileBasedTest {

    private static final Path EVENTS = Paths.get("data", "events.txt");
    @TempDir
    Path tmp;

    private Path backup;

    @BeforeEach
    void beforeEach() throws Exception {
        if (Files.exists(EVENTS)) {
            Files.createDirectories(tmp);
            backup = tmp.resolve("events_backup.txt");
            Files.move(EVENTS, backup, StandardCopyOption.REPLACE_EXISTING);
        } else {
            backup = null;
        }

        Path parent = EVENTS.getParent();
        if (parent != null && Files.notExists(parent)) {
            Files.createDirectories(parent);
        }

        if (Files.notExists(EVENTS)) {
            Files.createFile(EVENTS);
        } else {
            Files.write(EVENTS, List.of(), StandardCharsets.UTF_8);
        }
    }

    @AfterEach
    void afterEach() throws Exception {
        try {
            if (Files.exists(EVENTS)) {
                Files.delete(EVENTS);
            }
            Path parent = EVENTS.getParent();
            if (parent != null && Files.exists(parent) && Files.list(parent).findAny().isEmpty()) {
                Files.delete(parent);
            }
        } catch (Exception ignored) {
// помилки при очистці не стосуються лоіки тесту
        }

        if (backup != null && Files.exists(backup)) {
            Path parent = EVENTS.getParent();
            if (parent != null && Files.notExists(parent)) {
                Files.createDirectories(parent);
            }
            Files.move(backup, EVENTS, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Object callPrivate(String methodName, Class<?>[] paramTypes, Object... args) throws Exception {
        Class<?> clazz = Class.forName("logger.EventLogger");
        Method m = clazz.getDeclaredMethod(methodName, paramTypes);
        m.setAccessible(true);
        return m.invoke(null, args);
    }

    private static Object createEventInstance(LocalDateTime dt, String desc, String originalLine) throws Exception {
        Class<?> evClass = Class.forName("logger.EventLogger$Event");
        Constructor<?> ctor = evClass.getDeclaredConstructor(LocalDateTime.class, String.class, String.class);
        ctor.setAccessible(true);
        return ctor.newInstance(dt, desc, originalLine);
    }

    @Test
    @DisplayName("ensureFileExists creates missing parent directory and file")
    void ensureFileExists_createsDirAndFile() throws Exception {
        Path parent = EVENTS.getParent();
        if (Files.exists(EVENTS)) Files.delete(EVENTS);
        if (parent != null && Files.exists(parent)) {
            try {
                if (Files.list(parent).findAny().isEmpty()) Files.delete(parent);
            } catch (Exception ignored) {}
        }

        callPrivate("ensureFileExists", new Class<?>[0]);

        assertTrue(Files.exists(parent) && Files.isDirectory(parent), "Parent directory should be created");
        assertTrue(Files.exists(EVENTS) && Files.isRegularFile(EVENTS), "Events file should be created");
    }

    @Test
    @DisplayName("writeEvent writes a line to file and returns Event object")
    void writeEvent_writesLineAndReturnsEvent() throws Exception {
        Files.write(EVENTS, List.of(), StandardCharsets.UTF_8);

        String description = "Test description";

        Object returnedEvent = callPrivate("writeEvent", new Class<?>[]{String.class}, description);

        List<String> lines = Files.readAllLines(EVENTS, StandardCharsets.UTF_8);
        assertEquals(1, lines.size(), "Should have one line written");
        String fileLine = lines.get(0);
        assertTrue(fileLine.endsWith(" - " + description), "Line should end with ' - description'");

        Class<?> evClass = Class.forName("logger.EventLogger$Event");
        Field dateField = evClass.getDeclaredField("date");
        Field descField = evClass.getDeclaredField("description");
        Field origLineField = evClass.getDeclaredField("originalLine");
        dateField.setAccessible(true);
        descField.setAccessible(true);
        origLineField.setAccessible(true);

        assertEquals(description, descField.get(returnedEvent));
        assertEquals(fileLine, origLineField.get(returnedEvent));
        assertNotNull(dateField.get(returnedEvent));
    }

    @Test
    @DisplayName("readEvents parses file lines and sorts events")
    void readEvents_readsAndParses() throws Exception {
        String l1 = "2025-11-23 10:00 - early";
        String blank = "";
        String bad = "not-a-valid-line";
        String l2 = "2025-11-23 12:00 - later";
        String l3 = "2024-01-01 00:00 - old";

        Files.write(EVENTS, List.of(l1, blank, bad, l2, l3), StandardCharsets.UTF_8);

        @SuppressWarnings("unchecked")
        List<?> events = (List<?>) callPrivate("readEvents", new Class<?>[0]);

        assertEquals(3, events.size());

        Class<?> evClass = Class.forName("logger.EventLogger$Event");
        Field dateField = evClass.getDeclaredField("date");
        dateField.setAccessible(true);

        Object e0 = events.get(0);
        Object e1 = events.get(1);
        Object e2 = events.get(2);

        assertTrue(((LocalDateTime) dateField.get(e0)).isBefore((LocalDateTime) dateField.get(e1))
                || ((LocalDateTime) dateField.get(e0)).equals((LocalDateTime) dateField.get(e1)));
        assertTrue(((LocalDateTime) dateField.get(e1)).isBefore((LocalDateTime) dateField.get(e2))
                || ((LocalDateTime) dateField.get(e1)).equals((LocalDateTime) dateField.get(e2)));
    }

    @Test
    @DisplayName("saveAllEvents writes originalLine values to file")
    void saveAllEvents_writesLines() throws Exception {
        Object ev1 = createEventInstance(LocalDateTime.of(2025, 11, 23, 10, 0), "a", "2025-11-23 10:00 - a");
        Object ev2 = createEventInstance(LocalDateTime.of(2025, 11, 23, 12, 0), "b", "2025-11-23 12:00 - b");

        List<Object> list = List.of(ev1, ev2);

        callPrivate("saveAllEvents", new Class<?>[]{List.class}, list);


        List<String> lines = Files.readAllLines(EVENTS, StandardCharsets.UTF_8);
        assertEquals(2, lines.size());
        assertEquals("2025-11-23 10:00 - a", lines.get(0));
        assertEquals("2025-11-23 12:00 - b", lines.get(1));
    }

    @Test
    @DisplayName("deleteEventsByDate removes matching events and returns removed count")
    void deleteEventsByDate_removesMatching() throws Exception {
        Object a = createEventInstance(LocalDateTime.of(2025, 11, 23, 10, 0), "a", "2025-11-23 10:00 - a");
        Object b = createEventInstance(LocalDateTime.of(2025, 11, 23, 12, 0), "b", "2025-11-23 12:00 - b");
        Object c = createEventInstance(LocalDateTime.of(2024, 1, 1, 0, 0), "c", "2024-01-01 00:00 - c");

        List<Object> events = new java.util.ArrayList<>();
        events.add(a);
        events.add(b);
        events.add(c);

        Object removedObj = callPrivate("deleteEventsByDate", new Class<?>[]{List.class, LocalDate.class}, events, LocalDate.of(2025, 11, 23));
        int removed = (int) removedObj;

        assertEquals(2, removed);
        assertEquals(1, events.size());

        Class<?> evClass = Class.forName("logger.EventLogger$Event");
        Field dateField = evClass.getDeclaredField("date");
        dateField.setAccessible(true);
        LocalDateTime remaining = (LocalDateTime) dateField.get(events.get(0));
        assertEquals(LocalDate.of(2024, 1, 1), remaining.toLocalDate());
    }

    @Test
    @DisplayName("showAllEvents prints no-events and prints lines when present")
    void showAllEvents_prints() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        PrintStream ps = new PrintStream(baos, true, StandardCharsets.UTF_8.name());
        PrintStream original = System.out;
        System.setOut(ps);

        try {
            callPrivate("showAllEvents", new Class<?>[]{List.class}, Collections.emptyList());
            String out1 = baos.toString(StandardCharsets.UTF_8.name());
            assertTrue(out1.contains("There are no events"));

            baos.reset();

            Object ev = createEventInstance(LocalDateTime.of(2025, 11, 23, 10, 0), "d", "2025-11-23 10:00 - d");
            callPrivate("showAllEvents", new Class<?>[]{List.class}, List.of(ev));
            String out2 = baos.toString(StandardCharsets.UTF_8.name());
            assertTrue(out2.contains("All events:"));
            assertTrue(out2.contains("2025-11-23 10:00 - d"));
        } finally {
            System.setOut(original);
        }
    }

    @Test
    @DisplayName("showEventsForDate prints events for given date or not found")
    void showEventsForDate_prints() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        PrintStream ps = new PrintStream(baos, true, StandardCharsets.UTF_8.name());
        PrintStream original = System.out;
        System.setOut(ps);

        try {
            Object ev1 = createEventInstance(LocalDateTime.of(2025, 11, 23, 10, 0), "d", "2025-11-23 10:00 - d");
            Object ev2 = createEventInstance(LocalDateTime.of(2025, 11, 24, 10, 0), "e", "2025-11-24 10:00 - e");

            callPrivate("showEventsForDate", new Class<?>[]{List.class, LocalDate.class}, List.of(ev1, ev2), LocalDate.of(2025, 11, 23));
            String out1 = baos.toString(StandardCharsets.UTF_8.name());
            assertTrue(out1.contains("Events on 2025-11-23:"));
            assertTrue(out1.contains("2025-11-23 10:00 - d"));

            baos.reset();

            callPrivate("showEventsForDate", new Class<?>[]{List.class, LocalDate.class}, List.of(ev1, ev2), LocalDate.of(2020, 1, 1));
            String out2 = baos.toString(StandardCharsets.UTF_8.name());
            assertTrue(out2.contains("No events on 2020-01-01 found"));
        } finally {
            System.setOut(original);
        }
    }
}
