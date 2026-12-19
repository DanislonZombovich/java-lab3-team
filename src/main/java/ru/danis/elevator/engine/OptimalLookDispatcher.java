package ru.danis.elevator.engine;

import ru.danis.elevator.model.Direction;
import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.ElevatorState;
import ru.danis.elevator.model.PassengerRequest;
import ru.danis.elevator.model.SimulationConfig;

import java.util.List;
import java.util.Set;

public final class OptimalLookDispatcher implements DispatchStrategy {

    @Override
    public DispatchDecision selectElevator(
            PassengerRequest request,
            List<ElevatorSnapshot> snapshots,
            SimulationConfig config
    ) {
        int bestId = -1;
        double bestScore = Double.POSITIVE_INFINITY;
        double bestEta = Double.POSITIVE_INFINITY;
        int bestStops = Integer.MAX_VALUE;

        for (ElevatorSnapshot snap : snapshots) {
            if (snap.state() == ElevatorState.STOPPED) {
                continue;
            }
            if (snap.maxWeightKg() < request.getWeightKg()) {
                continue;
            }

            double etaMs = estimateArrivalTimeMs(snap, request, config);
            double score = computeTotalScore(snap, request, etaMs, config);
            int stops = snap.allPlannedStops().size();

            if (score < bestScore
                    || (Double.compare(score, bestScore) == 0 && stops < bestStops)
                    || (Double.compare(score, bestScore) == 0 && stops == bestStops && snap.elevatorId() < bestId)) {
                bestScore = score;
                bestEta = etaMs;
                bestId = snap.elevatorId();
                bestStops = stops;
            }
        }

        if (bestId < 0) {
            return new DispatchDecision(-1, Double.POSITIVE_INFINITY);
        }
        return new DispatchDecision(bestId, bestEta);
    }

    public double estimateArrivalTimeMs(
            ElevatorSnapshot snap,
            PassengerRequest request,
            SimulationConfig config
    ) {
        long travelMs = Math.max(1L, config.getFloorTravelTimeMs());
        long doorMs = Math.max(1L, config.getDoorOperationTimeMs());

        int cur = snap.currentFloor();
        if (snap.state() == ElevatorState.MOVING_UP && cur < config.getFloors()) {
            cur += 1;
        } else if (snap.state() == ElevatorState.MOVING_DOWN && cur > 1) {
            cur -= 1;
        }
        int target = request.getSourceFloor();
        Direction dir = snap.direction();
        Direction reqDir = request.getDirection();
        Set<Integer> stops = snap.allPlannedStops();

        long travelFloors;
        long intermediateStops;

        if (dir == Direction.IDLE || stops.isEmpty()) {
            travelFloors = Math.abs(target - cur);
            intermediateStops = 0;
        } else if (dir == Direction.UP) {
            int maxStop = stops.stream().mapToInt(Integer::intValue).max().orElse(cur);
            int minStop = stops.stream().mapToInt(Integer::intValue).min().orElse(cur);
            int peak = Math.max(cur, maxStop);

            if (reqDir == Direction.UP && target >= cur) {
                travelFloors = target - cur;
                intermediateStops = countStopsBetween(stops, cur, target, true, false);
            } else if (reqDir == Direction.DOWN) {
                travelFloors = (long) (peak - cur) + Math.abs(peak - target);
                intermediateStops = countStopsBetween(stops, cur, peak, true, true)
                        + countStopsBetween(stops, target, peak, false, false);
            } else {
                int trough = Math.min(target, minStop);
                travelFloors = (long) (peak - cur) + (peak - trough) + (target - trough);
                intermediateStops = stops.size();
            }
        } else {
            int maxStop = stops.stream().mapToInt(Integer::intValue).max().orElse(cur);
            int minStop = stops.stream().mapToInt(Integer::intValue).min().orElse(cur);
            int trough = Math.min(cur, minStop);

            if (reqDir == Direction.DOWN && target <= cur) {
                travelFloors = cur - target;
                intermediateStops = countStopsBetween(stops, target, cur, false, true);
            } else if (reqDir == Direction.UP) {
                travelFloors = (long) (cur - trough) + Math.abs(target - trough);
                intermediateStops = countStopsBetween(stops, trough, cur, true, true)
                        + countStopsBetween(stops, trough, target, false, false);
            } else {
                int peak = Math.max(target, maxStop);
                travelFloors = (long) (cur - trough) + (peak - trough) + (peak - target);
                intermediateStops = stops.size();
            }
        }

        return travelFloors * (double) travelMs + intermediateStops * (double) doorMs;
    }

    private double computeTotalScore(
            ElevatorSnapshot snap,
            PassengerRequest request,
            double etaMs,
            SimulationConfig config
    ) {
        long travelMs = Math.max(1L, config.getFloorTravelTimeMs());
        long doorMs = Math.max(1L, config.getDoorOperationTimeMs());

        double score = etaMs;
        int projectedWeight = snap.currentWeightKg() + request.getWeightKg();
        if (projectedWeight > snap.maxWeightKg()) {
            double overloadRatio = (double) (projectedWeight - snap.maxWeightKg()) / snap.maxWeightKg();
            score += (doorMs * 3.0 + travelMs * 6.0) * (1.0 + overloadRatio);
        }

        score += snap.loadRatio() * travelMs * 1.5;
        score += snap.pickupStops().size() * (doorMs * 0.35);
        return score;
    }

    private long countStopsBetween(
            Set<Integer> stops,
            int low,
            int high,
            boolean includeLow,
            boolean includeHigh
    ) {
        if (low > high) {
            int tmp = low;
            low = high;
            high = tmp;
        }
        long count = 0;
        for (int s : stops) {
            boolean lowerOk = includeLow ? s >= low : s > low;
            boolean upperOk = includeHigh ? s <= high : s < high;
            if (lowerOk && upperOk) {
                count++;
            }
        }
        return count;
    }
}
