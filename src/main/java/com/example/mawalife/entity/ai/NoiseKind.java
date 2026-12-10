package com.example.mawalife.entity.ai;

/** A local stimulus. Hearing a sound carries a location, not an attack target. */
public enum NoiseKind {
    FOOTSTEP(7, 0.52, false),
    SPRINT(14, 0.7, false),
    SNEAK(2.5, 0.38, false),
    BLOCK(14, 0.8, false),
    IMPACT(11, 1.0, false),
    ATTACK(19, 1.25, true),
    SHOT(23, 1.2, true),
    DEATH(23, 1.5, true),
    EXPLOSION(48, 1.8, true);

    private final double radius;
    private final double strength;
    private final boolean urgent;

    NoiseKind(double radius, double strength, boolean urgent) {
        this.radius = radius;
        this.strength = strength;
        this.urgent = urgent;
    }

    public double radius() {
        return radius;
    }

    public double strength() {
        return strength;
    }

    public boolean urgent() {
        return urgent;
    }
}
