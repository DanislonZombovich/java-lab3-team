package ru.danis.elevator.engine;

import ru.danis.elevator.core.ElevatorCabin;
import ru.danis.elevator.core.FloorCallBoard;
import ru.danis.elevator.core.SimulationEventListener;
import ru.danis.elevator.model.Direction;
import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.ElevatorState;
import ru.danis.elevator.model.PassengerRequest;
import ru.danis.elevator.model.SimulationConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public final class BuildingSimulation {
    private final SimulationConfig config;
    private final DispatchStrategy dispatchStrategy;
    private final SimulationEventListener listener;
    private final FloorCallBoard callBoard;
    private final List<ElevatorWorker> workers;
    private final List<PassengerRequest> allRequests = new CopyOnWriteArrayList<>();

    private final AtomicInteger submittedCount = new AtomicInteger();
    private final AtomicInteger completedCount = new AtomicInteger();

    private final ReentrantLock stateLock = new ReentrantLock();
    private final Condition dispatcherCondition = stateLock.newCondition();
    private final Condition finishedCondition = stateLock.newCondition();

    private volatile boolean generationFinished;
    private volatile boolean dispatcherRunning = true;
    private volatile boolean dispatchWakePending;

    public BuildingSimulation(
            SimulationConfig config,
            DispatchStrategy dispatchStrategy,
            SimulationEventListener listener
    ) {
        this.config = config;
        this.dispatchStrategy = dispatchStrategy;
        this.listener = listener != null ? listener : new SimulationEventListener() {};
        this.callBoard = new FloorCallBoard(config.getFloors());
        this.workers = new ArrayList<>(config.getElevatorCount());

        for (int i = 1; i <= config.getElevatorCount(); i++) {
            ElevatorCabin cabin = new ElevatorCabin(i, config.getElevatorCapacityKg(i));
            ElevatorWorker worker = new ElevatorWorker(
                    cabin,
                    callBoard,
                    config,
                    this.listener,
                    this::onPassengerCompleted,
                    this::wakeDispatcher
            );
            this.workers.add(worker);
        }
    }

    public SimulationResult runSimulation() throws InterruptedException {
        long startNanos = System.nanoTime();
        listener.onSimulationStarted(config);

        List<Thread> elevatorThreads = new ArrayList<>(workers.size());
        for (ElevatorWorker worker : workers) {
            Thread t = new Thread(worker, "elevator-" + worker.getElevatorId());
            elevatorThreads.add(t);
            t.start();
        }

        Thread dispatcherThread = new Thread(this::runDispatcherLoop, "elevator-dispatcher");
        dispatcherThread.start();

        PassengerGenerator generator = new PassengerGenerator(
                config,
                this::submitRequest,
                this::markGenerationFinished
        );
        Thread generatorThread = new Thread(generator, "passenger-generator");
        generatorThread.start();

        generatorThread.join();
        awaitAllCompleted();

        dispatcherRunning = false;
        wakeDispatcher();
        dispatcherThread.join();

        for (ElevatorWorker worker : workers) {
            worker.requestStop();
        }
        for (Thread t : elevatorThreads) {
            t.join();
        }

        long endNanos = System.nanoTime();
        List<ElevatorSnapshot> finalSnapshots = snapshots();
        listener.onSimulationFinished(finalSnapshots);

        return new SimulationResult(
                config,
                List.copyOf(allRequests),
                finalSnapshots,
                (endNanos - startNanos) / 1_000_000.0
        );
    }

    public void submitRequest(PassengerRequest request) {
        allRequests.add(request);
        submittedCount.incrementAndGet();
        listener.onCallCreated(request);

        if (request.getWeightKg() > config.getMaxElevatorCapacityKg()) {
            request.markPermanentlyRejected(System.nanoTime());
            listener.onRequestRejectedOverweight(request);
            onPassengerCompleted(request);
            return;
        }

        callBoard.addCall(request);
        wakeDispatcher();
    }

    public void markGenerationFinished() {
        stateLock.lock();
        try {
            generationFinished = true;
            dispatcherCondition.signalAll();
            if (completedCount.get() >= submittedCount.get()) {
                finishedCondition.signalAll();
            }
        } finally {
            stateLock.unlock();
        }
    }

    public List<ElevatorSnapshot> snapshots() {
        List<ElevatorSnapshot> list = new ArrayList<>(workers.size());
        for (ElevatorWorker worker : workers) {
            list.add(worker.snapshot());
        }
        return Collections.unmodifiableList(list);
    }

    private void onPassengerCompleted(PassengerRequest request) {
        int done = completedCount.incrementAndGet();
        stateLock.lock();
        try {
            if (generationFinished && done >= submittedCount.get()) {
                finishedCondition.signalAll();
            }
            dispatcherCondition.signalAll();
        } finally {
            stateLock.unlock();
        }
    }

    private void wakeDispatcher() {
        stateLock.lock();
        try {
            dispatchWakePending = true;
            dispatcherCondition.signalAll();
        } finally {
            stateLock.unlock();
        }
    }

    private void runDispatcherLoop() {
        try {
            while (dispatcherRunning) {
                stateLock.lock();
                try {
                    dispatchWakePending = false;
                } finally {
                    stateLock.unlock();
                }
                dispatchWaitingRequests();
                stateLock.lock();
                try {
                    if (!dispatcherRunning) {
                        break;
                    }
                    if (!dispatchWakePending) {
                        long waitMs = Math.max(25L, config.getFloorTravelTimeMs() + 10L);
                        dispatcherCondition.await(waitMs, TimeUnit.MILLISECONDS);
                    }
                } finally {
                    stateLock.unlock();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void dispatchWaitingRequests() {
        List<PassengerRequest> waiting = callBoard.snapshotAllWaiting();
        if (waiting.isEmpty()) {
            return;
        }
        List<ElevatorSnapshot> currentSnapshots = snapshots();
        for (PassengerRequest req : waiting) {
            PassengerRequest.Status status = req.getStatus();
            if (status == PassengerRequest.Status.RIDING
                    || status == PassengerRequest.Status.DELIVERED
                    || status == PassengerRequest.Status.REJECTED_OVERWEIGHT) {
                continue;
            }
            boolean hasActiveAssignment = false;
            ElevatorSnapshot assignedSnap = null;
            if (status == PassengerRequest.Status.ASSIGNED) {
                int assignedId = req.getAssignedElevatorId();
                if (assignedId >= 1 && assignedId <= currentSnapshots.size()) {
                    assignedSnap = currentSnapshots.get(assignedId - 1);
                    if (assignedSnap.state() != ElevatorState.STOPPED
                            && assignedSnap.pickupStops().contains(req.getSourceFloor())) {
                        hasActiveAssignment = true;
                        if (assignedSnap.direction() == Direction.IDLE) {
                            continue;
                        }
                    }
                }
            }
            DispatchStrategy.DispatchDecision decision =
                    dispatchStrategy.selectElevator(req, currentSnapshots, config);
            if (!decision.isValid()) {
                callBoard.remove(req);
                req.markPermanentlyRejected(System.nanoTime());
                listener.onRequestRejectedOverweight(req);
                onPassengerCompleted(req);
                continue;
            }
            if (hasActiveAssignment) {
                if (decision.elevatorId() == assignedSnap.elevatorId()) {
                    continue;
                }
                ElevatorSnapshot candidateSnap = currentSnapshots.get(decision.elevatorId() - 1);
                if (candidateSnap.state() != ElevatorState.IDLE) {
                    continue;
                }
            }
            if (req.tryAssign(decision.elevatorId(), System.nanoTime())) {
                ElevatorWorker targetWorker = workers.get(decision.elevatorId() - 1);
                listener.onCallAssigned(req, decision.elevatorId(), decision.estimatedEtaMs());
                targetWorker.assignPickup(req.getSourceFloor());
                currentSnapshots = snapshots();
            }
        }
    }

    private void awaitAllCompleted() throws InterruptedException {
        stateLock.lock();
        try {
            while (!generationFinished || completedCount.get() < submittedCount.get()) {
                finishedCondition.await();
            }
        } finally {
            stateLock.unlock();
        }
    }

    public record SimulationResult(
            SimulationConfig config,
            List<PassengerRequest> requests,
            List<ElevatorSnapshot> elevatorSnapshots,
            double totalDurationMs
    ) {
    }
}
