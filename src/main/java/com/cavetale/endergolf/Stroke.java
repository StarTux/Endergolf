package com.cavetale.endergolf;

import java.time.Instant;
import lombok.Data;

@Data
public final class Stroke {
    private final Instant startTime;
    private final Instant endTime;
}
