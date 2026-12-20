package ru.danis.elevator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.danis.elevator.core.ElevatorCabin;
import ru.danis.elevator.core.FloorCallBoard;
import ru.danis.elevator.core.SimulationEventListener;
import ru.danis.elevator.engine.BuildingSimulation;
import ru.danis.elevator.engine.ElevatorWorker;
import ru.danis.elevator.engine.OptimalLookDispatcher;
import ru.danis.elevator.model.Direction;
import ru.danis.elevator.model.ElevatorSnapshot;
import ru.danis.elevator.model.ElevatorState;
import ru.danis.elevator.model.PassengerRequest;
import ru.danis.elevator.model.SimulationConfig;
import ru.danis.elevator.report.ConsoleTraceListener;
import ru.danis.elevator.report.SimulationMetrics;
import ru.danis.elevator.report.SimulationReport;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IntegrationSimulationTest {

    @Test
    void enRoutePickupServesIntermediateCallWithoutOvershooting() throws InterruptedException {
        SimulationConfig config = SimulationConfig.builder()
                .floors(10)
                .elevatorCount(1)
                .uniformCapacityKg(500)
                .totalPassengers(2)
                .floorTravelTimeMs(15)
                .doorOperationTimeMs(9)
                .build();

        FloorCallBoard board = new FloorCallBoard(10);
        ElevatorCabin cabin = new ElevatorCabin(1, 500);
        List<Integer> visitedFloors = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch deliveredLatch = new CountDownLatch(2);

        SimulationEventListener listener = new SimulationEventListener() {
            @Override
            public void onDoorsOpened(int elevatorId, int floor, int passengersInCabin, int currentWeightKg, int maxWeightKg) {
                visitedFloors.add(floor);
            }
        };

        ElevatorWorker worker = new ElevatorWorker(
                cabin,
                board,
                config,
                listener,
                p -> deliveredLatch.countDown(),
                () -> {}
        );

        PassengerRequest first = new PassengerRequest(1, 1, 9, 70, System.nanoTime());
        board.addCall(first);
        worker.assignPickup(1);

        Thread t = new Thread(worker, "elevator-1");
        t.start();

        Thread.sleep(25);
        PassengerRequest enRoute = new PassengerRequest(2, 4, 8, 70, System.nanoTime());
        board.addCall(enRoute);
        worker.assignPickup(4);

        assertTrue(deliveredLatch.await(5, TimeUnit.SECONDS));
        worker.requestStop();
        t.join(2000);

        int idx4 = visitedFloors.indexOf(4);
        int idx8 = visitedFloors.indexOf(8);
        int idx9 = visitedFloors.indexOf(9);
        assertTrue(idx4 >= 0 && idx8 > idx4 && idx9 > idx8,
                "Expected stop order 1 -> 4 -> 8 -> 9, got: " + visitedFloors);
    }

    @Test
    void fullSimulationGeneratesAccurateMetricsAndReportFile(@TempDir Path tempDir) throws Exception {
        Path reportFile = tempDir.resolve("report.txt");
        Main.CliOptions options = Main.parseArgs(new String[]{
                "--floors", "10",
                "--elevators", "3",
                "--capacities", "150,300,500",
                "--passengers", "28",
                "--min-interval", "1",
                "--max-interval", "4",
                "--min-weight", "60",
                "--max-weight", "120",
                "--travel-ms", "2",
                "--door-ms", "2",
                "--seed", "321",
                "--report", reportFile.toString()
        });

        assertFalse(options.interactive());
        assertFalse(options.helpRequested());

        SimulationMetrics metrics = new SimulationMetrics();
        ByteArrayOutputStream traceBuffer = new ByteArrayOutputStream();
        ConsoleTraceListener traceListener = new ConsoleTraceListener(
                new PrintStream(traceBuffer, true, StandardCharsets.UTF_8),
                true,
                metrics
        );

        BuildingSimulation sim = new BuildingSimulation(
                options.config(),
                new OptimalLookDispatcher(),
                traceListener
        );
        BuildingSimulation.SimulationResult result = sim.runSimulation();
        SimulationMetrics.Summary summary = metrics.summarize(result);

        assertEquals(28, summary.totalRequests());
        assertEquals(28, summary.deliveredCount());
        assertEquals(0, summary.rejectedOverweightCount());
        assertTrue(summary.avgWaitMs() >= 0.0);
        assertTrue(summary.p95WaitMs() >= summary.minWaitMs());
        assertTrue(summary.maxWaitMs() >= summary.p95WaitMs());

        SimulationReport report = new SimulationReport();
        String formatted = report.format(summary);
        assertTrue(formatted.contains("ИТОГОВЫЙ ОТЧЁТ СИМУЛЯЦИИ ЛИФТОВ"));
        assertTrue(formatted.contains("#1"));
        assertTrue(formatted.contains("#2"));
        assertTrue(formatted.contains("#3"));

        report.writeToFile(reportFile, summary);
        assertTrue(Files.exists(reportFile));
        assertEquals(formatted, Files.readString(reportFile, StandardCharsets.UTF_8));
        assertTrue(traceBuffer.toString(StandardCharsets.UTF_8).contains("Старт симуляции"));
    }

    @Test
    void passengerExceedingAllCapacitiesIsRejectedWithoutHanging() throws InterruptedException {
        SimulationConfig config = SimulationConfig.builder()
                .floors(5)
                .elevatorCount(2)
                .elevatorCapacitiesKg(List.of(100, 150))
                .totalPassengers(5)
                .arrivalIntervalMs(1, 2)
                .passengerWeightKg(200, 220)
                .floorTravelTimeMs(1)
                .doorOperationTimeMs(1)
                .randomSeed(7L)
                .build();

        SimulationMetrics metrics = new SimulationMetrics();
        BuildingSimulation sim = new BuildingSimulation(config, new OptimalLookDispatcher(), metrics);
        BuildingSimulation.SimulationResult result = sim.runSimulation();
        SimulationMetrics.Summary summary = metrics.summarize(result);

        assertEquals(5, summary.totalRequests());
        assertEquals(0, summary.deliveredCount());
        assertEquals(5, summary.rejectedOverweightCount());
    }

    @Test
    void cliHelpAndMainReportExecutionWorkCleanly(@TempDir Path tempDir) throws Exception {
        Main.CliOptions helpOpts = Main.parseArgs(new String[]{"--help"});
        assertTrue(helpOpts.helpRequested());
        assertTrue(Main.parseArgs(new String[]{"-h"}).helpRequested());

        Main.CliOptions interactiveOpts = Main.parseArgs(new String[0]);
        assertTrue(interactiveOpts.interactive());
        assertTrue(Main.parseArgs(new String[]{"-i"}).interactive());
        assertThrows(IllegalArgumentException.class, () -> Main.parseCapacities("500,", 2, 630));

        Path reportFile = tempDir.resolve("nested").resolve("cli-report.txt");
        Main.main(new String[]{
                "--floors", "5",
                "--elevators", "2",
                "--capacities", "400",
                "--passengers", "8",
                "--min-interval", "1",
                "--max-interval", "2",
                "--travel-ms", "1",
                "--door-ms", "1",
                "--seed", "11",
                "--report", reportFile.toString()
        });
        assertTrue(Files.exists(reportFile));
        String content = Files.readString(reportFile, StandardCharsets.UTF_8);
        assertTrue(content.contains("Доставлено пассажиров:      8"));
    }

    @Test
    void interactiveEofExitsWithoutUnhandledException() throws Exception {
        InputStream prevIn = System.in;
        PrintStream prevOut = System.out;
        PrintStream prevErr = System.err;
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        try {
            System.setIn(new ByteArrayInputStream("1\n".getBytes(StandardCharsets.UTF_8)));
            System.setOut(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
            System.setErr(new PrintStream(errBuf, true, StandardCharsets.UTF_8));
            Main.main(new String[0]);
        } finally {
            System.setIn(prevIn);
            System.setOut(prevOut);
            System.setErr(prevErr);
        }
        assertTrue(errBuf.toString(StandardCharsets.UTF_8).contains("Ошибка параметров:"));
    }

    @Test
    void interactiveHandlesUtf8BomAndRunsSimulation() throws Exception {
        InputStream prevIn = System.in;
        PrintStream prevOut = System.out;
        PrintStream prevErr = System.err;
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        String input = "\uFEFF6\n2\n400\n5\n1\n2\n60\n90\n2\n3\nда\n";
        try {
            System.setIn(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
            System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));
            System.setErr(new PrintStream(errBuf, true, StandardCharsets.UTF_8));
            Main.main(new String[0]);
        } finally {
            System.setIn(prevIn);
            System.setOut(prevOut);
            System.setErr(prevErr);
        }
        assertEquals("", errBuf.toString(StandardCharsets.UTF_8).trim());
        String output = outBuf.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("Старт симуляции"));
        assertTrue(output.contains("Доставлено пассажиров:      5"));
    }

    @Test
    void simulationMetricsHandlesEmptyAndMixedRequestsAccurately() {
        SimulationConfig config = SimulationConfig.builder().build();
        SimulationMetrics emptyMetrics = new SimulationMetrics();
        SimulationMetrics.Summary emptySummary = emptyMetrics.summarize(
                new BuildingSimulation.SimulationResult(config, List.of(), List.of(), 12.5)
        );
        assertEquals(0, emptySummary.totalRequests());
        assertEquals(0, emptySummary.deliveredCount());
        assertEquals(0, emptySummary.rejectedOverweightCount());
        assertEquals(0.0, emptySummary.minWaitMs(), 0.0001);
        assertEquals(0.0, emptySummary.avgWaitMs(), 0.0001);
        assertEquals(0.0, emptySummary.p95WaitMs(), 0.0001);
        assertEquals(0.0, emptySummary.maxWaitMs(), 0.0001);
        assertEquals(0.0, emptySummary.avgRideMs(), 0.0001);
        assertEquals(0.0, emptySummary.maxRideMs(), 0.0001);
        assertEquals(0.0, emptySummary.avgTotalMs(), 0.0001);
        assertEquals(0L, emptySummary.totalFloorsTraveled());
        assertEquals(0L, emptySummary.totalDoorCycles());
        assertEquals(0L, emptySummary.overloadEventsTotal());
        assertEquals(0L, emptySummary.dispatchAssignments());

        PassengerRequest slow = new PassengerRequest(1, 1, 5, 70, 0L);
        slow.markBoarded(1, 30_000_000L);
        slow.markDelivered(40_000_000L);

        PassengerRequest fast = new PassengerRequest(2, 2, 4, 70, 0L);
        fast.markBoarded(1, 10_000_000L);
        fast.markDelivered(30_000_000L);

        PassengerRequest rejected = new PassengerRequest(3, 1, 3, 900, 0L);
        rejected.markPermanentlyRejected(5_000_000L);

        PassengerRequest waiting = new PassengerRequest(4, 3, 6, 75, 0L);

        ElevatorSnapshot s1 = new ElevatorSnapshot(
                1, 5, Direction.IDLE, ElevatorState.IDLE,
                0, 630, 0, java.util.Set.of(), java.util.Set.of(),
                12, 2, 1, 4
        );
        ElevatorSnapshot s2 = new ElevatorSnapshot(
                2, 1, Direction.IDLE, ElevatorState.IDLE,
                0, 630, 0, java.util.Set.of(), java.util.Set.of(),
                5, 0, 2, 3
        );

        SimulationMetrics metrics = new SimulationMetrics();
        metrics.onCallAssigned(slow, 1, 10.0);
        metrics.onCallAssigned(fast, 1, 15.0);

        SimulationMetrics.Summary summary = metrics.summarize(
                new BuildingSimulation.SimulationResult(
                        config,
                        List.of(slow, fast, rejected, waiting),
                        List.of(s1, s2),
                        100.0
                )
        );

        assertEquals(4, summary.totalRequests());
        assertEquals(2, summary.deliveredCount());
        assertEquals(1, summary.rejectedOverweightCount());
        assertEquals(10.0, summary.minWaitMs(), 0.0001);
        assertEquals(20.0, summary.avgWaitMs(), 0.0001);
        assertEquals(30.0, summary.p95WaitMs(), 0.0001);
        assertEquals(30.0, summary.maxWaitMs(), 0.0001);
        assertEquals(15.0, summary.avgRideMs(), 0.0001);
        assertEquals(20.0, summary.maxRideMs(), 0.0001);
        assertEquals(35.0, summary.avgTotalMs(), 0.0001);
        assertEquals(17L, summary.totalFloorsTraveled());
        assertEquals(7L, summary.totalDoorCycles());
        assertEquals(3L, summary.overloadEventsTotal());
        assertEquals(2L, summary.dispatchAssignments());
    }

    @Test
    void simulationMetricsComputesP95AcrossTwentySamples() {
        SimulationConfig config = SimulationConfig.builder().build();
        List<PassengerRequest> requests = new ArrayList<>();
        for (int i = 20; i >= 1; i--) {
            PassengerRequest req = new PassengerRequest(i, 1, 5, 70, 0L);
            req.markBoarded(1, i * 1_000_000L);
            req.markDelivered((i + 5) * 1_000_000L);
            requests.add(req);
        }
        SimulationMetrics metrics = new SimulationMetrics();
        SimulationMetrics.Summary summary = metrics.summarize(
                new BuildingSimulation.SimulationResult(config, requests, List.of(), 50.0)
        );
        assertEquals(1.0, summary.minWaitMs(), 0.0001);
        assertEquals(10.5, summary.avgWaitMs(), 0.0001);
        assertEquals(19.0, summary.p95WaitMs(), 0.0001);
        assertEquals(20.0, summary.maxWaitMs(), 0.0001);
    }
}
