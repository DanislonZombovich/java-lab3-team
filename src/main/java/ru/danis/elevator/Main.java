package ru.danis.elevator;

import ru.danis.elevator.engine.BuildingSimulation;
import ru.danis.elevator.engine.OptimalLookDispatcher;
import ru.danis.elevator.model.SimulationConfig;
import ru.danis.elevator.report.ConsoleTraceListener;
import ru.danis.elevator.report.SimulationMetrics;
import ru.danis.elevator.report.SimulationReport;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Scanner;

public final class Main {

    public record CliOptions(
            SimulationConfig config,
            boolean trace,
            Path reportPath,
            boolean helpRequested,
            boolean interactive
    ) {
    }

    public static void main(String[] args) throws Exception {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));
        CliOptions options;
        try {
            options = parseArgs(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Ошибка параметров: " + e.getMessage());
            printUsage();
            return;
        }

        if (options.helpRequested()) {
            printUsage();
            return;
        }

        SimulationConfig config = options.config();
        boolean trace = options.trace();
        if (options.interactive()) {
            try {
                InteractiveInput input = readInteractiveInput();
                config = input.config();
                trace = input.trace();
            } catch (IllegalArgumentException e) {
                System.err.println("Ошибка параметров: " + e.getMessage());
                return;
            }
        }

        SimulationMetrics metrics = new SimulationMetrics();
        ConsoleTraceListener listener = new ConsoleTraceListener(System.out, trace, metrics);
        BuildingSimulation simulation = new BuildingSimulation(config, new OptimalLookDispatcher(), listener);

        BuildingSimulation.SimulationResult result = simulation.runSimulation();
        SimulationMetrics.Summary summary = metrics.summarize(result);
        SimulationReport report = new SimulationReport();

        System.out.println(report.format(summary));
        if (options.reportPath() != null) {
            try {
                report.writeToFile(options.reportPath(), summary);
                System.out.println("Отчёт сохранён в файл: " + options.reportPath().toAbsolutePath());
            } catch (IOException e) {
                System.err.println("Не удалось сохранить отчёт: " + e.getMessage());
            }
        }
    }

    public static CliOptions parseArgs(String[] args) {
        if (args == null || args.length == 0) {
            return new CliOptions(SimulationConfig.builder().build(), false, null, false, true);
        }

        int floors = 12;
        int elevators = 3;
        String capacitiesRaw = null;
        int passengers = 35;
        long minInterval = 60;
        long maxInterval = 220;
        int minWeight = 50;
        int maxWeight = 110;
        long travelMs = 80;
        long doorMs = 60;
        long seed = 42L;
        boolean trace = false;
        Path reportPath = null;
        boolean help = false;
        boolean interactive = false;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--help", "-h" -> help = true;
                case "--interactive", "-i" -> interactive = true;
                case "--trace" -> trace = true;
                case "--floors" -> floors = Integer.parseInt(requireValue(args, ++i, arg));
                case "--elevators" -> elevators = Integer.parseInt(requireValue(args, ++i, arg));
                case "--capacities" -> capacitiesRaw = requireValue(args, ++i, arg);
                case "--passengers" -> passengers = Integer.parseInt(requireValue(args, ++i, arg));
                case "--min-interval" -> minInterval = Long.parseLong(requireValue(args, ++i, arg));
                case "--max-interval" -> maxInterval = Long.parseLong(requireValue(args, ++i, arg));
                case "--min-weight" -> minWeight = Integer.parseInt(requireValue(args, ++i, arg));
                case "--max-weight" -> maxWeight = Integer.parseInt(requireValue(args, ++i, arg));
                case "--travel-ms" -> travelMs = Long.parseLong(requireValue(args, ++i, arg));
                case "--door-ms" -> doorMs = Long.parseLong(requireValue(args, ++i, arg));
                case "--seed" -> seed = Long.parseLong(requireValue(args, ++i, arg));
                case "--report" -> reportPath = Path.of(requireValue(args, ++i, arg));
                default -> throw new IllegalArgumentException("Unknown argument: " + arg);
            }
        }

        List<Integer> capacities = parseCapacities(capacitiesRaw, elevators, 630);
        SimulationConfig config = SimulationConfig.builder()
                .floors(floors)
                .elevatorCount(elevators)
                .elevatorCapacitiesKg(capacities)
                .totalPassengers(passengers)
                .arrivalIntervalMs(minInterval, maxInterval)
                .passengerWeightKg(minWeight, maxWeight)
                .floorTravelTimeMs(travelMs)
                .doorOperationTimeMs(doorMs)
                .randomSeed(seed)
                .build();

        return new CliOptions(config, trace, reportPath, help, interactive);
    }

    public static List<Integer> parseCapacities(String raw, int elevatorCount, int defaultCapacity) {
        if (raw == null || raw.isBlank()) {
            return Collections.nCopies(elevatorCount, defaultCapacity);
        }
        String[] parts = raw.split(",", -1);
        if (parts.length == 1) {
            int single = Integer.parseInt(parts[0].trim());
            return Collections.nCopies(elevatorCount, single);
        }
        List<Integer> list = new ArrayList<>(parts.length);
        for (String part : parts) {
            list.add(Integer.parseInt(part.trim()));
        }
        return list;
    }

    private static String requireValue(String[] args, int index, String flag) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Missing value for " + flag);
        }
        return args[index];
    }

    private static InteractiveInput readInteractiveInput() {
        Scanner scanner = new Scanner(System.in, StandardCharsets.UTF_8);
        System.out.println("=== Симуляция многопоточной работы лифтов ===");
        int floors = promptInt(scanner, "Количество этажей (по умолчанию 12): ", 12);
        int elevators = promptInt(scanner, "Количество лифтов (по умолчанию 3): ", 3);
        System.out.print("Грузоподъёмность лифтов в кг (одно число или через запятую, по умолчанию 630): ");
        String capInput = readLine(scanner);
        List<Integer> capacities = parseCapacities(capInput, elevators, 630);
        int passengers = promptInt(scanner, "Количество вызовов (пассажиров, по умолчанию 30): ", 30);
        long minInterval = promptLong(scanner, "Мин. интервал между вызовами, мс (по умолчанию 50): ", 50L);
        long maxInterval = promptLong(scanner, "Макс. интервал между вызовами, мс (по умолчанию 200): ", 200L);
        int minWeight = promptInt(scanner, "Мин. вес пассажира, кг (по умолчанию 50): ", 50);
        int maxWeight = promptInt(scanner, "Макс. вес пассажира, кг (по умолчанию 110): ", 110);
        long travelMs = promptLong(scanner, "Время проезда 1 этажа, мс (по умолчанию 70): ", 70L);
        long doorMs = promptLong(scanner, "Время открытия/закрытия дверей, мс (по умолчанию 50): ", 50L);
        System.out.print("Включить пошаговую трассировку событий? (y/n, по умолчанию y): ");
        String traceStr = readLine(scanner).toLowerCase();
        boolean trace = traceStr.isEmpty()
                || traceStr.equals("y")
                || traceStr.equals("yes")
                || traceStr.equals("д")
                || traceStr.equals("да");

        SimulationConfig cfg = SimulationConfig.builder()
                .floors(floors)
                .elevatorCount(elevators)
                .elevatorCapacitiesKg(capacities)
                .totalPassengers(passengers)
                .arrivalIntervalMs(minInterval, maxInterval)
                .passengerWeightKg(minWeight, maxWeight)
                .floorTravelTimeMs(travelMs)
                .doorOperationTimeMs(doorMs)
                .randomSeed(System.currentTimeMillis())
                .build();
        return new InteractiveInput(cfg, trace);
    }

    private static String readLine(Scanner scanner) {
        if (!scanner.hasNextLine()) {
            throw new IllegalArgumentException("Ввод параметров прерван");
        }
        String line = scanner.nextLine().trim();
        if (line.startsWith("\uFEFF")) {
            line = line.substring(1).trim();
        }
        return line;
    }

    private static int promptInt(Scanner scanner, String label, int fallback) {
        System.out.print(label);
        String line = readLine(scanner);
        return line.isEmpty() ? fallback : Integer.parseInt(line);
    }

    private static long promptLong(Scanner scanner, String label, long fallback) {
        System.out.print(label);
        String line = readLine(scanner);
        return line.isEmpty() ? fallback : Long.parseLong(line);
    }

    private static void printUsage() {
        System.out.println("""
                Использование: java -jar elevator-simulation.jar [опции]
                  --floors <n>          Количество этажей (>= 2)
                  --elevators <n>       Количество лифтов (>= 1)
                  --capacities <list>   Грузоподъёмность в кг (напр. 630 или 450,630,800)
                  --passengers <n>      Число генерируемых вызовов
                  --min-interval <ms>   Мин. интервал появления вызовов (мс)
                  --max-interval <ms>   Макс. интервал появления вызовов (мс)
                  --min-weight <kg>     Мин. вес пассажира (кг)
                  --max-weight <kg>     Макс. вес пассажира (кг)
                  --travel-ms <ms>      Время движения на 1 этаж (мс)
                  --door-ms <ms>        Время цикла дверей (мс)
                  --seed <n>            Seed генератора случайных чисел
                  --trace               Печать событий в реальном времени
                  --report <path>       Сохранить итоговый отчёт в файл
                  --interactive, -i     Интерактивный ввод параметров
                  --help, -h            Показать справку
                """);
    }

    private record InteractiveInput(SimulationConfig config, boolean trace) {
    }
}
