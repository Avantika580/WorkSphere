package com.worksphere.backend.organization;

public enum Role {
    MEMBER(1),
    ADMIN(2),
    OWNER(3);

    private final int rank;

    Role(int rank) {
        this.rank = rank;
    }

    public boolean atLeast(Role other) {
        return rank >= other.rank;
    }

    public boolean higherThan(Role other) {
        return rank > other.rank;
    }
}
