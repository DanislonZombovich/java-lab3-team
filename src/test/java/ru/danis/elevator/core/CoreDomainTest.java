package ru.danis.elevator.core;

import org.junit.jupiter.api.Test;
import ru.danis.elevator.model.Direction;
import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.ElevatorState;
import ru.danis.elevator.model.PassengerRequest;
import ru.danis.elevator.model.SimulationConfig;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreDomainTest {

    @Test
    void configValidationRejectsInvalidParameters() {
        assertThrows(IllegalArgumentException.class, () ->
                SimulationConfig.builder().floors(1).build());
        assertThrows(IllegalArgumentException.class, () ->
                SimulationConfig.builder().elevatorCount(0).build());
        assertThrows(IllegalArgumentException.class, () ->
                SimulationConfig.builder().elevatorCount(2).elevatorCapacitiesKg(List.of(500)).build());
        assertThrows(IllegalArgumentException.class, () ->
                SimulationConfig.builder().elevatorCount(2).elevatorCapacitiesKg(List.of(500, 0)).build());
        assertThrows(IllegalArgumentException.class, () ->
                SimulationConfig.builder().arrivalIntervalMs(200, 100).build());
        assertThrows(IllegalArgumentException.class, () ->
                SimulationConfig.builder().passengerWeightKg(90, 60).build());

        SimulationConfig orderIndependent = SimulationConfig.builder()
                .uniformCapacityKg(550)
                .elevatorCount(4)
                .build();
        assertEquals(List.of(550, 550, 550, 550), orderIndependent.getElevatorCapacitiesKg());
    }

    @Test
    void passengerRequestDirectionAndMetricsTransitions() {
        assertThrows(IllegalArgumentException.class, () ->
                new PassengerRequest(1, 5, 5, 70, 1000L));

        PassengerRequest up = new PassengerRequest(1, 2, 9, 75, 1_000_000L);
        assertEquals(Direction.UP, up.getDirection());
        assertEquals(PassengerRequest.Status.WAITING, up.getStatus());

        up.markAssigned(2, 2_000_000L);
        assertEquals(PassengerRequest.Status.ASSIGNED, up.getStatus());
        assertEquals(2, up.getAssignedElevatorId());

        up.markOverloadRejected();
        assertEquals(1, up.getOverloadRejections());
        assertEquals(PassengerRequest.Status.WAITING, up.getStatus());
        assertEquals(0, up.getAssignedElevatorId());

        up.markBoarded(1, 5_000_000L);
        assertFalse(up.tryAssign(2, 6_000_000L));
        assertEquals(1, up.getAssignedElevatorId());
        up.markDelivered(9_000_000L);
        assertEquals(PassengerRequest.Status.DELIVERED, up.getStatus());
        assertEquals(4.0, up.getWaitTimeMs(), 0.001);
        assertEquals(4.0, up.getRideTimeMs(), 0.001);
        assertEquals(8.0, up.getTotalTimeMs(), 0.001);
    }

    @Test
    void cabinEnforcesWeightLimitAndLookDirection() {
        ElevatorCabin cabin = new ElevatorCabin(1, 150);
        PassengerRequest p1 = new PassengerRequest(1, 1, 7, 80, 100L);
        PassengerRequest p2 = new PassengerRequest(2, 1, 5, 80, 200L);
        PassengerRequest p3 = new PassengerRequest(3, 1, 4, 65, 300L);

        assertTrue(cabin.tryBoard(p1));
        assertFalse(cabin.tryBoard(p2));
        assertTrue(cabin.tryBoard(p3));
        assertTrue(cabin.verifyWeightWithinLimit());
        assertEquals(145, cabin.getCurrentWeightKg());
        assertEquals(2, cabin.getPassengerCount());

        assertEquals(Direction.UP, cabin.decideNextDirection(1, Direction.IDLE));
        assertEquals(Direction.UP, cabin.decideNextDirection(4, Direction.UP));

        List<PassengerRequest> offAt4 = cabin.unloadAtFloor(4);
        assertEquals(1, offAt4.size());
        assertEquals(p3.getId(), offAt4.get(0).getId());
        assertEquals(80, cabin.getCurrentWeightKg());

        cabin.addPickupStop(2);
        cabin.addPickupStop(8);
        assertEquals(Direction.DOWN, cabin.decideDestinationDirection(8, Direction.IDLE));
        cabin.retainPickupStops(floor -> floor == 2);
        assertFalse(cabin.hasStopAt(8));
        assertTrue(cabin.hasStopAt(2));
        assertEquals(Direction.UP, cabin.decideNextDirection(5, Direction.UP));
        assertEquals(Direction.DOWN, cabin.decideNextDirection(7, Direction.UP));

        List<PassengerRequest> offAt7 = cabin.unloadAtFloor(7);
        assertEquals(1, offAt7.size());
        assertEquals(0, cabin.getCurrentWeightKg());

        ElevatorSnapshot snap = cabin.snapshot(7, Direction.DOWN, ElevatorState.MOVING_DOWN, 6, 2, 1, 2);
        assertEquals(Set.of(2), snap.allPlannedStops());
        assertEquals(150, snap.remainingCapacityKg());
    }

    @Test
    void floorCallBoardMaintainsOrderAndThreadSafety() throws InterruptedException {
        FloorCallBoard board = new FloorCallBoard(10);
        PassengerRequest r1 = new PassengerRequest(1, 3, 8, 70, 100L);
        PassengerRequest r2 = new PassengerRequest(2, 3, 9, 80, 200L);
        PassengerRequest r3 = new PassengerRequest(3, 3, 1, 75, 50L);

        board.addCall(r1);
        board.addCall(r2);
        board.addCall(r3);

        assertEquals(3, board.getWaitingCount(3));
        assertEquals(Direction.DOWN, board.dominantWaitingDirection(3));

        PassengerRequest polled = board.pollFirst(3, Direction.UP);
        assertEquals(r1.getId(), polled.getId());
        board.requeueFront(polled);
        assertEquals(r1.getId(), board.pollFirst(3, Direction.UP).getId());
        assertEquals(r2.getId(), board.pollFirst(3, Direction.UP).getId());
        assertNull(board.pollFirst(3, Direction.UP));

        int threads = 8;
        int perThread = 100;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger idSeq = new AtomicInteger(100);

        for (int t = 0; t < threads; t++) {
            pool.submit(() -> {
                try {
                    start.await();
                    for (int i = 0; i < perThread; i++) {
                        int id = idSeq.incrementAndGet();
                        board.addCall(new PassengerRequest(id, 5, 10, 70, System.nanoTime()));
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        assertEquals(threads * perThread, board.getWaitingCount(5));

        FloorCallBoard capBoard = new FloorCallBoard(8);
        PassengerRequest heavy = new PassengerRequest(1000, 4, 7, 160, 10L);
        PassengerRequest light = new PassengerRequest(1001, 4, 6, 65, 25L);
        PassengerRequest downLight = new PassengerRequest(1002, 4, 1, 70, 20L);
        capBoard.addCall(heavy);
        capBoard.addCall(light);
        capBoard.addCall(downLight);

        assertEquals(Direction.DOWN, capBoard.dominantWaitingDirection(4, 100));
        assertFalse(capBoard.hasAnyFittingWaiting(4, 50));
        assertTrue(capBoard.hasAnyFittingWaiting(4, 100));
        assertEquals(light.getId(), capBoard.peekFirstFitting(4, Direction.UP, 100).getId());
        PassengerRequest polledLight = capBoard.pollFirstFitting(4, Direction.UP, 100);
        assertEquals(light.getId(), polledLight.getId());
        assertFalse(polledLight.tryAssign(1, 30L));
        polledLight.markOverloadRejected();
        assertTrue(polledLight.tryAssign(1, 40L));
        assertNull(capBoard.pollFirstFitting(4, Direction.UP, 100));
        assertFalse(capBoard.hasAnyFittingWaiting(4, 65));
        assertTrue(capBoard.remove(heavy));
        assertFalse(capBoard.hasWaiting(4, Direction.UP));
    }
}
