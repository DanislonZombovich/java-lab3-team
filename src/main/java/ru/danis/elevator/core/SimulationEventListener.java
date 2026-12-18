package ru.danis.elevator.core;

import ru.danis.elevator.model.Direction;
import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.PassengerRequest;
import ru.danis.elevator.model.SimulationConfig;

import java.util.List;

public interface SimulationEventListener {
    default void onSimulationStarted(SimulationConfig config) {
    }

    default void onCallCreated(PassengerRequest request) {
    }

    default void onCallAssigned(PassengerRequest request, int elevatorId, double estimatedEtaMs) {
    }

    default void onElevatorMoved(int elevatorId, int fromFloor, int toFloor, Direction direction) {
    }

    default void onDoorsOpened(int elevatorId, int floor, int passengersInCabin, int currentWeightKg, int maxWeightKg) {
    }

    default void onPassengerAlighted(int elevatorId, PassengerRequest request, int floor) {
    }

    default void onPassengerBoarded(int elevatorId, PassengerRequest request, int floor, int newWeightKg, int maxWeightKg) {
    }

    default void onOverloadPrevented(int elevatorId, PassengerRequest request, int floor, int currentWeightKg, int maxWeightKg) {
    }

    default void onDoorsClosed(int elevatorId, int floor, int passengersInCabin, int currentWeightKg, int maxWeightKg) {
    }

    default void onElevatorIdle(int elevatorId, int floor) {
    }

    default void onRequestRejectedOverweight(PassengerRequest request) {
    }

    default void onSimulationFinished(List<ElevatorSnapshot> finalSnapshots) {
    }
}
