package com.nexus.sim;

import com.nexus.model.DataCenter;
import com.nexus.model.DataCenterSnapshot;
import com.nexus.model.EventLevel;
import com.nexus.model.ServerStatus;
import com.nexus.model.SimNote;
import com.nexus.model.TelemetryRecord;
import com.nexus.model.ZoneTelemetry;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Generates abnormal events (temperature spikes, traffic surges, cooling and server failures), either randomly with a
 * seeded generator (repeatable demos / tests) or on request. Not thread-safe by itself: the engine serialises access.
 */
public final class EventInjector {
    private final DataCenter dc;
    private Random rng;
    private final double probabilityPerTick;
    private volatile int minGapTicks;
    private int ticksSinceLast;

    /**
     * Creates an injector with no minimum gap between random events.
     *
     * @param dc                 environment to disturb
     * @param seed               random seed (same seed &rArr; same event sequence)
     * @param probabilityPerTick chance in [0,1] that an event occurs in a tick
     */
    public EventInjector(DataCenter dc, long seed, double probabilityPerTick) {
        this(dc, seed, probabilityPerTick, 0);
    }

    /**
     * @param dc                 environment to disturb
     * @param seed               random seed (same seed &rArr; same event sequence)
     * @param probabilityPerTick chance in [0,1] that an event occurs in a tick once the gap has elapsed
     * @param minGapTicks        minimum number of ticks between two events, &gt;= 0 (keeps incidents readable for a human)
     * @throws IllegalArgumentException if minGapTicks &lt; 0
     */
    public EventInjector(DataCenter dc, long seed, double probabilityPerTick, int minGapTicks) {
        if (minGapTicks < 0) throw new IllegalArgumentException("minGapTicks < 0");
        this.dc = dc;
        this.rng = new Random(seed ^ 0x5DEECE66DL);
        this.probabilityPerTick = probabilityPerTick;
        this.minGapTicks = minGapTicks;
        this.ticksSinceLast = minGapTicks;
    }

    /** Restarts the random sequence and the gap counter. */
    public void reseed(long seed) {
        this.rng = new Random(seed ^ 0x5DEECE66DL);
        this.ticksSinceLast = 0;
    }

    /**
     * @param ticks minimum number of ticks between two events, &gt;= 0
     * @throws IllegalArgumentException if ticks &lt; 0
     */
    public void setMinGapTicks(int ticks) {
        if (ticks < 0) throw new IllegalArgumentException("minGapTicks < 0");
        this.minGapTicks = ticks;
    }

    /** @return minimum number of ticks between two events */
    public int minGapTicks() { return minGapTicks; }

    /** Restarts the gap counter, e.g. after an operator injected an event by hand. */
    public void markInjected() { this.ticksSinceLast = 0; }

    /**
     * Possibly injects one random event. No event is generated until at least {@code minGapTicks} ticks have passed
     * since the previous one.
     *
     * @return notes describing the injected event (empty if none)
     */
    public List<SimNote> maybeInject() {
        List<SimNote> notes = new ArrayList<>();
        ticksSinceLast++;
        if (ticksSinceLast < minGapTicks) return notes;
        if (rng.nextDouble() >= probabilityPerTick) return notes;
        double r = rng.nextDouble();
        InjectionType type = r < 0.32 ? InjectionType.SPIKE : r < 0.64 ? InjectionType.SURGE
                : r < 0.80 ? InjectionType.COOLING_FAILURE : InjectionType.SERVER_FAILURE;
        DataCenterSnapshot snap = dc.snapshot();
        if (type == InjectionType.COOLING_FAILURE && snap.zones().stream().anyMatch(ZoneTelemetry::coolingFailed)) type = InjectionType.SPIKE;
        if (type == InjectionType.SERVER_FAILURE && snap.count(ServerStatus.FAILED) >= 2) type = InjectionType.SURGE;
        try {
            String msg = inject(type, null);
            notes.add(new SimNote(EventLevel.WARN, "", "Event injected: " + msg));
            ticksSinceLast = 0;
        } catch (RuntimeException ignored) {
            // nothing eligible this tick
        }
        return notes;
    }

    /**
     * Injects an event.
     *
     * @param type   kind of event
     * @param target server id (SPIKE, SURGE, SERVER_FAILURE) or zone id (COOLING_FAILURE); null or blank picks randomly
     * @return description of what happened
     * @throws IllegalArgumentException if the target does not exist
     * @throws IllegalStateException    if the target is not eligible (for example failing an already failed server)
     */
    public String inject(InjectionType type, String target) {
        DataCenterSnapshot snap = dc.snapshot();
        boolean random = target == null || target.isBlank();
        switch (type) {
            case SPIKE -> {
                String id = random ? pickServer(snap, true) : target;
                double delta = 42 + rng.nextDouble() * 16;
                dc.injectSpike(id, delta);
                return "temperature spike +" + Math.round(delta) + "°C on " + id;
            }
            case SURGE -> {
                String id = random ? pickServer(snap, true) : target;
                double cpu = 45 + rng.nextDouble() * 20;
                int ticks = 14 + rng.nextInt(10);
                dc.injectSurge(id, cpu, ticks);
                return "traffic surge +" + Math.round(cpu) + "% cpu on " + id + " for " + ticks + " ticks";
            }
            case SERVER_FAILURE -> {
                String id = random ? pickServer(snap, true) : target;
                dc.failServer(id);
                return "hardware failure of " + id;
            }
            case COOLING_FAILURE -> {
                String zid;
                if (random) {
                    List<ZoneTelemetry> ok = snap.zones().stream().filter(z -> !z.coolingFailed()).toList();
                    if (ok.isEmpty()) throw new IllegalStateException("all cooling units already failed");
                    zid = ok.get(rng.nextInt(ok.size())).zoneId();
                } else {
                    zid = target;
                }
                int ticks = 28 + rng.nextInt(16);
                dc.failCooling(zid, ticks);
                return "cooling unit failure in zone " + zid;
            }
        }
        throw new IllegalArgumentException("unknown type");
    }

    private String pickServer(DataCenterSnapshot snap, boolean onlineOnly) {
        List<TelemetryRecord> pool = snap.servers().stream().filter(s -> !onlineOnly || s.status() == ServerStatus.ONLINE).toList();
        if (pool.isEmpty()) throw new IllegalStateException("no eligible server");
        return pool.get(rng.nextInt(pool.size())).serverId();
    }
}
