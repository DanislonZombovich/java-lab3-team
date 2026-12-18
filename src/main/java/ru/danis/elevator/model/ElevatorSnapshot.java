package ru.danis.elevator.model;

import java.util.Set;
import java.util.TreeSet;

public record ElevatorSnapshot(
        int elevatorId,
        int currentFloor,
        Direction direction,
        ElevatorState state,
        int currentWeightKg,
        int maxWeightKg,
        int passengerCount,
        Set<Integer> pickupStops,
        Set<Integer> destinationStops,
        long floorsTraveled,
        long passengersCarried,
        long overloadEvents,
        long doorCycles
) {
    public ElevatorSnapshot {
        pickupStops = Set.copyOf(pickupStops);
        destinationStops = Set.copyOf(destinationStops);
    }

    public Set<Integer> allPlannedStops() {
        Set<Integer> all = new TreeSet<>(pickupStops);
        all.addAll(destinationStops);
        return Set.copyOf(all);
    }

    public int remainingCapacityKg() {
        return Math.max(0, maxWeightKg - currentWeightKg);
    }

    public double loadRatio() {
        if (maxWeightKg <= 0) {
            return 0.0;
        }
        return (double) currentWeightKg / maxWeightKg;
    }
}
