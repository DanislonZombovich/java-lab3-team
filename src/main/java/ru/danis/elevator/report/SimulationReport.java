package ru.danis.elevator.report;

import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.SimulationConfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class SimulationReport {

    public String format(SimulationMetrics.Summary summary) {
        SimulationConfig cfg = summary.config();
        StringBuilder sb = new StringBuilder();

        sb.append("====================================================================\n");
        sb.append("                 ИТОГОВЫЙ ОТЧЁТ СИМУЛЯЦИИ ЛИФТОВ                  \n");
        sb.append("====================================================================\n");
        sb.append(String.format(Locale.US, "Этажей в здании:            %d%n", cfg.getFloors()));
        sb.append(String.format(Locale.US, "Количество лифтов:          %d%n", cfg.getElevatorCount()));
        sb.append(String.format(Locale.US, "Грузоподъёмность (кг):      %s%n", cfg.getElevatorCapacitiesKg()));
        sb.append(String.format(Locale.US, "Интервал вызовов (мс):      %d..%d%n",
                cfg.getMinArrivalIntervalMs(), cfg.getMaxArrivalIntervalMs()));
        sb.append(String.format(Locale.US, "Вес пассажиров (кг):        %d..%d%n",
                cfg.getMinPassengerWeightKg(), cfg.getMaxPassengerWeightKg()));
        sb.append(String.format(Locale.US, "Общее время симуляции:      %.2f мс%n", summary.simulationDurationMs()));
        sb.append("\n");

        sb.append("--- Статистика обслуживания вызовов --------------------------------\n");
        sb.append(String.format(Locale.US, "Всего вызовов:              %d%n", summary.totalRequests()));
        sb.append(String.format(Locale.US, "Доставлено пассажиров:      %d%n", summary.deliveredCount()));
        sb.append(String.format(Locale.US, "Отклонено (сверх макс.веса): %d%n", summary.rejectedOverweightCount()));
        sb.append(String.format(Locale.US, "Назначений диспетчера:      %d%n", summary.dispatchAssignments()));
        sb.append(String.format(Locale.US, "Предотвращено перегрузов:   %d%n", summary.overloadEventsTotal()));
        sb.append(String.format(Locale.US, "Ожидание (мин / ср / p95 / макс): %.2f / %.2f / %.2f / %.2f мс%n",
                summary.minWaitMs(), summary.avgWaitMs(), summary.p95WaitMs(), summary.maxWaitMs()));
        sb.append(String.format(Locale.US, "Поездка  (ср / макс):       %.2f / %.2f мс%n",
                summary.avgRideMs(), summary.maxRideMs()));
        sb.append(String.format(Locale.US, "Полное время в системе (ср): %.2f мс%n", summary.avgTotalMs()));
        sb.append("\n");

        sb.append("--- Загрузка по каждому лифту --------------------------------------\n");
        sb.append(String.format("%-6s %-10s %-11s %-10s %-10s %-10s %-8s%n",
                "Лифт", "Макс.кг", "Пассажиры", "Доля,%", "Этажи", "Двери", "Перегрузы"));
        long totalCarried = Math.max(1L, summary.deliveredCount());
        for (ElevatorSnapshot snap : summary.elevatorSnapshots()) {
            double share = (snap.passengersCarried() * 100.0) / totalCarried;
            sb.append(String.format(Locale.US,
                    "#%-5d %-10d %-11d %-10.1f %-10d %-10d %-8d%n",
                    snap.elevatorId(),
                    snap.maxWeightKg(),
                    snap.passengersCarried(),
                    share,
                    snap.floorsTraveled(),
                    snap.doorCycles(),
                    snap.overloadEvents()));
        }
        sb.append("--------------------------------------------------------------------\n");
        sb.append(String.format(Locale.US, "Суммарно пройдено этажей: %d | Циклов дверей: %d%n",
                summary.totalFloorsTraveled(), summary.totalDoorCycles()));
        sb.append("====================================================================\n");

        return sb.toString();
    }

    public void writeToFile(Path path, SimulationMetrics.Summary summary) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(path, format(summary), StandardCharsets.UTF_8);
    }
}
