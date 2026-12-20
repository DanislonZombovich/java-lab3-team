package ru.danis.elevator.report;

import ru.danis.elevator.core.SimulationEventListener;
import ru.danis.elevator.engine.BuildingSimulation;
import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.PassengerRequest;
import ru.danis.elevator.model.SimulationConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;

public final class SimulationMetrics implements SimulationEventListener {
    private final LongAdder callsAssigned = new LongAdder();

    @Override
    public void onCallAssigned(PassengerRequest request, int elevatorId, double estimatedEtaMs) {
        callsAssigned.increment();
    }

    public Summary summarize(BuildingSimulation.SimulationResult result) {
        List<PassengerRequest> delivered = new ArrayList<>();
        long permanentlyRejected = 0L;
        for (PassengerRequest request : result.requests()) {
            PassengerRequest.Status status = request.getStatus();
            if (status == PassengerRequest.Status.DELIVERED) {
                delivered.add(request);
            } else if (status == PassengerRequest.Status.REJECTED_OVERWEIGHT) {
                permanentlyRejected++;
            }
        }

        int deliveredCount = delivered.size();
        double[] waitTimes = new double[deliveredCount];
        double[] rideTimes = new double[deliveredCount];
        double[] totalTimes = new double[deliveredCount];
        for (int i = 0; i < deliveredCount; i++) {
            PassengerRequest request = delivered.get(i);
            waitTimes[i] = request.getWaitTimeMs();
            rideTimes[i] = request.getRideTimeMs();
            totalTimes[i] = request.getTotalTimeMs();
        }
        Arrays.sort(waitTimes);
        Arrays.sort(rideTimes);
        Arrays.sort(totalTimes);

        double minWait = waitTimes.length == 0 ? 0.0 : waitTimes[0];
        double avgWait = average(waitTimes);
        double p95Wait = percentile(waitTimes, 0.95);
        double maxWait = waitTimes.length == 0 ? 0.0 : waitTimes[waitTimes.length - 1];

        double avgRide = average(rideTimes);
        double maxRide = rideTimes.length == 0 ? 0.0 : rideTimes[rideTimes.length - 1];
        double avgTotal = average(totalTimes);

        long totalFloors = 0L;
        long totalDoorCycles = 0L;
        long totalOverloads = 0L;
        for (ElevatorSnapshot snapshot : result.elevatorSnapshots()) {
            totalFloors += snapshot.floorsTraveled();
            totalDoorCycles += snapshot.doorCycles();
            totalOverloads += snapshot.overloadEvents();
        }

        return new Summary(
                result.config(),
                result.requests().size(),
                deliveredCount,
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
        double sum = 0.0;
        for (double value : values) {
            sum += value;
        }
        return sum / values.length;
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
