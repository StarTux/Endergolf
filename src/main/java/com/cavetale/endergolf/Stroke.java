package com.cavetale.endergolf;

import java.time.Instant;
import lombok.Data;
import org.bukkit.util.Vector;

@Data
public final class Stroke {
    private static final double REFERENCE_POWER = 0.4;
    private static final double POWER_PER_DEGREE = 0.05;
    private static final double MIN_POWER = 0.02;
    static final double MAX_SPEED = 2.5;

    private final Instant startTime;
    private final Instant endTime;
    private Vector aimDirection;
    private float aimPitch;
    private int aimTick;

    public void lockAim(final Vector direction, final float pitch, final int tick) {
        aimDirection = direction;
        aimPitch = Math.clamp(pitch, -78.0f, 82.4f);
        aimTick = tick;
    }

    public double getPower(final float pitch) {
        return aimDirection == null ? REFERENCE_POWER
            : Math.clamp(REFERENCE_POWER + (aimPitch - pitch) * POWER_PER_DEGREE, MIN_POWER, 1.0);
    }
}
