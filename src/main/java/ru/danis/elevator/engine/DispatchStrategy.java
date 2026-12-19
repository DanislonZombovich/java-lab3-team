package ru.danis.elevator.engine;

import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.PassengerRequest;
import ru.danis.elevator.model.SimulationConfig;

import java.util.List;

public interface DispatchStrategy {
    record DispatchDecision(int elevatorId, double estimatedEtaMs) {
        public boolean isValid() {
            return elevatorId > 0;
        }
    }

    DispatchDecision selectElevator(
            PassengerRequest request,
            List<ElevatorSnapshot> snapshots,
            SimulationConfig config
    );
}
