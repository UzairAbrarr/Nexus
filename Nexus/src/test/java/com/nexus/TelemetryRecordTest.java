package com.nexus;

import com.nexus.model.HealthLevel;
import com.nexus.model.ServerStatus;
import com.nexus.model.TelemetryRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Black-box tests of the immutable {@link TelemetryRecord} using equivalence partitioning and boundary value analysis.
 *
 * <pre>
 * Partitions for temperature : below range (&lt;-50) | in range [-50,200] | above range (&gt;200) | NaN
 * Partitions for cpu / memory: below 0 | [0,100] | above 100
 * Boundaries tested          : -50, 200, 0, 100 (valid) and just outside each (invalid)
 * </pre>
 */
class TelemetryRecordTest {

    private static TelemetryRecord make(double temp, double cpu, double mem, double power, double cap) {
        return new TelemetryRecord(1, "S01", "R1", "A", temp, cpu, mem, power, 3, cap, 0, ServerStatus.ONLINE);
    }

    @Test
    @DisplayName("valid typical record is accepted")
    void validTypical() {
        TelemetryRecord r = make(40, 50, 60, 300, 100);
        assertEquals(40, r.temperature(), 1e-9);
        assertEquals(HealthLevel.NORMAL, r.health());
    }

    @Test
    @DisplayName("temperature boundaries")
    void temperatureBoundaries() {
        make(-50, 0, 0, 0, 100);
        make(200, 0, 0, 0, 100);
        assertThrows(IllegalArgumentException.class, () -> make(-50.01, 0, 0, 0, 100));
        assertThrows(IllegalArgumentException.class, () -> make(200.01, 0, 0, 0, 100));
        assertThrows(IllegalArgumentException.class, () -> make(Double.NaN, 0, 0, 0, 100));
    }

    @Test
    @DisplayName("cpu / memory / cap boundaries")
    void percentBoundaries() {
        make(30, 0, 0, 0, 0);
        make(30, 100, 100, 0, 100);
        assertThrows(IllegalArgumentException.class, () -> make(30, -0.01, 0, 0, 100));
        assertThrows(IllegalArgumentException.class, () -> make(30, 100.01, 0, 0, 100));
        assertThrows(IllegalArgumentException.class, () -> make(30, 0, -1, 0, 100));
        assertThrows(IllegalArgumentException.class, () -> make(30, 0, 101, 0, 100));
        assertThrows(IllegalArgumentException.class, () -> make(30, 0, 0, 0, 100.5));
    }

    @Test
    @DisplayName("negative power and null / blank ids are rejected")
    void powerAndIds() {
        assertThrows(IllegalArgumentException.class, () -> make(30, 0, 0, -1, 100));
        assertThrows(NullPointerException.class, () -> new TelemetryRecord(1, null, "R1", "A", 30, 0, 0, 0, 0, 100, 0, ServerStatus.ONLINE));
        assertThrows(IllegalArgumentException.class, () -> new TelemetryRecord(1, " ", "R1", "A", 30, 0, 0, 0, 0, 100, 0, ServerStatus.ONLINE));
        assertThrows(IllegalArgumentException.class, () -> new TelemetryRecord(-1, "S01", "R1", "A", 30, 0, 0, 0, 0, 100, 0, ServerStatus.ONLINE));
    }

    @Test
    @DisplayName("health classification at the thresholds")
    void healthBoundaries() {
        assertEquals(HealthLevel.NORMAL, make(69.99, 10, 10, 100, 100).health());
        assertEquals(HealthLevel.WARNING, make(70, 10, 10, 100, 100).health());
        assertEquals(HealthLevel.WARNING, make(84.99, 10, 10, 100, 100).health());
        assertEquals(HealthLevel.CRITICAL, make(85, 10, 10, 100, 100).health());
        TelemetryRecord failed = new TelemetryRecord(1, "S01", "R1", "A", 20, 0, 0, 15, 0, 100, 3, ServerStatus.FAILED);
        assertEquals(HealthLevel.OFFLINE, failed.health());
    }
}
