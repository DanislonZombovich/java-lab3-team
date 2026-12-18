package ru.danis.elevator.model;

public enum Direction {
    UP,
    DOWN,
    IDLE;

    public static Direction fromFloors(int sourceFloor, int targetFloor) {
        if (targetFloor > sourceFloor) {
            return UP;
        }
        if (targetFloor < sourceFloor) {
            return DOWN;
        }
        throw new IllegalArgumentException("Source and target floors must differ: " + sourceFloor);
    }

    public Direction opposite() {
        return switch (this) {
            case UP -> DOWN;
            case DOWN -> UP;
            case IDLE -> IDLE;
        };
    }
}
