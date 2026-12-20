package ru.danis.elevator.engine;

import ru.danis.elevator.core.ElevatorCabin;
import ru.danis.elevator.core.FloorCallBoard;
import ru.danis.elevator.core.SimulationEventListener;
import ru.danis.elevator.model.Direction;
import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.ElevatorState;
import ru.danis.elevator.model.PassengerRequest;
import ru.danis.elevator.model.SimulationConfig;

import java.util.List;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

public final class ElevatorWorker implements Runnable {
    private final ElevatorCabin cabin;
    private final FloorCallBoard callBoard;
    private final SimulationConfig config;
    private final SimulationEventListener listener;
    private final Consumer<PassengerRequest> completionCallback;
    private final Runnable stateChangedCallback;

    private final ReentrantLock workerLock = new ReentrantLock();
    private final Condition wakeCondition = workerLock.newCondition();

    private volatile boolean running = true;
    private volatile int currentFloor = 1;
    private volatile Direction direction = Direction.IDLE;
    private volatile ElevatorState state = ElevatorState.IDLE;

    private volatile long floorsTraveled;
    private volatile long passengersCarried;
    private volatile long overloadEvents;
    private volatile long doorCycles;
    private int overloadFloor = -1;

    public ElevatorWorker(
            ElevatorCabin cabin,
            FloorCallBoard callBoard,
            SimulationConfig config,
            SimulationEventListener listener,
            Consumer<PassengerRequest> completionCallback,
            Runnable stateChangedCallback
    ) {
        this.cabin = cabin;
        this.callBoard = callBoard;
        this.config = config;
        this.listener = listener;
        this.completionCallback = completionCallback;
        this.stateChangedCallback = stateChangedCallback;
    }

    public int getElevatorId() {
        return cabin.getElevatorId();
    }

    public void assignPickup(int floor) {
        cabin.addPickupStop(floor);
        signalWorker();
    }

    public void requestStop() {
        running = false;
        signalWorker();
    }

    public ElevatorSnapshot snapshot() {
        return cabin.snapshot(
                currentFloor,
                direction,
                state,
                floorsTraveled,
                passengersCarried,
                overloadEvents,
                doorCycles
        );
    }

    @Override
    public void run() {
        try {
            while (running || cabin.hasStops()) {
                cabin.retainPickupStops(floor -> callBoard.hasAnyFittingWaiting(floor, cabin.getMaxWeightKg()));
                if (shouldStopAtCurrentFloor()) {
                    serviceCurrentFloor();
                }

                cabin.retainPickupStops(floor -> callBoard.hasAnyFittingWaiting(floor, cabin.getMaxWeightKg()));
                Direction nextDir = cabin.decideNextDirection(currentFloor, direction);
                if (nextDir == Direction.IDLE) {
                    if (cabin.hasStopAt(currentFloor)) {
                        continue;
                    }
                    if (!running && !cabin.hasStops()) {
                        break;
                    }
                    direction = Direction.IDLE;
                    state = ElevatorState.IDLE;
                    listener.onElevatorIdle(getElevatorId(), currentFloor);
                    stateChangedCallback.run();
                    awaitWork();
                } else {
                    moveOneFloor(nextDir);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            state = ElevatorState.STOPPED;
            direction = Direction.IDLE;
        }
    }

    private boolean shouldStopAtCurrentFloor() {
        if (cabin.hasDestinationAt(currentFloor)) {
            return true;
        }
        if (overloadFloor == currentFloor && cabin.getCurrentWeightKg() > 0) {
            cabin.clearPickupStop(currentFloor);
            return false;
        }
        if (cabin.hasStopAt(currentFloor)) {
            Direction destDir = cabin.decideDestinationDirection(currentFloor, direction);
            if (destDir == Direction.IDLE) {
                return true;
            }
            return callBoard.peekFirstFitting(currentFloor, destDir, cabin.getMaxWeightKg()) != null;
        }
        if (direction != Direction.IDLE) {
            PassengerRequest nextFitting = callBoard.peekFirstFitting(
                    currentFloor, direction, cabin.getMaxWeightKg());
            return nextFitting != null && cabin.canFit(nextFitting.getWeightKg());
        }
        return false;
    }

    private void serviceCurrentFloor() throws InterruptedException {
        state = ElevatorState.DOORS_OPENING;
        listener.onDoorsOpened(
                getElevatorId(),
                currentFloor,
                cabin.getPassengerCount(),
                cabin.getCurrentWeightKg(),
                cabin.getMaxWeightKg()
        );
        sleepQuietly(doorStepMs());

        state = ElevatorState.BOARDING;
        List<PassengerRequest> alighted = cabin.unloadAtFloor(currentFloor);
        boolean freedSpace = !alighted.isEmpty();
        if (freedSpace || cabin.getCurrentWeightKg() == 0) {
            overloadFloor = -1;
        }
        long now = System.nanoTime();
        for (PassengerRequest p : alighted) {
            p.markDelivered(now);
            listener.onPassengerAlighted(getElevatorId(), p, currentFloor);
            completionCallback.accept(p);
        }

        Direction boardingDir = resolveBoardingDirection();
        boolean overloadOccurred = false;
        if (boardingDir != Direction.IDLE) {
            direction = boardingDir;
            while (true) {
                PassengerRequest candidate = callBoard.pollFirstFitting(
                        currentFloor, boardingDir, cabin.getMaxWeightKg());
                if (candidate == null) {
                    break;
                }
                if (cabin.tryBoard(candidate)) {
                    passengersCarried++;
                    candidate.markBoarded(getElevatorId(), System.nanoTime());
                    listener.onPassengerBoarded(
                            getElevatorId(),
                            candidate,
                            currentFloor,
                            cabin.getCurrentWeightKg(),
                            cabin.getMaxWeightKg()
                    );
                } else {
                    overloadEvents++;
                    candidate.markOverloadRejected();
                    callBoard.requeueFront(candidate);
                    listener.onOverloadPrevented(
                            getElevatorId(),
                            candidate,
                            currentFloor,
                            cabin.getCurrentWeightKg(),
                            cabin.getMaxWeightKg()
                    );
                    overloadOccurred = true;
                    break;
                }
            }
        }

        if (overloadOccurred) {
            overloadFloor = currentFloor;
        }

        sleepQuietly(doorStepMs());

        if (!cabin.verifyWeightWithinLimit()) {
            throw new IllegalStateException(
                    "Elevator " + getElevatorId() + " exceeded max weight before closing doors");
        }

        state = ElevatorState.DOORS_CLOSING;
        sleepQuietly(doorStepMs());
        doorCycles++;
        listener.onDoorsClosed(
                getElevatorId(),
                currentFloor,
                cabin.getPassengerCount(),
                cabin.getCurrentWeightKg(),
                cabin.getMaxWeightKg()
        );

        if (freedSpace || overloadOccurred || callBoard.hasAnyWaiting(currentFloor)) {
            stateChangedCallback.run();
        }
    }

    private Direction resolveBoardingDirection() {
        Direction destDir = cabin.decideDestinationDirection(currentFloor, direction);
        if (destDir != Direction.IDLE) {
            return destDir;
        }
        if (direction != Direction.IDLE
                && callBoard.peekFirstFitting(currentFloor, direction, cabin.getMaxWeightKg()) != null) {
            return direction;
        }
        return callBoard.dominantWaitingDirection(currentFloor, cabin.getMaxWeightKg());
    }

    private void moveOneFloor(Direction nextDir) throws InterruptedException {
        direction = nextDir;
        state = nextDir == Direction.UP ? ElevatorState.MOVING_UP : ElevatorState.MOVING_DOWN;
        sleepQuietly(config.getFloorTravelTimeMs());
        int previousFloor = currentFloor;
        int nextFloor = previousFloor + (nextDir == Direction.UP ? 1 : -1);
        if (nextFloor < 1 || nextFloor > config.getFloors()) {
            direction = Direction.IDLE;
            return;
        }
        currentFloor = nextFloor;
        overloadFloor = -1;
        floorsTraveled++;
        listener.onElevatorMoved(getElevatorId(), previousFloor, nextFloor, nextDir);
    }

    private void awaitWork() throws InterruptedException {
        workerLock.lock();
        try {
            while (running && !cabin.hasStops()) {
                wakeCondition.await();
            }
        } finally {
            workerLock.unlock();
        }
    }

    private void signalWorker() {
        workerLock.lock();
        try {
            wakeCondition.signalAll();
        } finally {
            workerLock.unlock();
        }
    }

    private long doorStepMs() {
        long total = config.getDoorOperationTimeMs();
        if (total <= 0) {
            return 0;
        }
        return Math.max(1L, total / 3);
    }

    private void sleepQuietly(long ms) throws InterruptedException {
        sleepMillis(ms);
    }

    static void sleepMillis(long ms) throws InterruptedException {
        if (ms <= 0) {
            return;
        }
        if (ms >= 16) {
            Thread.sleep(ms);
            return;
        }
        long start = System.nanoTime();
        long waitNanos = ms * 1_000_000L;
        while (System.nanoTime() - start < waitNanos) {
            if (Thread.interrupted()) {
                throw new InterruptedException();
            }
            Thread.yield();
        }
    }
}
