package ru.danis.elevator.core;

import ru.danis.elevator.model.Direction;
import ru.danis.elevator.model.PassengerRequest;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

public final class FloorCallBoard {
    private final int floors;
    private final List<FloorQueues> floorQueues;

    private static final class FloorQueues {
        private final ReentrantLock lock = new ReentrantLock();
        private final Deque<PassengerRequest> upQueue = new ArrayDeque<>();
        private final Deque<PassengerRequest> downQueue = new ArrayDeque<>();
    }

    public FloorCallBoard(int floors) {
        if (floors < 2) {
            throw new IllegalArgumentException("floors must be >= 2");
        }
        this.floors = floors;
        this.floorQueues = new ArrayList<>(floors + 1);
        for (int i = 0; i <= floors; i++) {
            this.floorQueues.add(new FloorQueues());
        }
    }

    public int getFloors() {
        return floors;
    }

    public void addCall(PassengerRequest request) {
        validateFloor(request.getSourceFloor());
        FloorQueues fq = floorQueues.get(request.getSourceFloor());
        fq.lock.lock();
        try {
            if (request.getDirection() == Direction.UP) {
                fq.upQueue.addLast(request);
            } else if (request.getDirection() == Direction.DOWN) {
                fq.downQueue.addLast(request);
            } else {
                throw new IllegalArgumentException("Passenger direction must be UP or DOWN");
            }
        } finally {
            fq.lock.unlock();
        }
    }

    public PassengerRequest pollFirst(int floor, Direction direction) {
        validateFloor(floor);
        if (direction == Direction.IDLE) {
            return null;
        }
        FloorQueues fq = floorQueues.get(floor);
        fq.lock.lock();
        try {
            Deque<PassengerRequest> q = direction == Direction.UP ? fq.upQueue : fq.downQueue;
            return q.pollFirst();
        } finally {
            fq.lock.unlock();
        }
    }

    public void requeueFront(PassengerRequest request) {
        validateFloor(request.getSourceFloor());
        FloorQueues fq = floorQueues.get(request.getSourceFloor());
        fq.lock.lock();
        try {
            if (request.getDirection() == Direction.UP) {
                fq.upQueue.addFirst(request);
            } else {
                fq.downQueue.addFirst(request);
            }
        } finally {
            fq.lock.unlock();
        }
    }

    public boolean hasWaiting(int floor, Direction direction) {
        validateFloor(floor);
        if (direction == Direction.IDLE) {
            return false;
        }
        FloorQueues fq = floorQueues.get(floor);
        fq.lock.lock();
        try {
            return direction == Direction.UP ? !fq.upQueue.isEmpty() : !fq.downQueue.isEmpty();
        } finally {
            fq.lock.unlock();
        }
    }

    public boolean hasAnyWaiting(int floor) {
        validateFloor(floor);
        FloorQueues fq = floorQueues.get(floor);
        fq.lock.lock();
        try {
            return !fq.upQueue.isEmpty() || !fq.downQueue.isEmpty();
        } finally {
            fq.lock.unlock();
        }
    }

    public Direction dominantWaitingDirection(int floor) {
        validateFloor(floor);
        FloorQueues fq = floorQueues.get(floor);
        fq.lock.lock();
        try {
            PassengerRequest upHead = fq.upQueue.peekFirst();
            PassengerRequest downHead = fq.downQueue.peekFirst();
            if (upHead == null && downHead == null) {
                return Direction.IDLE;
            }
            if (upHead != null && downHead == null) {
                return Direction.UP;
            }
            if (upHead == null) {
                return Direction.DOWN;
            }
            return upHead.getCreatedAtNanos() <= downHead.getCreatedAtNanos() ? Direction.UP : Direction.DOWN;
        } finally {
            fq.lock.unlock();
        }
    }

    public int getWaitingCount(int floor) {
        validateFloor(floor);
        FloorQueues fq = floorQueues.get(floor);
        fq.lock.lock();
        try {
            return fq.upQueue.size() + fq.downQueue.size();
        } finally {
            fq.lock.unlock();
        }
    }

    public int getTotalWaitingCount() {
        int total = 0;
        for (int floor = 1; floor <= floors; floor++) {
            total += getWaitingCount(floor);
        }
        return total;
    }

    public List<PassengerRequest> snapshotAllWaiting() {
        List<PassengerRequest> result = new ArrayList<>();
        for (int floor = 1; floor <= floors; floor++) {
            FloorQueues fq = floorQueues.get(floor);
            fq.lock.lock();
            try {
                result.addAll(fq.upQueue);
                result.addAll(fq.downQueue);
            } finally {
                fq.lock.unlock();
            }
        }
        return result;
    }

    private void validateFloor(int floor) {
        if (floor < 1 || floor > floors) {
            throw new IllegalArgumentException("Floor out of range [1, " + floors + "]: " + floor);
        }
    }
}
