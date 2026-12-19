package ru.danis.elevator.report;

import ru.danis.elevator.core.SimulationEventListener;
import ru.danis.elevator.model.Direction;
import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.PassengerRequest;
import ru.danis.elevator.model.SimulationConfig;

import java.io.PrintStream;
import java.util.List;
import java.util.Locale;

public final class ConsoleTraceListener implements SimulationEventListener {
    private final PrintStream out;
    private final boolean enabled;
    private final SimulationEventListener delegate;
    private final long startNanos = System.nanoTime();

    public ConsoleTraceListener(PrintStream out, boolean enabled, SimulationEventListener delegate) {
        this.out = out;
        this.enabled = enabled;
        this.delegate = delegate;
    }

    private void log(String message) {
        if (!enabled) {
            return;
        }
        double elapsedSec = (System.nanoTime() - startNanos) / 1_000_000_000.0;
        synchronized (out) {
            out.printf(Locale.US, "[+%06.3fs] [%s] %s%n",
                    elapsedSec, Thread.currentThread().getName(), message);
        }
    }

    @Override
    public void onSimulationStarted(SimulationConfig config) {
        if (delegate != null) {
            delegate.onSimulationStarted(config);
        }
        log(String.format("Старт симуляции: этажей=%d, лифтов=%d, грузоподъёмность=%s, вызовов=%d",
                config.getFloors(), config.getElevatorCount(),
                config.getElevatorCapacitiesKg(), config.getTotalPassengers()));
    }

    @Override
    public void onCallCreated(PassengerRequest request) {
        if (delegate != null) {
            delegate.onCallCreated(request);
        }
        log(String.format("Новый вызов: Пассажир#%d (%d -> %d, %s, %d кг)",
                request.getId(), request.getSourceFloor(), request.getTargetFloor(),
                request.getDirection(), request.getWeightKg()));
    }

    @Override
    public void onCallAssigned(PassengerRequest request, int elevatorId, double estimatedEtaMs) {
        if (delegate != null) {
            delegate.onCallAssigned(request, elevatorId, estimatedEtaMs);
        }
        log(String.format(Locale.US, "Диспетчер: Пассажир#%d назначен -> Лифт#%d (ETA=%.1f мс)",
                request.getId(), elevatorId, estimatedEtaMs));
    }

    @Override
    public void onElevatorMoved(int elevatorId, int fromFloor, int toFloor, Direction direction) {
        if (delegate != null) {
            delegate.onElevatorMoved(elevatorId, fromFloor, toFloor, direction);
        }
        log(String.format("Лифт#%d: движение %d -> %d (%s)", elevatorId, fromFloor, toFloor, direction));
    }

    @Override
    public void onDoorsOpened(int elevatorId, int floor, int passengersInCabin, int currentWeightKg, int maxWeightKg) {
        if (delegate != null) {
            delegate.onDoorsOpened(elevatorId, floor, passengersInCabin, currentWeightKg, maxWeightKg);
        }
        log(String.format("Лифт#%d: двери открыты на этаже %d (в кабине=%d, вес=%d/%d кг)",
                elevatorId, floor, passengersInCabin, currentWeightKg, maxWeightKg));
    }

    @Override
    public void onPassengerAlighted(int elevatorId, PassengerRequest request, int floor) {
        if (delegate != null) {
            delegate.onPassengerAlighted(elevatorId, request, floor);
        }
        log(String.format("Лифт#%d: Пассажир#%d вышел на этаже %d", elevatorId, request.getId(), floor));
    }

    @Override
    public void onPassengerBoarded(int elevatorId, PassengerRequest request, int floor, int newWeightKg, int maxWeightKg) {
        if (delegate != null) {
            delegate.onPassengerBoarded(elevatorId, request, floor, newWeightKg, maxWeightKg);
        }
        log(String.format("Лифт#%d: Пассажир#%d вошёл на этаже %d -> цель %d (вес=%d/%d кг)",
                elevatorId, request.getId(), floor, request.getTargetFloor(), newWeightKg, maxWeightKg));
    }

    @Override
    public void onOverloadPrevented(int elevatorId, PassengerRequest request, int floor, int currentWeightKg, int maxWeightKg) {
        if (delegate != null) {
            delegate.onOverloadPrevented(elevatorId, request, floor, currentWeightKg, maxWeightKg);
        }
        log(String.format("Лифт#%d: ПЕРЕГРУЗ на этаже %d! Пассажир#%d (%d кг) не поместился (%d/%d кг)",
                elevatorId, floor, request.getId(), request.getWeightKg(), currentWeightKg, maxWeightKg));
    }

    @Override
    public void onDoorsClosed(int elevatorId, int floor, int passengersInCabin, int currentWeightKg, int maxWeightKg) {
        if (delegate != null) {
            delegate.onDoorsClosed(elevatorId, floor, passengersInCabin, currentWeightKg, maxWeightKg);
        }
        log(String.format("Лифт#%d: двери закрыты на этаже %d (в кабине=%d, вес=%d/%d кг)",
                elevatorId, floor, passengersInCabin, currentWeightKg, maxWeightKg));
    }

    @Override
    public void onRequestRejectedOverweight(PassengerRequest request) {
        if (delegate != null) {
            delegate.onRequestRejectedOverweight(request);
        }
        log(String.format("Пассажир#%d (%d кг) превышает макс. грузоподъёмность всех лифтов и отклонён",
                request.getId(), request.getWeightKg()));
    }

    @Override
    public void onSimulationFinished(List<ElevatorSnapshot> finalSnapshots) {
        if (delegate != null) {
            delegate.onSimulationFinished(finalSnapshots);
        }
        log("Симуляция завершена, все потоки лифтов остановлены.");
    }
}
