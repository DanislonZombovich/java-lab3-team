package ru.danis.elevator.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class SimulationConfig {
    private final int floors;
    private final int elevatorCount;
    private final List<Integer> elevatorCapacitiesKg;
    private final int totalPassengers;
    private final long minArrivalIntervalMs;
    private final long maxArrivalIntervalMs;
    private final int minPassengerWeightKg;
    private final int maxPassengerWeightKg;
    private final long floorTravelTimeMs;
    private final long doorOperationTimeMs;
    private final long randomSeed;

    private SimulationConfig(Builder builder, List<Integer> effectiveCapacities) {
        this.floors = builder.floors;
        this.elevatorCount = builder.elevatorCount;
        this.elevatorCapacitiesKg = List.copyOf(effectiveCapacities);
        this.totalPassengers = builder.totalPassengers;
        this.minArrivalIntervalMs = builder.minArrivalIntervalMs;
        this.maxArrivalIntervalMs = builder.maxArrivalIntervalMs;
        this.minPassengerWeightKg = builder.minPassengerWeightKg;
        this.maxPassengerWeightKg = builder.maxPassengerWeightKg;
        this.floorTravelTimeMs = builder.floorTravelTimeMs;
        this.doorOperationTimeMs = builder.doorOperationTimeMs;
        this.randomSeed = builder.randomSeed;
    }

    public static Builder builder() {
        return new Builder();
    }

    public int getFloors() {
        return floors;
    }

    public int getElevatorCount() {
        return elevatorCount;
    }

    public List<Integer> getElevatorCapacitiesKg() {
        return elevatorCapacitiesKg;
    }

    public int getElevatorCapacityKg(int elevatorId) {
        if (elevatorId < 1 || elevatorId > elevatorCount) {
            throw new IllegalArgumentException("Invalid elevatorId: " + elevatorId);
        }
        return elevatorCapacitiesKg.get(elevatorId - 1);
    }

    public int getMaxElevatorCapacityKg() {
        return elevatorCapacitiesKg.stream().mapToInt(Integer::intValue).max().orElse(0);
    }

    public int getTotalPassengers() {
        return totalPassengers;
    }

    public long getMinArrivalIntervalMs() {
        return minArrivalIntervalMs;
    }

    public long getMaxArrivalIntervalMs() {
        return maxArrivalIntervalMs;
    }

    public int getMinPassengerWeightKg() {
        return minPassengerWeightKg;
    }

    public int getMaxPassengerWeightKg() {
        return maxPassengerWeightKg;
    }

    public long getFloorTravelTimeMs() {
        return floorTravelTimeMs;
    }

    public long getDoorOperationTimeMs() {
        return doorOperationTimeMs;
    }

    public long getRandomSeed() {
        return randomSeed;
    }

    public static final class Builder {
        private int floors = 12;
        private int elevatorCount = 3;
        private List<Integer> elevatorCapacitiesKg = List.of(450, 630, 800);
        private Integer uniformCapacityKg;
        private int totalPassengers = 40;
        private long minArrivalIntervalMs = 80;
        private long maxArrivalIntervalMs = 260;
        private int minPassengerWeightKg = 50;
        private int maxPassengerWeightKg = 110;
        private long floorTravelTimeMs = 120;
        private long doorOperationTimeMs = 90;
        private long randomSeed = 42L;

        public Builder floors(int floors) {
            this.floors = floors;
            return this;
        }

        public Builder elevatorCount(int elevatorCount) {
            this.elevatorCount = elevatorCount;
            return this;
        }

        public Builder uniformCapacityKg(int capacityKg) {
            if (capacityKg <= 0) {
                throw new IllegalArgumentException("Capacity must be positive");
            }
            this.uniformCapacityKg = capacityKg;
            this.elevatorCapacitiesKg = null;
            return this;
        }

        public Builder elevatorCapacitiesKg(List<Integer> capacitiesKg) {
            Objects.requireNonNull(capacitiesKg, "capacitiesKg must not be null");
            this.uniformCapacityKg = null;
            this.elevatorCapacitiesKg = new ArrayList<>(capacitiesKg);
            return this;
        }

        public Builder totalPassengers(int totalPassengers) {
            this.totalPassengers = totalPassengers;
            return this;
        }

        public Builder arrivalIntervalMs(long minMs, long maxMs) {
            this.minArrivalIntervalMs = minMs;
            this.maxArrivalIntervalMs = maxMs;
            return this;
        }

        public Builder passengerWeightKg(int minKg, int maxKg) {
            this.minPassengerWeightKg = minKg;
            this.maxPassengerWeightKg = maxKg;
            return this;
        }

        public Builder floorTravelTimeMs(long floorTravelTimeMs) {
            this.floorTravelTimeMs = floorTravelTimeMs;
            return this;
        }

        public Builder doorOperationTimeMs(long doorOperationTimeMs) {
            this.doorOperationTimeMs = doorOperationTimeMs;
            return this;
        }

        public Builder randomSeed(long randomSeed) {
            this.randomSeed = randomSeed;
            return this;
        }

        public SimulationConfig build() {
            if (floors < 2) {
                throw new IllegalArgumentException("floors must be >= 2");
            }
            if (elevatorCount < 1) {
                throw new IllegalArgumentException("elevatorCount must be >= 1");
            }
            List<Integer> effectiveCapacities = uniformCapacityKg != null
                    ? Collections.nCopies(elevatorCount, uniformCapacityKg)
                    : elevatorCapacitiesKg;
            if (effectiveCapacities == null || effectiveCapacities.size() != elevatorCount) {
                int actualSize = effectiveCapacities == null ? 0 : effectiveCapacities.size();
                throw new IllegalArgumentException(
                        "elevatorCapacitiesKg size (" + actualSize
                                + ") must match elevatorCount (" + elevatorCount + ")");
            }
            for (int cap : effectiveCapacities) {
                if (cap <= 0) {
                    throw new IllegalArgumentException("Each elevator capacity must be > 0, got: " + cap);
                }
            }
            if (totalPassengers < 1) {
                throw new IllegalArgumentException("totalPassengers must be >= 1");
            }
            if (minArrivalIntervalMs < 0 || maxArrivalIntervalMs < minArrivalIntervalMs) {
                throw new IllegalArgumentException("Invalid arrival interval bounds");
            }
            if (minPassengerWeightKg <= 0 || maxPassengerWeightKg < minPassengerWeightKg) {
                throw new IllegalArgumentException("Invalid passenger weight bounds");
            }
            if (floorTravelTimeMs < 0) {
                throw new IllegalArgumentException("floorTravelTimeMs must be >= 0");
            }
            if (doorOperationTimeMs < 0) {
                throw new IllegalArgumentException("doorOperationTimeMs must be >= 0");
            }
            return new SimulationConfig(this, effectiveCapacities);
        }
    }
}
