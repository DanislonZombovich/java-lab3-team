package ru.danis.elevator.report;

import ru.danis.elevator.core.SimulationEventListener;
import ru.danis.elevator.engine.BuildingSimulation;
import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.PassengerRequest;
import ru.danis.elevator.model.SimulationConfig;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;

public final class SimulationMetrics implements SimulationEventListener {
    private final LongAdder callsCreated = new LongAdder();
    private final LongAdder callsAssigned = new LongAdder();
    private final LongAdder passengersBoarded = new LongAdder();
    private final LongAdder passengersAlighted = new LongAdder();
    private final LongAdder overloadPrevented = new LongAdder();
    private final LongAdder rejectedOverweight = new LongAdder();

    @Override
    public void onCallCreated(PassengerRequest request) {
        callsCreated.increment();
    }

    @Override
    public void onCallAssigned(PassengerRequest request, int elevatorId, double estimatedEtaMs) {
        callsAssigned.increment();
    }

    @Override
    public void onPassengerBoarded(int elevatorId, PassengerRequest request, int floor, int newWeightKg, int maxWeightKg) {
        passengersBoarded.increment();
    }

    @Override
    public void onPassengerAlighted(int elevatorId, PassengerRequest request, int floor) {
        passengersAlighted.increment();
    }

    @Override
    public void onOverloadPrevented(int elevatorId, PassengerRequest request, int floor, int currentWeightKg, int maxWeightKg) {
        overloadPrevented.increment();
    }

    @Override
    public void onRequestRejectedOverweight(PassengerRequest request) {
        rejectedOverweight.increment();
    }

    public Summary summarize(BuildingSimulation.SimulationResult result) {
        List<PassengerRequest> delivered = result.requests().stream()
                .filter(r -> r.getStatus() == PassengerRequest.Status.DELIVERED)
                .toList();
        long permanentlyRejected = result.requests().stream()
                .filter(r -> r.getStatus() == PassengerRequest.Status.REJECTED_OVERWEIGHT)
                .count();

        double[] waitTimes = delivered.stream()
                .mapToDouble(PassengerRequest::getWaitTimeMs)
                .sorted()
                .toArray();
        double[] rideTimes = delivered.stream()
                .mapToDouble(PassengerRequest::getRideTimeMs)
                .sorted()
                .toArray();
        double[] totalTimes = delivered.stream()
                .mapToDouble(PassengerRequest::getTotalTimeMs)
                .sorted()
                .toArray();

        double minWait = waitTimes.length == 0 ? 0.0 : waitTimes[0];
        double avgWait = average(waitTimes);
        double p95Wait = percentile(waitTimes, 0.95);
        double maxWait = waitTimes.length == 0 ? 0.0 : waitTimes[waitTimes.length - 1];

        double avgRide = average(rideTimes);
        double maxRide = rideTimes.length == 0 ? 0.0 : rideTimes[rideTimes.length - 1];
        double avgTotal = average(totalTimes);

        long totalFloors = result.elevatorSnapshots().stream()
                .mapToLong(ElevatorSnapshot::floorsTraveled)
                .sum();
        long totalDoorCycles = result.elevatorSnapshots().stream()
                .mapToLong(ElevatorSnapshot::doorCycles)
                .sum();
        long totalOverloads = result.elevatorSnapshots().stream()
                .mapToLong(ElevatorSnapshot::overloadEvents)
                .sum();

        return new Summary(
                result.config(),
                result.requests().size(),
                delivered.size(),
                permanentlyRejected,
                minWait,
                avgWait,
                p95Wait,
                maxWait,
                avgRide,
                maxRide,
                avgTotal,
                totalOverloads,
                totalFloors,
                totalDoorCycles,
                result.totalDurationMs(),
                result.elevatorSnapshots(),
                callsAssigned.sum()
        );
    }

    private double average(double[] values) {
        if (values.length == 0) {
            return 0.0;
        }
        return Arrays.stream(values).average().orElse(0.0);
    }

    private double percentile(double[] sortedValues, double p) {
        if (sortedValues.length == 0) {
            return 0.0;
        }
        int idx = (int) Math.ceil(p * sortedValues.length) - 1;
        idx = Math.max(0, Math.min(idx, sortedValues.length - 1));
        return sortedValues[idx];
    }

    public record Summary(
            SimulationConfig config,
            int totalRequests,
            int deliveredCount,
            long rejectedOverweightCount,
            double minWaitMs,
            double avgWaitMs,
            double p95WaitMs,
            double maxWaitMs,
            double avgRideMs,
            double maxRideMs,
            double avgTotalMs,
            long overloadEventsTotal,
            long totalFloorsTraveled,
            long totalDoorCycles,
            double simulationDurationMs,
            List<ElevatorSnapshot> elevatorSnapshots,
            long dispatchAssignments
    ) {
    }
}
