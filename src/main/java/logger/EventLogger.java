package logger;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

public class EventLogger {

    private static final Path EVENTS_FILE = Paths.get("data/events.txt");
    private static final DateTimeFormatter DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public static void main(String[] args) {
        ensureFileExists();
        List<Event> events = readEvents();
        startApp(events);
    }

    private static void startApp(List<Event> events) {
        try (Scanner scanner = new Scanner(System.in, StandardCharsets.UTF_8)) {
            int option = -1;

            do {
                printMenu();

                String input = scanner.nextLine().trim();
                if (input.isEmpty()) {
                    System.out.println("Enter number from 0 to 4");
                    continue;
                }

                try {
                    option = Integer.parseInt(input);
                } catch (NumberFormatException e) {
                    System.out.println("Invalid option. Try to write number again");
                    continue;
                }

                switch (option) {
                    case 0 -> System.out.println("Exit...");
                    case 1 -> addEvent(scanner, events);
                    case 2 -> showEventsByDate(scanner, events);
                    case 3 -> showAllEvents(events);
                    case 4 -> deleteEvents(scanner, events);
                    default -> System.out.println("That is not a valid option");
                }

            } while (option != 0);
        }
    }


    private static void printMenu() {
        System.out.println("\n------ MENU ------");
        System.out.println("1 - add event");
        System.out.println("2 - show event by date");
        System.out.println("3 - show all events");
        System.out.println("4 - delete event by date");
        System.out.println("0 - exit");
        System.out.print("Choose an option: ");
    }

    private static void addEvent(Scanner scanner, List<Event> events) {
        System.out.print("Write description of your event: ");
        String description = scanner.nextLine().trim();

        if (description.isEmpty()) {
            System.out.println("description is empty. vent isnt added");
            return;
        }

        Event event = writeEvent(description);
        events.add(event);
        System.out.println("Event is saved");
    }

    private static void showEventsByDate(Scanner scanner, List<Event> events) {
        System.out.print("Enter date in format yyyy-mm-dd: ");
        String input = scanner.nextLine().trim();

        if (input.isEmpty()) {
            System.out.println("Action is canceled");
            return;
        }

        try {
            LocalDate date = LocalDate.parse(input);
            showEventsForDate(events, date);
        } catch (DateTimeParseException e) {
            System.out.println("Invalid date format");
        }
    }

    private static void deleteEvents(Scanner scanner, List<Event> events) {
        System.out.print("Enter date to delete the event (yyyy-mm-dd): ");
        String input = scanner.nextLine().trim();

        if (input.isEmpty()) {
            System.out.println("Action is canceled");
            return;
        }

        try {
            LocalDate date = LocalDate.parse(input);
            int removed = deleteEventsByDate(events, date);

            if (removed > 0) {
                saveAllEvents(events);
                System.out.println("Deleted events: " + removed);
            } else {
                System.out.println("No events on this day found");
            }

        } catch (DateTimeParseException e) {
            System.out.println("Invalid date format");
        }
    }


    private static void ensureFileExists() {
        try {
            Path dir = EVENTS_FILE.getParent();
            if (dir != null && Files.notExists(dir)) {
                Files.createDirectories(dir);
            }
            if (Files.notExists(EVENTS_FILE)) {
                Files.createFile(EVENTS_FILE);
            }
        } catch (IOException e) {
            System.err.println("File creating error: " + e.getMessage());
        }
    }

    private static Event writeEvent(String description) {
        LocalDateTime now = LocalDateTime.now();
        String time = now.format(DATE_TIME_FORMATTER);
        String line = time + " - " + description;

        try (BufferedWriter writer = Files.newBufferedWriter(
                EVENTS_FILE, StandardCharsets.UTF_8,
                StandardOpenOption.APPEND)) {

            writer.write(line);
            writer.newLine();

        } catch (IOException e) {
            System.err.println("Error writing to file: " + e.getMessage());
        }

        return new Event(now, description, line);
    }

    private static List<Event> readEvents() {
        List<Event> events = new ArrayList<>();
        List<String> lines;

        try {
            lines = Files.readAllLines(EVENTS_FILE, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("Reading file error: " + e.getMessage());
            return events;
        }

        for (String line : lines) {
            if (line.isBlank()) continue;
            parseLine(line).ifPresent(events::add);
        }

        events.sort(Comparator.comparing(e -> e.date));
        return events;
    }

    private static Optional<Event> parseLine(String line) {
        String[] parts = line.split(" - ", 2);
        if (parts.length != 2) return Optional.empty();

        try {
            LocalDateTime date = LocalDateTime.parse(parts[0], DATE_TIME_FORMATTER);
            String description = parts[1];
            return Optional.of(new Event(date, description, line));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static void saveAllEvents(List<Event> events) {
        List<String> lines = events.stream()
                .map(e -> e.originalLine)
                .collect(Collectors.toList());

        try {
            Files.write(EVENTS_FILE, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("Saving file error: " + e.getMessage());
        }
    }


    private static void showAllEvents(List<Event> events) {
        if (events.isEmpty()) {
            System.out.println("There are no events");
            return;
        }

        System.out.println("All events:");
        events.forEach(e -> System.out.println(e.originalLine));
    }

    private static void showEventsForDate(List<Event> events, LocalDate date) {
        System.out.println("Events on " + date + ":");

        boolean found = false;
        for (Event e : events) {
            if (e.date.toLocalDate().equals(date)) {
                System.out.println(e.originalLine);
                found = true;
            }
        }

        if (!found) {
            System.out.println("No events on " + date + " found");
        }
    }

    private static int deleteEventsByDate(List<Event> events, LocalDate date) {
        int before = events.size();
        events.removeIf(e -> e.date.toLocalDate().equals(date));
        return before - events.size();
    }


    private static class Event {
        LocalDateTime date;
        String description;
        String originalLine;

        Event(LocalDateTime date, String description, String originalLine) {
            this.date = date;
            this.description = description;
            this.originalLine = originalLine;
        }
    }
}
