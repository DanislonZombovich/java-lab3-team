package ru.danis.elevator.model;

public final class PassengerRequest {
    public enum Status {
        WAITING,
        ASSIGNED,
        RIDING,
        DELIVERED,
        REJECTED_OVERWEIGHT
    }

    private final long id;
    private final int sourceFloor;
    private final int targetFloor;
    private final Direction direction;
    private final int weightKg;
    private final long createdAtNanos;

    private Status status;
    private boolean boarding;
    private int assignedElevatorId;
    private long assignedAtNanos;
    private long boardedAtNanos;
    private long completedAtNanos;
    private int overloadRejections;

    public PassengerRequest(long id, int sourceFloor, int targetFloor, int weightKg, long createdAtNanos) {
        if (id <= 0) {
            throw new IllegalArgumentException("id must be positive");
        }
        if (sourceFloor < 1 || targetFloor < 1) {
            throw new IllegalArgumentException("Floors must be >= 1");
        }
        if (weightKg <= 0) {
            throw new IllegalArgumentException("weightKg must be > 0");
        }
        this.id = id;
        this.sourceFloor = sourceFloor;
        this.targetFloor = targetFloor;
        this.direction = Direction.fromFloors(sourceFloor, targetFloor);
        this.weightKg = weightKg;
        this.createdAtNanos = createdAtNanos;
        this.status = Status.WAITING;
    }

    public long getId() {
        return id;
    }

    public int getSourceFloor() {
        return sourceFloor;
    }

    public int getTargetFloor() {
        return targetFloor;
    }

    public Direction getDirection() {
        return direction;
    }

    public int getWeightKg() {
        return weightKg;
    }

    public long getCreatedAtNanos() {
        return createdAtNanos;
    }

    public synchronized Status getStatus() {
        return status;
    }

    public synchronized int getAssignedElevatorId() {
        return assignedElevatorId;
    }

    public synchronized long getAssignedAtNanos() {
        return assignedAtNanos;
    }

    public synchronized long getBoardedAtNanos() {
        return boardedAtNanos;
    }

    public synchronized long getCompletedAtNanos() {
        return completedAtNanos;
    }

    public synchronized int getOverloadRejections() {
        return overloadRejections;
    }

    public synchronized boolean tryAssign(int elevatorId, long nowNanos) {
        if (!boarding && (status == Status.WAITING || status == Status.ASSIGNED)) {
            this.status = Status.ASSIGNED;
            this.assignedElevatorId = elevatorId;
            if (this.assignedAtNanos == 0L) {
                this.assignedAtNanos = nowNanos;
            }
            return true;
        }
        return false;
    }

    public synchronized void markBoardingAttempt() {
        this.boarding = true;
    }

    public synchronized void markAssigned(int elevatorId, long nowNanos) {
        tryAssign(elevatorId, nowNanos);
    }

    public synchronized void markBoarded(int elevatorId, long nowNanos) {
        this.boarding = false;
        this.status = Status.RIDING;
        this.assignedElevatorId = elevatorId;
        this.boardedAtNanos = nowNanos;
    }

    public synchronized void markDelivered(long nowNanos) {
        this.status = Status.DELIVERED;
        this.completedAtNanos = nowNanos;
    }

    public synchronized void markOverloadRejected() {
        this.boarding = false;
        this.overloadRejections++;
        this.status = Status.WAITING;
        this.assignedElevatorId = 0;
    }

    public synchronized void markPermanentlyRejected(long nowNanos) {
        this.status = Status.REJECTED_OVERWEIGHT;
        this.completedAtNanos = nowNanos;
    }

    public synchronized double getWaitTimeMs() {
        if (boardedAtNanos <= createdAtNanos) {
            return 0.0;
        }
        return (boardedAtNanos - createdAtNanos) / 1_000_000.0;
    }

    public synchronized double getRideTimeMs() {
        if (completedAtNanos <= boardedAtNanos || boardedAtNanos == 0L) {
            return 0.0;
        }
        return (completedAtNanos - boardedAtNanos) / 1_000_000.0;
    }

    public synchronized double getTotalTimeMs() {
        if (completedAtNanos <= createdAtNanos) {
            return 0.0;
        }
        return (completedAtNanos - createdAtNanos) / 1_000_000.0;
    }

    @Override
    public String toString() {
        return "Passenger#" + id + "[" + sourceFloor + "->" + targetFloor + ", " + weightKg + "kg, " + getStatus() + "]";
    }
}
