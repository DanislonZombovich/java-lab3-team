package ru.danis.elevator.engine;

import ru.danis.elevator.model.PassengerRequest;
import ru.danis.elevator.model.SimulationConfig;

import java.util.Random;
import java.util.function.Consumer;

public final class PassengerGenerator implements Runnable {
    private final SimulationConfig config;
    private final Consumer<PassengerRequest> requestSink;
    private final Runnable completionCallback;
    private final Random random;

    public PassengerGenerator(
            SimulationConfig config,
            Consumer<PassengerRequest> requestSink,
            Runnable completionCallback
    ) {
        this.config = config;
        this.requestSink = requestSink;
        this.completionCallback = completionCallback;
        this.random = new Random(config.getRandomSeed());
    }

    @Override
    public void run() {
        try {
            int floors = config.getFloors();
            int total = config.getTotalPassengers();
            long minInterval = config.getMinArrivalIntervalMs();
            long maxInterval = config.getMaxArrivalIntervalMs();
            int minWeight = config.getMinPassengerWeightKg();
            int maxWeight = config.getMaxPassengerWeightKg();

            for (long id = 1; id <= total; id++) {
                if (Thread.currentThread().isInterrupted()) {
                    break;
                }
                int sourceFloor = 1 + random.nextInt(floors);
                int targetFloor;
                do {
                    targetFloor = 1 + random.nextInt(floors);
                } while (targetFloor == sourceFloor);

                int weightSpan = maxWeight - minWeight + 1;
                int weightKg = minWeight + random.nextInt(weightSpan);

                PassengerRequest request = new PassengerRequest(
                        id,
                        sourceFloor,
                        targetFloor,
                        weightKg,
                        System.nanoTime()
                );
                requestSink.accept(request);

                if (id < total && maxInterval > 0) {
                    long delay = minInterval;
                    if (maxInterval > minInterval) {
                        delay += (long) (random.nextDouble() * (maxInterval - minInterval + 1));
                    }
                    if (delay > 0) {
                        ElevatorWorker.sleepMillis(delay);
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            completionCallback.run();
        }
    }
}
