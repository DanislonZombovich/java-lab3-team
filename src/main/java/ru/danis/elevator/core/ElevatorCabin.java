package ru.danis.elevator.core;

import ru.danis.elevator.model.Direction;
import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.ElevatorState;
import ru.danis.elevator.model.PassengerRequest;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.IntPredicate;

public final class ElevatorCabin {
    private final int elevatorId;
    private final int maxWeightKg;
    private final ReentrantLock lock = new ReentrantLock();
    private final TreeSet<Integer> pickupStops = new TreeSet<>();
    private final TreeSet<Integer> destinationStops = new TreeSet<>();
    private final List<PassengerRequest> passengers = new ArrayList<>();
    private int currentWeightKg;

    public ElevatorCabin(int elevatorId, int maxWeightKg) {
        if (elevatorId < 1) {
            throw new IllegalArgumentException("elevatorId must be >= 1");
        }
        if (maxWeightKg <= 0) {
            throw new IllegalArgumentException("maxWeightKg must be > 0");
        }
        this.elevatorId = elevatorId;
        this.maxWeightKg = maxWeightKg;
    }

    public int getElevatorId() {
        return elevatorId;
    }

    public int getMaxWeightKg() {
        return maxWeightKg;
    }

    public void addPickupStop(int floor) {
        lock.lock();
        try {
            pickupStops.add(floor);
        } finally {
            lock.unlock();
        }
    }

    public void clearPickupStop(int floor) {
        lock.lock();
        try {
            pickupStops.remove(floor);
        } finally {
            lock.unlock();
        }
    }

    public void retainPickupStops(IntPredicate keepFloor) {
        lock.lock();
        try {
            pickupStops.removeIf(floor -> !keepFloor.test(floor));
        } finally {
            lock.unlock();
        }
    }

    public boolean canFit(int weightKg) {
        lock.lock();
        try {
            return weightKg > 0 && currentWeightKg + weightKg <= maxWeightKg;
        } finally {
            lock.unlock();
        }
    }

    public boolean tryBoard(PassengerRequest passenger) {
        lock.lock();
        try {
            if (currentWeightKg + passenger.getWeightKg() > maxWeightKg) {
                return false;
            }
            passengers.add(passenger);
            currentWeightKg += passenger.getWeightKg();
            destinationStops.add(passenger.getTargetFloor());
            return true;
        } finally {
            lock.unlock();
        }
    }

    public List<PassengerRequest> unloadAtFloor(int floor) {
        lock.lock();
        try {
            List<PassengerRequest> alighted = new ArrayList<>();
            Iterator<PassengerRequest> it = passengers.iterator();
            while (it.hasNext()) {
                PassengerRequest p = it.next();
                if (p.getTargetFloor() == floor) {
                    it.remove();
                    currentWeightKg -= p.getWeightKg();
                    alighted.add(p);
                }
            }
            destinationStops.remove(floor);
            pickupStops.remove(floor);
            return alighted;
        } finally {
            lock.unlock();
        }
    }

    public boolean verifyWeightWithinLimit() {
        lock.lock();
        try {
            return currentWeightKg >= 0 && currentWeightKg <= maxWeightKg;
        } finally {
            lock.unlock();
        }
    }

    public boolean hasStopAt(int floor) {
        lock.lock();
        try {
            return pickupStops.contains(floor) || destinationStops.contains(floor);
        } finally {
            lock.unlock();
        }
    }

    public boolean hasDestinationAt(int floor) {
        lock.lock();
        try {
            return destinationStops.contains(floor);
        } finally {
            lock.unlock();
        }
    }

    public boolean hasStops() {
        lock.lock();
        try {
            return !pickupStops.isEmpty() || !destinationStops.isEmpty();
        } finally {
            lock.unlock();
        }
    }

    public int getCurrentWeightKg() {
        lock.lock();
        try {
            return currentWeightKg;
        } finally {
            lock.unlock();
        }
    }

    public int getPassengerCount() {
        lock.lock();
        try {
            return passengers.size();
        } finally {
            lock.unlock();
        }
    }

    public Direction decideNextDirection(int currentFloor, Direction currentDirection) {
        lock.lock();
        try {
            return decideDirectionForStopsLocked(combinedStopsLocked(), currentFloor, currentDirection);
        } finally {
            lock.unlock();
        }
    }

    public Direction decideDestinationDirection(int currentFloor, Direction currentDirection) {
        lock.lock();
        try {
            return decideDirectionForStopsLocked(destinationStops, currentFloor, currentDirection);
        } finally {
            lock.unlock();
        }
    }

    private Direction decideDirectionForStopsLocked(
            TreeSet<Integer> stops,
            int currentFloor,
            Direction currentDirection
    ) {
        if (stops.isEmpty()) {
            return Direction.IDLE;
        }
        Integer above = stops.higher(currentFloor);
        Integer below = stops.lower(currentFloor);

        if (currentDirection == Direction.UP) {
            if (above != null) {
                return Direction.UP;
            }
            if (below != null) {
                return Direction.DOWN;
            }
            return Direction.IDLE;
        }
        if (currentDirection == Direction.DOWN) {
            if (below != null) {
                return Direction.DOWN;
            }
            if (above != null) {
                return Direction.UP;
            }
            return Direction.IDLE;
        }
        if (stops.contains(currentFloor)) {
            return Direction.IDLE;
        }
        if (above == null) {
            return Direction.DOWN;
        }
        if (below == null) {
            return Direction.UP;
        }
        int distUp = above - currentFloor;
        int distDown = currentFloor - below;
        return distUp <= distDown ? Direction.UP : Direction.DOWN;
    }

    public ElevatorSnapshot snapshot(
            int currentFloor,
            Direction direction,
            ElevatorState state,
            long floorsTraveled,
            long passengersCarried,
            long overloadEvents,
            long doorCycles
    ) {
        lock.lock();
        try {
            return new ElevatorSnapshot(
                    elevatorId,
                    currentFloor,
                    direction,
                    state,
                    currentWeightKg,
                    maxWeightKg,
                    passengers.size(),
                    Set.copyOf(pickupStops),
                    Set.copyOf(destinationStops),
                    floorsTraveled,
                    passengersCarried,
                    overloadEvents,
                    doorCycles
            );
        } finally {
            lock.unlock();
        }
    }

    private TreeSet<Integer> combinedStopsLocked() {
        TreeSet<Integer> all = new TreeSet<>(pickupStops);
        all.addAll(destinationStops);
        return all;
    }
}
