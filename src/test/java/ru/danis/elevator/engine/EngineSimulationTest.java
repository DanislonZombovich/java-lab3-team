package ru.danis.elevator.engine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import ru.danis.elevator.core.ElevatorCabin;
import ru.danis.elevator.core.FloorCallBoard;
import ru.danis.elevator.core.SimulationEventListener;
import ru.danis.elevator.model.Direction;
import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.ElevatorState;
import ru.danis.elevator.model.PassengerRequest;
import ru.danis.elevator.model.SimulationConfig;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EngineSimulationTest {

    @Test
    void dispatcherPrefersEnRouteAndRespectsCapacity() {
        SimulationConfig config = SimulationConfig.builder()
                .floors(10)
                .elevatorCount(3)
                .elevatorCapacitiesKg(List.of(100, 500, 500))
                .floorTravelTimeMs(100)
                .doorOperationTimeMs(80)
                .build();

        OptimalLookDispatcher dispatcher = new OptimalLookDispatcher();
        PassengerRequest req = new PassengerRequest(1, 5, 9, 120, System.nanoTime());

        ElevatorSnapshot tooSmall = new ElevatorSnapshot(
                1, 5, Direction.IDLE, ElevatorState.IDLE,
                0, 100, 0, Set.of(), Set.of(), 0, 0, 0, 0);
        ElevatorSnapshot goingAway = new ElevatorSnapshot(
                2, 6, Direction.UP, ElevatorState.MOVING_UP,
                100, 500, 1, Set.of(), Set.of(10), 0, 0, 0, 0);
        ElevatorSnapshot enRoute = new ElevatorSnapshot(
                3, 3, Direction.UP, ElevatorState.MOVING_UP,
                80, 500, 1, Set.of(), Set.of(8), 0, 0, 0, 0);

        DispatchStrategy.DispatchDecision decision =
                dispatcher.selectElevator(req, List.of(tooSmall, goingAway, enRoute), config);

        assertEquals(3, decision.elevatorId());

        ElevatorSnapshot justDepartedUp = new ElevatorSnapshot(
                1, 5, Direction.UP, ElevatorState.MOVING_UP,
                0, 500, 0, Set.of(), Set.of(9), 0, 0, 0, 0);
        ElevatorSnapshot idleAt4 = new ElevatorSnapshot(
                2, 4, Direction.IDLE, ElevatorState.IDLE,
                0, 500, 0, Set.of(), Set.of(), 0, 0, 0, 0);
        DispatchStrategy.DispatchDecision departedDecision =
                dispatcher.selectElevator(req, List.of(justDepartedUp, idleAt4), config);
        assertEquals(2, departedDecision.elevatorId());
    }

    @Test
    void dispatcherPrefersAvailableElevatorOverCloserOverloadedOne() {
        SimulationConfig config = SimulationConfig.builder()
                .floors(20)
                .elevatorCount(2)
                .uniformCapacityKg(200)
                .floorTravelTimeMs(1)
                .doorOperationTimeMs(1)
                .build();

        OptimalLookDispatcher dispatcher = new OptimalLookDispatcher();
        PassengerRequest req = new PassengerRequest(1, 5, 12, 90, System.nanoTime());

        ElevatorSnapshot overloadedNear = new ElevatorSnapshot(
                1, 4, Direction.UP, ElevatorState.MOVING_UP,
                160, 200, 2, Set.of(), Set.of(15), 0, 0, 0, 0);
        ElevatorSnapshot availableFar = new ElevatorSnapshot(
                2, 18, Direction.IDLE, ElevatorState.IDLE,
                0, 200, 0, Set.of(), Set.of(), 0, 0, 0, 0);

        DispatchStrategy.DispatchDecision decision =
                dispatcher.selectElevator(req, List.of(overloadedNear, availableFar), config);
        assertEquals(2, decision.elevatorId());
    }

    @Test
    void overloadPreventionNeverExceedsMaxWeightAndDeliversAll() throws InterruptedException {
        SimulationConfig config = SimulationConfig.builder()
                .floors(8)
                .elevatorCount(2)
                .elevatorCapacitiesKg(List.of(120, 120))
                .totalPassengers(16)
                .arrivalIntervalMs(1, 5)
                .passengerWeightKg(70, 95)
                .floorTravelTimeMs(4)
                .doorOperationTimeMs(3)
                .randomSeed(12345L)
                .build();

        AtomicBoolean weightViolated = new AtomicBoolean(false);
        AtomicInteger overloadPreventedCount = new AtomicInteger(0);

        SimulationEventListener listener = new SimulationEventListener() {
            @Override
            public void onPassengerBoarded(int elevatorId, PassengerRequest request, int floor, int newWeightKg, int maxWeightKg) {
                if (newWeightKg > maxWeightKg) {
                    weightViolated.set(true);
                }
            }

            @Override
            public void onOverloadPrevented(int elevatorId, PassengerRequest request, int floor, int currentWeightKg, int maxWeightKg) {
                overloadPreventedCount.incrementAndGet();
            }

            @Override
            public void onDoorsClosed(int elevatorId, int floor, int passengersInCabin, int currentWeightKg, int maxWeightKg) {
                if (currentWeightKg > maxWeightKg) {
                    weightViolated.set(true);
                }
            }
        };

        BuildingSimulation sim = new BuildingSimulation(config, new OptimalLookDispatcher(), listener);
        BuildingSimulation.SimulationResult result = sim.runSimulation();

        assertFalseWeightViolation(weightViolated);
        assertEquals(16, result.requests().size());
        assertEquals(16, countDelivered(result));
        assertTrue(overloadPreventedCount.get() >= 0);
    }

    @Test
    void heterogeneousElevatorsHandleOverweightGracefully() throws InterruptedException {
        SimulationConfig config = SimulationConfig.builder()
                .floors(6)
                .elevatorCount(2)
                .elevatorCapacitiesKg(List.of(100, 200))
                .totalPassengers(10)
                .arrivalIntervalMs(2, 6)
                .passengerWeightKg(110, 150)
                .floorTravelTimeMs(3)
                .doorOperationTimeMs(3)
                .randomSeed(99L)
                .build();

        BuildingSimulation sim = new BuildingSimulation(config, new OptimalLookDispatcher(), null);
        BuildingSimulation.SimulationResult result = sim.runSimulation();

        assertEquals(10, result.requests().size());
        for (PassengerRequest req : result.requests()) {
            assertEquals(PassengerRequest.Status.DELIVERED, req.getStatus());
            assertEquals(2, req.getAssignedElevatorId());
        }
        assertEquals(0, result.elevatorSnapshots().get(0).passengersCarried());
        assertEquals(10, result.elevatorSnapshots().get(1).passengersCarried());
    }

    @Test
    void highConcurrencyStressSimulationCompletesCleanly() throws InterruptedException {
        SimulationConfig config = SimulationConfig.builder()
                .floors(12)
                .elevatorCount(4)
                .uniformCapacityKg(400)
                .totalPassengers(60)
                .arrivalIntervalMs(1, 3)
                .passengerWeightKg(55, 105)
                .floorTravelTimeMs(2)
                .doorOperationTimeMs(2)
                .randomSeed(777L)
                .build();

        BuildingSimulation sim = new BuildingSimulation(config, new OptimalLookDispatcher(), null);
        BuildingSimulation.SimulationResult result = sim.runSimulation();

        assertEquals(60, result.requests().size());
        assertEquals(60, countDelivered(result));
        assertEquals(60, sumCarried(result));
    }

    @Test
    @Timeout(10)
    void singleElevatorNeverStrandsOppositeDirectionCallers() throws InterruptedException {
        for (long seed = 1; seed <= 10; seed++) {
            SimulationConfig config = SimulationConfig.builder()
                    .floors(5)
                    .elevatorCount(1)
                    .uniformCapacityKg(300)
                    .totalPassengers(30)
                    .arrivalIntervalMs(1, 3)
                    .passengerWeightKg(60, 90)
                    .floorTravelTimeMs(3)
                    .doorOperationTimeMs(3)
                    .randomSeed(seed)
                    .build();

            BuildingSimulation sim = new BuildingSimulation(config, new OptimalLookDispatcher(), null);
            BuildingSimulation.SimulationResult result = sim.runSimulation();
            assertEquals(30, countDelivered(result), "Failed on seed=" + seed);
        }
    }

    @Test
    @Timeout(15)
    void singleElevatorOverloadWithSlowDoorsCompletesWithoutLivelock() throws InterruptedException {
        for (long seed = 1; seed <= 4; seed++) {
            SimulationConfig config = SimulationConfig.builder()
                    .floors(5)
                    .elevatorCount(1)
                    .uniformCapacityKg(120)
                    .totalPassengers(10)
                    .arrivalIntervalMs(2, 5)
                    .passengerWeightKg(75, 100)
                    .floorTravelTimeMs(10)
                    .doorOperationTimeMs(90)
                    .randomSeed(seed)
                    .build();

            BuildingSimulation sim = new BuildingSimulation(config, new OptimalLookDispatcher(), null);
            BuildingSimulation.SimulationResult result = sim.runSimulation();
            assertEquals(10, countDelivered(result), "Failed on seed=" + seed);
        }
    }

    @Test
    @Timeout(10)
    void deterministicOverloadCollisionDoesNotReopenDoorsAtSameFloor() throws InterruptedException {
        SimulationConfig config = SimulationConfig.builder()
                .floors(5)
                .elevatorCount(1)
                .uniformCapacityKg(120)
                .totalPassengers(2)
                .floorTravelTimeMs(10)
                .doorOperationTimeMs(120)
                .build();

        FloorCallBoard board = new FloorCallBoard(5);
        ElevatorCabin cabin = new ElevatorCabin(1, 120);
        CountDownLatch delivered = new CountDownLatch(2);
        PassengerRequest p1 = new PassengerRequest(1, 1, 5, 80, System.nanoTime());
        PassengerRequest p2 = new PassengerRequest(2, 2, 4, 80, System.nanoTime());
        AtomicBoolean p2Submitted = new AtomicBoolean(false);
        AtomicInteger overloadPrevented = new AtomicInteger(0);

        final ElevatorWorker[] holder = new ElevatorWorker[1];
        SimulationEventListener listener = new SimulationEventListener() {
            @Override
            public void onPassengerBoarded(int elevatorId, PassengerRequest request, int floor, int newWeightKg, int maxWeightKg) {
                if (request.getId() == 1 && p2Submitted.compareAndSet(false, true)) {
                    board.addCall(p2);
                    holder[0].assignPickup(2);
                }
            }

            @Override
            public void onOverloadPrevented(int elevatorId, PassengerRequest request, int floor, int currentWeightKg, int maxWeightKg) {
                overloadPrevented.incrementAndGet();
            }
        };

        ElevatorWorker worker = new ElevatorWorker(
                cabin,
                board,
                config,
                listener,
                p -> delivered.countDown(),
                () -> {}
        );
        holder[0] = worker;

        board.addCall(p1);
        worker.assignPickup(1);

        Thread workerThread = new Thread(worker, "elevator-1");
        AtomicBoolean dispatchRunning = new AtomicBoolean(true);
        Thread dispatcherThread = new Thread(() -> {
            while (dispatchRunning.get()) {
                if (p2Submitted.get() && p2.getStatus() == PassengerRequest.Status.WAITING) {
                    if (p2.tryAssign(1, System.nanoTime())) {
                        worker.assignPickup(2);
                    }
                }
                try {
                    Thread.sleep(15);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }, "test-dispatcher");

        workerThread.start();
        dispatcherThread.start();

        assertTrue(delivered.await(5, TimeUnit.SECONDS));
        dispatchRunning.set(false);
        dispatcherThread.join(1000);
        worker.requestStop();
        workerThread.join(1000);

        assertEquals(1, overloadPrevented.get());
        assertEquals(1L, worker.snapshot().overloadEvents());
        assertEquals(PassengerRequest.Status.DELIVERED, p1.getStatus());
        assertEquals(PassengerRequest.Status.DELIVERED, p2.getStatus());
    }

    @Test
    @Timeout(10)
    void zeroDelayHeavyOverloadBurstCompletesWithoutWeightViolation() throws InterruptedException {
        SimulationConfig config = SimulationConfig.builder()
                .floors(7)
                .elevatorCount(2)
                .uniformCapacityKg(100)
                .totalPassengers(100)
                .arrivalIntervalMs(0, 0)
                .passengerWeightKg(75, 100)
                .floorTravelTimeMs(0)
                .doorOperationTimeMs(0)
                .randomSeed(2025L)
                .build();

        AtomicBoolean weightViolated = new AtomicBoolean(false);
        SimulationEventListener listener = new SimulationEventListener() {
            @Override
            public void onPassengerBoarded(int elevatorId, PassengerRequest request, int floor, int newWeightKg, int maxWeightKg) {
                if (newWeightKg > maxWeightKg) {
                    weightViolated.set(true);
                }
            }

            @Override
            public void onDoorsClosed(int elevatorId, int floor, int passengersInCabin, int currentWeightKg, int maxWeightKg) {
                if (currentWeightKg > maxWeightKg) {
                    weightViolated.set(true);
                }
            }
        };

        BuildingSimulation sim = new BuildingSimulation(config, new OptimalLookDispatcher(), listener);
        BuildingSimulation.SimulationResult result = sim.runSimulation();

        assertFalseWeightViolation(weightViolated);
        assertEquals(100, countDelivered(result));
    }

    @Test
    @Timeout(10)
    void mixedCapacitySimulationDeliversHeavyAndLightWithoutSpuriousOverload() throws InterruptedException {
        SimulationConfig config = SimulationConfig.builder()
                .floors(5)
                .elevatorCount(2)
                .elevatorCapacitiesKg(List.of(100, 200))
                .totalPassengers(30)
                .arrivalIntervalMs(1, 3)
                .passengerWeightKg(60, 160)
                .floorTravelTimeMs(2)
                .doorOperationTimeMs(2)
                .randomSeed(555L)
                .build();

        BuildingSimulation sim = new BuildingSimulation(config, new OptimalLookDispatcher(), null);
        BuildingSimulation.SimulationResult result = sim.runSimulation();

        assertEquals(30, result.requests().size());
        for (PassengerRequest req : result.requests()) {
            assertEquals(PassengerRequest.Status.DELIVERED, req.getStatus());
            if (req.getWeightKg() > 100) {
                assertEquals(2, req.getAssignedElevatorId());
            }
        }
    }

    @Test
    @Timeout(10)
    void oppositeDirectionPickupStopIsNotOpenedPrematurelyWhileCarryingPassengers() throws InterruptedException {
        SimulationConfig config = SimulationConfig.builder()
                .floors(8)
                .elevatorCount(1)
                .uniformCapacityKg(500)
                .totalPassengers(2)
                .floorTravelTimeMs(12)
                .doorOperationTimeMs(9)
                .build();

        FloorCallBoard board = new FloorCallBoard(8);
        ElevatorCabin cabin = new ElevatorCabin(1, 500);
        List<Integer> openedFloors = new CopyOnWriteArrayList<>();
        CountDownLatch delivered = new CountDownLatch(2);

        SimulationEventListener listener = new SimulationEventListener() {
            @Override
            public void onDoorsOpened(int elevatorId, int floor, int passengersInCabin, int currentWeightKg, int maxWeightKg) {
                openedFloors.add(floor);
            }
        };

        ElevatorWorker worker = new ElevatorWorker(
                cabin,
                board,
                config,
                listener,
                p -> delivered.countDown(),
                () -> {}
        );

        PassengerRequest pUp = new PassengerRequest(1, 2, 7, 70, System.nanoTime());
        PassengerRequest pDown = new PassengerRequest(2, 4, 1, 70, System.nanoTime());
        board.addCall(pUp);
        board.addCall(pDown);
        worker.assignPickup(2);
        worker.assignPickup(4);

        Thread t = new Thread(worker, "elevator-1");
        t.start();

        assertTrue(delivered.await(5, TimeUnit.SECONDS));
        worker.requestStop();
        t.join(2000);

        assertEquals(List.of(2, 7, 4, 1), openedFloors);
    }

    @Test
    @Timeout(10)
    void smallElevatorSkipsPickupStopWhenOnlyOverweightPassengerRemains() throws InterruptedException {
        SimulationConfig config = SimulationConfig.builder()
                .floors(6)
                .elevatorCount(1)
                .uniformCapacityKg(100)
                .totalPassengers(1)
                .floorTravelTimeMs(10)
                .doorOperationTimeMs(9)
                .build();

        FloorCallBoard board = new FloorCallBoard(6);
        ElevatorCabin cabin = new ElevatorCabin(1, 100);
        PassengerRequest heavy = new PassengerRequest(1, 4, 6, 150, System.nanoTime());
        board.addCall(heavy);

        ElevatorWorker worker = new ElevatorWorker(
                cabin,
                board,
                config,
                new SimulationEventListener() {},
                p -> {},
                () -> {}
        );
        worker.assignPickup(4);

        Thread t = new Thread(worker, "elevator-1");
        t.start();
        Thread.sleep(60);
        worker.requestStop();
        t.join(2000);

        assertEquals(0L, worker.snapshot().doorCycles());
        assertEquals(0L, worker.snapshot().floorsTraveled());
    }

    private long countDelivered(BuildingSimulation.SimulationResult result) {
        long count = 0;
        for (PassengerRequest r : result.requests()) {
            if (r.getStatus() == PassengerRequest.Status.DELIVERED) {
                count++;
            }
        }
        return count;
    }

    private long sumCarried(BuildingSimulation.SimulationResult result) {
        long total = 0;
        for (ElevatorSnapshot snapshot : result.elevatorSnapshots()) {
            total += snapshot.passengersCarried();
        }
        return total;
    }

    private void assertFalseWeightViolation(AtomicBoolean flag) {
        assertEquals(false, flag.get());
    }
}
