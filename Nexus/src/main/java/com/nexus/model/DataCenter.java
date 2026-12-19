package com.nexus.model;

import com.nexus.routing.Route;
import com.nexus.routing.Topology;
import com.nexus.routing.TopologyRouter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * The simulated data center: racks, servers, cooling zones and workloads. This is the central mutable
 * <b>abstract data type</b> of NEXUS and the only object whose state agents can change -- and only through its
 * validated public operations.
 *
 * <h2>Abstraction function</h2>
 * AF(servers, racks, zones, tick) = a data center in which every {@code ServerNode} is a physical server mounted in
 * rack {@code rackId}, cooled by zone {@code zoneId}, running the workloads in its list at temperature {@code temp};
 * every {@code ZoneNode} is a cooling unit with commanded output {@code cooling} percent; the simulated clock reads
 * {@code tick}.
 *
 * <h2>Representation invariant</h2>
 * <ol>
 *   <li>servers, racks, zones are non-empty and every key equals the id stored in its value;</li>
 *   <li>every server's rack exists and the server's zoneId equals that rack's zoneId; every rack's zone exists;</li>
 *   <li>every server id listed by a rack / zone exists and belongs to it;</li>
 *   <li>temperature in [-50,200]; cpu, mem in [0,100]; throttle in [MIN_THROTTLE,100]; power &gt;= 0;</li>
 *   <li>a FAILED or REBOOTING server has cpu == 0;</li>
 *   <li>every workload id occurs on exactly one server (no duplication, no loss);</li>
 *   <li>zone cooling in [MIN_COOLING,MAX_COOLING]; failedTicks == 0 when the zone is not failed;</li>
 *   <li>tick &gt;= 0.</li>
 * </ol>
 *
 * <h2>Thread safety</h2>
 * All state is guarded by one {@link ReentrantReadWriteLock}: queries take the read lock, mutations the write lock.
 * Check-then-act sequences (such as picking a migration target and moving the workload) run entirely inside one write
 * lock acquisition, so two agents can never both "see" the same free capacity (no lost update / TOCTOU race).
 *
 * <h2>Representation exposure</h2>
 * Nodes are private. Queries return immutable records ({@link DataCenterSnapshot}, {@link Workload}) or
 * unmodifiable copies; the topology is itself immutable.
 */
public final class DataCenter {

    // ------------------------------------------------------------------ representation
    private static final class WorkloadNode {
        final String id;
        final String name;
        double cpu;
        double mem;
        boolean burst;
        int burstLeft;

        WorkloadNode(String id, String name, double cpu, double mem) {
            this.id = id; this.name = name; this.cpu = cpu; this.mem = mem;
        }

        Workload view() { return new Workload(id, name, Math.min(100, cpu), Math.min(100, mem), burst); }
    }

    private static final class ServerNode {
        final String id, rackId, zoneId;
        ServerStatus status = ServerStatus.ONLINE;
        double temp, cpu, mem, power, throttle = Thresholds.MAX_THROTTLE;
        int downtime, rebootLeft;
        long lastMigrateTick = -1000;
        final List<WorkloadNode> workloads = new ArrayList<>();

        ServerNode(String id, String rackId, String zoneId) { this.id = id; this.rackId = rackId; this.zoneId = zoneId; }
    }

    private static final class ZoneNode {
        final String id, name;
        double cooling = 45;
        boolean failed;
        int failedTicks, failureLeft;
        final List<String> rackIds = new ArrayList<>();
        final List<String> serverIds = new ArrayList<>();

        ZoneNode(String id, String name) { this.id = id; this.name = name; }
    }

    private static final class RackNode {
        final String id, zoneId;
        final List<String> serverIds = new ArrayList<>();

        RackNode(String id, String zoneId) { this.id = id; this.zoneId = zoneId; }
    }

    /** Uplinks between racks used to build the network {@link Topology}. */
    public static final List<String[]> RACK_LINKS = List.of(
            new String[]{"R1", "R2"}, new String[]{"R2", "R3"}, new String[]{"R1", "R4"}, new String[]{"R2", "R4"},
            new String[]{"R2", "R5"}, new String[]{"R3", "R5"}, new String[]{"R4", "R5"});

    private static final String[] WORKLOAD_NAMES = {"web-api", "db-replica", "batch-etl", "cache", "ml-infer", "queue",
            "search", "auth", "metrics", "video-enc", "mail", "backup"};

    private final Map<String, ServerNode> servers = new LinkedHashMap<>();
    private final Map<String, ZoneNode> zones = new LinkedHashMap<>();
    private final Map<String, RackNode> racks = new LinkedHashMap<>();
    private Topology topology;
    private long tick;
    private Random rng;
    private int burstCounter;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    private static final AtomicLong CHECK_REP_CALLS = new AtomicLong();
    private static final AtomicLong SNAPSHOTS = new AtomicLong();
    private static final AtomicLong READ_LOCKS = new AtomicLong();
    private static final AtomicLong WRITE_LOCKS = new AtomicLong();

    // ------------------------------------------------------------------ construction
    /**
     * Creates the default data center: 5 racks, 10 servers, 3 cooling zones, 30 workloads.
     *
     * @param seed seed of the pseudo random generator driving workload drift and noise (repeatable runs)
     */
    public DataCenter(long seed) {
        build(seed);
        assert checkRep();
    }

    /**
     * Resets the data center to its initial state.
     *
     * @param seed seed for the pseudo random generator
     * @post tick == 0, all servers ONLINE, all zones healthy, 30 workloads distributed
     */
    public void reinitialize(long seed) {
        writeLock();
        try {
            assert checkRep();
            build(seed);
            assert checkRep();
        } finally {
            lock.writeLock().unlock();
        }
    }

    private void build(long seed) {
        servers.clear(); zones.clear(); racks.clear();
        rng = new Random(seed);
        tick = 0;
        burstCounter = 0;
        String[] rackZone = {"A", "B", "C", "A", "B"};
        for (String z : new String[]{"A", "B", "C"}) zones.put(z, new ZoneNode(z, "Zone " + z));
        for (int r = 0; r < 5; r++) {
            RackNode rack = new RackNode("R" + (r + 1), rackZone[r]);
            racks.put(rack.id, rack);
            zones.get(rack.zoneId).rackIds.add(rack.id);
        }
        int w = 0;
        Map<String, String> serverToRack = new LinkedHashMap<>();
        for (int i = 1; i <= 10; i++) {
            RackNode rack = racks.get("R" + ((i - 1) / 2 + 1));
            ServerNode s = new ServerNode(String.format("S%02d", i), rack.id, rack.zoneId);
            for (int k = 0; k < 3; k++) {
                s.workloads.add(new WorkloadNode(String.format("W%02d", ++w), WORKLOAD_NAMES[(w - 1) % WORKLOAD_NAMES.length],
                        10 + rng.nextDouble() * 7, 8 + rng.nextDouble() * 6));
            }
            servers.put(s.id, s);
            rack.serverIds.add(s.id);
            zones.get(s.zoneId).serverIds.add(s.id);
            serverToRack.put(s.id, rack.id);
        }
        topology = Topology.of(serverToRack, RACK_LINKS, 1.0, 2.0);
        for (ServerNode s : servers.values()) {
            s.cpu = Math.min(100, demand(s));
            s.mem = Math.min(100, 15 + sumMem(s));
            s.power = 80 + 3.4 * s.cpu;
            s.temp = Thresholds.AMBIENT_C + 0.55 * s.cpu - 0.28 * zones.get(s.zoneId).cooling;
        }
    }

    // ------------------------------------------------------------------ invariant
    private boolean checkRep() {
        CHECK_REP_CALLS.incrementAndGet();
        if (servers.isEmpty() || racks.isEmpty() || zones.isEmpty()) throw new AssertionError("RI1: empty collection");
        if (tick < 0) throw new AssertionError("RI8: tick < 0");
        Set<String> seenWorkloads = new HashSet<>();
        for (var e : servers.entrySet()) {
            ServerNode s = e.getValue();
            if (!e.getKey().equals(s.id)) throw new AssertionError("RI1: key mismatch " + s.id);
            RackNode r = racks.get(s.rackId);
            if (r == null) throw new AssertionError("RI2: unknown rack " + s.rackId);
            if (!r.zoneId.equals(s.zoneId)) throw new AssertionError("RI2: zone mismatch for " + s.id);
            if (!r.serverIds.contains(s.id)) throw new AssertionError("RI3: rack does not list " + s.id);
            if (!zones.get(s.zoneId).serverIds.contains(s.id)) throw new AssertionError("RI3: zone does not list " + s.id);
            if (!(s.temp >= -50 && s.temp <= 200)) throw new AssertionError("RI4: temp " + s.temp);
            if (!(s.cpu >= 0 && s.cpu <= 100)) throw new AssertionError("RI4: cpu " + s.cpu);
            if (!(s.mem >= 0 && s.mem <= 100)) throw new AssertionError("RI4: mem " + s.mem);
            if (!(s.throttle >= Thresholds.MIN_THROTTLE && s.throttle <= Thresholds.MAX_THROTTLE)) throw new AssertionError("RI4: throttle " + s.throttle);
            if (s.power < 0) throw new AssertionError("RI4: power");
            if (s.status != ServerStatus.ONLINE && s.cpu != 0) throw new AssertionError("RI5: offline server with cpu " + s.id);
            for (WorkloadNode w : s.workloads) {
                if (!seenWorkloads.add(w.id)) throw new AssertionError("RI6: workload duplicated " + w.id);
            }
        }
        for (var e : racks.entrySet()) {
            if (!e.getKey().equals(e.getValue().id)) throw new AssertionError("RI1: rack key mismatch");
            if (!zones.containsKey(e.getValue().zoneId)) throw new AssertionError("RI2: unknown zone");
            for (String sid : e.getValue().serverIds) {
                ServerNode s = servers.get(sid);
                if (s == null || !s.rackId.equals(e.getKey())) throw new AssertionError("RI3: bad rack member " + sid);
            }
        }
        for (var e : zones.entrySet()) {
            ZoneNode z = e.getValue();
            if (!e.getKey().equals(z.id)) throw new AssertionError("RI1: zone key mismatch");
            if (!(z.cooling >= Thresholds.MIN_COOLING && z.cooling <= Thresholds.MAX_COOLING)) throw new AssertionError("RI7: cooling " + z.cooling);
            if (!z.failed && z.failedTicks != 0) throw new AssertionError("RI7: failedTicks on healthy zone");
        }
        return true;
    }

    /** @return true when the JVM runs with {@code -ea}, i.e. {@code assert checkRep()} calls are active */
    public static boolean assertionsEnabled() {
        boolean enabled = false;
        assert enabled = true;
        return enabled;
    }

    public static long checkRepCalls() { return CHECK_REP_CALLS.get(); }
    public static long snapshotsBuilt() { return SNAPSHOTS.get(); }
    public static long readLockCount() { return READ_LOCKS.get(); }
    public static long writeLockCount() { return WRITE_LOCKS.get(); }

    private void writeLock() { lock.writeLock().lock(); WRITE_LOCKS.incrementAndGet(); }
    private void readLock() { lock.readLock().lock(); READ_LOCKS.incrementAndGet(); }

    // ------------------------------------------------------------------ helpers (call with lock held)
    private static double demand(ServerNode s) {
        double d = 0;
        for (WorkloadNode w : s.workloads) d += w.cpu;
        return d;
    }

    private static double sumMem(ServerNode s) {
        double d = 0;
        for (WorkloadNode w : s.workloads) d += w.mem;
        return d;
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    private ServerNode server(String id) {
        ServerNode s = servers.get(id);
        if (s == null) throw new IllegalArgumentException("unknown server " + id);
        return s;
    }

    private ZoneNode zone(String id) {
        ZoneNode z = zones.get(id);
        if (z == null) throw new IllegalArgumentException("unknown zone " + id);
        return z;
    }

    private double projectedRackPower(RackNode rack, String targetId, double extraCpu) {
        double sum = 0;
        for (String sid : rack.serverIds) {
            ServerNode s = servers.get(sid);
            if (s.status != ServerStatus.ONLINE) { sum += s.power; continue; }
            double cpu = s.cpu;
            if (sid.equals(targetId)) cpu = Math.min(Math.min(100, demand(s) + extraCpu), s.throttle);
            sum += 80 + 3.4 * cpu;
        }
        return sum;
    }

    // ------------------------------------------------------------------ physics
    /**
     * Advances the environment by one tick: workload drift, burst expiry, thermal model, power model, reboot
     * countdowns, cooling repairs and hardware thermal protection.
     *
     * @return notable occurrences during the step (unmodifiable); never null
     * @post tick is incremented by exactly 1; checkRep holds
     */
    public List<SimNote> advance() {
        writeLock();
        try {
            assert checkRep();
            tick++;
            List<SimNote> notes = new ArrayList<>();
            for (ZoneNode z : zones.values()) {
                if (z.failed) {
                    z.failedTicks++;
                    if (--z.failureLeft <= 0) {
                        z.failed = false; z.failedTicks = 0; z.cooling = Math.max(z.cooling, 50);
                        notes.add(new SimNote(EventLevel.INFO, z.id, z.name + " cooling unit repaired by technician"));
                    }
                }
            }
            for (ServerNode s : servers.values()) {
                ZoneNode z = zones.get(s.zoneId);
                double coolEff = z.failed ? 0 : z.cooling;
                Iterator<WorkloadNode> it = s.workloads.iterator();
                while (it.hasNext()) {
                    WorkloadNode w = it.next();
                    if (w.burst) {
                        if (--w.burstLeft <= 0) {
                            it.remove();
                            notes.add(new SimNote(EventLevel.INFO, s.id, "Burst workload " + w.id + " finished"));
                        }
                    } else {
                        w.cpu = clamp(w.cpu + rng.nextGaussian() * 0.35, 6, 22);
                        w.mem = clamp(w.mem + rng.nextGaussian() * 0.15, 5, 16);
                    }
                }
                switch (s.status) {
                    case ONLINE -> {
                        s.cpu = Math.min(Math.min(100, demand(s)), s.throttle);
                        s.mem = clamp(15 + sumMem(s) + rng.nextGaussian() * 0.4, 0, 100);
                        s.power = 80 + 3.4 * s.cpu;
                        double target = Thresholds.AMBIENT_C + 0.55 * s.cpu - 0.28 * coolEff + (z.failed ? 24 : 0);
                        s.temp = clamp(s.temp + (target - s.temp) * 0.22 + rng.nextGaussian() * 0.2, 15, 150);
                        if (s.temp >= Thresholds.TRIP_TEMP_C) {
                            s.status = ServerStatus.FAILED; s.cpu = 0; s.mem = 0; s.power = 15; s.downtime = 0;
                            notes.add(new SimNote(EventLevel.CRITICAL, s.id,
                                    "Thermal protection tripped " + s.id + " at " + Math.round(s.temp) + "°C"));
                        }
                    }
                    case REBOOTING -> {
                        s.cpu = 0; s.mem = 5; s.power = 60;
                        s.temp = clamp(s.temp + (Thresholds.AMBIENT_C + (z.failed ? 4 : 0) - s.temp) * 0.15, 15, 150);
                        if (--s.rebootLeft <= 0) {
                            s.status = ServerStatus.ONLINE; s.throttle = Thresholds.MAX_THROTTLE; s.downtime = 0;
                            notes.add(new SimNote(EventLevel.INFO, s.id, s.id + " finished rebooting and is ONLINE"));
                        }
                    }
                    case FAILED -> {
                        s.cpu = 0; s.mem = 0; s.power = 15; s.downtime++;
                        s.temp = clamp(s.temp + (Thresholds.AMBIENT_C + (z.failed ? 4 : 0) - s.temp) * 0.15, 15, 150);
                    }
                }
            }
            assert checkRep();
            return Collections.unmodifiableList(notes);
        } finally {
            lock.writeLock().unlock();
        }
    }

    // ------------------------------------------------------------------ queries
    /**
     * @return an immutable snapshot consistent with a single instant of the simulation
     * @post the returned object is unaffected by any later mutation of this data center
     */
    public DataCenterSnapshot snapshot() {
        readLock();
        try {
            assert checkRep();
            SNAPSHOTS.incrementAndGet();
            List<TelemetryRecord> recs = new ArrayList<>();
            for (ServerNode s : servers.values()) {
                recs.add(new TelemetryRecord(tick, s.id, s.rackId, s.zoneId, s.temp, s.cpu, s.mem, s.power,
                        s.workloads.size(), s.throttle, s.downtime, s.status));
            }
            List<RackTelemetry> rackRecs = new ArrayList<>();
            for (RackNode r : racks.values()) {
                double power = 0, maxT = -50, cpu = 0;
                for (String sid : r.serverIds) {
                    ServerNode s = servers.get(sid);
                    power += s.power; maxT = Math.max(maxT, s.temp); cpu += s.cpu;
                }
                rackRecs.add(new RackTelemetry(r.id, r.zoneId, power, maxT, cpu / r.serverIds.size(), r.serverIds));
            }
            List<ZoneTelemetry> zoneRecs = new ArrayList<>();
            double total = 0;
            for (ServerNode s : servers.values()) total += s.power;
            for (ZoneNode z : zones.values()) {
                double sum = 0, maxT = Thresholds.AMBIENT_C; int n = 0;
                for (String sid : z.serverIds) {
                    ServerNode s = servers.get(sid);
                    maxT = Math.max(maxT, s.temp);
                    if (s.status == ServerStatus.ONLINE) { sum += s.temp; n++; }
                }
                double coolPower = z.failed ? 20 : 20 + z.cooling * 8;
                total += coolPower;
                zoneRecs.add(new ZoneTelemetry(z.id, z.name, z.cooling, z.failed, z.failedTicks,
                        n == 0 ? Thresholds.AMBIENT_C : sum / n, maxT, coolPower, z.rackIds, z.serverIds));
            }
            assert checkRep();
            return new DataCenterSnapshot(tick, recs, zoneRecs, rackRecs, total);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * @param serverId existing server id
     * @return immutable copies of the workloads currently on the server
     * @throws IllegalArgumentException if the server does not exist
     */
    public List<Workload> workloadsOf(String serverId) {
        readLock();
        try {
            List<Workload> out = new ArrayList<>();
            for (WorkloadNode w : server(serverId).workloads) out.add(w.view());
            return Collections.unmodifiableList(out);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** @return the current tick */
    public long tick() {
        readLock();
        try { return tick; } finally { lock.readLock().unlock(); }
    }

    /** @return the immutable topology (safe to share) */
    public Topology topology() { return topology; }

    /** @return unmodifiable list of server ids in creation order */
    public List<String> serverIds() {
        readLock();
        try { return List.copyOf(servers.keySet()); } finally { lock.readLock().unlock(); }
    }

    /** @return unmodifiable list of zone ids */
    public List<String> zoneIds() {
        readLock();
        try { return List.copyOf(zones.keySet()); } finally { lock.readLock().unlock(); }
    }

    // ------------------------------------------------------------------ validated commands
    /**
     * Sets the commanded cooling level of a zone.
     *
     * @param zoneId existing zone
     * @param level  desired level, must lie in [MIN_COOLING, MAX_COOLING]
     * @return old and new level
     * @throws IllegalArgumentException if the zone is unknown or level is outside the safe limits
     * @throws IllegalStateException    if the zone's cooling unit has failed
     * @post zone.cooling == level
     */
    public CoolingChange setCooling(String zoneId, double level) {
        writeLock();
        try {
            assert checkRep();
            ZoneNode z = zone(zoneId);
            if (!(level >= Thresholds.MIN_COOLING && level <= Thresholds.MAX_COOLING))
                throw new IllegalArgumentException("cooling " + Math.round(level) + "% outside safe limits "
                        + (int) Thresholds.MIN_COOLING + ".." + (int) Thresholds.MAX_COOLING);
            if (z.failed) throw new IllegalStateException(z.name + " cooling unit has failed");
            double old = z.cooling;
            z.cooling = level;
            assert checkRep();
            return new CoolingChange(zoneId, old, level);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Atomically changes the cooling level by {@code delta}, saturating at the safe limits.
     *
     * @param zoneId existing zone
     * @param delta  signed change in percentage points
     * @return old and new level (equal if saturated)
     * @throws IllegalArgumentException if the zone is unknown
     * @throws IllegalStateException    if the cooling unit has failed
     */
    public CoolingChange adjustCooling(String zoneId, double delta) {
        writeLock();
        try {
            assert checkRep();
            ZoneNode z = zone(zoneId);
            if (z.failed) throw new IllegalStateException(z.name + " cooling unit has failed");
            double old = z.cooling;
            z.cooling = clamp(old + delta, Thresholds.MIN_COOLING, Thresholds.MAX_COOLING);
            assert checkRep();
            return new CoolingChange(zoneId, old, z.cooling);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Caps a server's CPU utilization.
     *
     * @param serverId existing server
     * @param cap      percent in [MIN_THROTTLE, 100]
     * @return the previous cap
     * @throws IllegalArgumentException if the server is unknown or cap is out of range
     * @throws IllegalStateException    if the server is not ONLINE
     */
    public double setThrottle(String serverId, double cap) {
        writeLock();
        try {
            assert checkRep();
            ServerNode s = server(serverId);
            if (!(cap >= Thresholds.MIN_THROTTLE && cap <= Thresholds.MAX_THROTTLE))
                throw new IllegalArgumentException("throttle " + Math.round(cap) + "% outside " + (int) Thresholds.MIN_THROTTLE + ".." + 100);
            if (s.status != ServerStatus.ONLINE) throw new IllegalStateException(serverId + " is " + s.status);
            double old = s.throttle;
            s.throttle = cap;
            s.cpu = Math.min(s.cpu, cap);
            assert checkRep();
            return old;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Starts a reboot of a failed server.
     *
     * @param serverId existing server
     * @throws IllegalArgumentException if unknown
     * @throws IllegalStateException    if the server is not FAILED or has been down for fewer than MIN_DOWNTIME ticks
     * @post status == REBOOTING
     */
    public void restartServer(String serverId) {
        writeLock();
        try {
            assert checkRep();
            ServerNode s = server(serverId);
            if (s.status != ServerStatus.FAILED) throw new IllegalStateException(serverId + " is not failed");
            if (s.downtime < Thresholds.MIN_DOWNTIME_BEFORE_RESTART)
                throw new IllegalStateException(serverId + " must stay down at least " + Thresholds.MIN_DOWNTIME_BEFORE_RESTART + " ticks (safe power cycle)");
            s.status = ServerStatus.REBOOTING;
            s.rebootLeft = Thresholds.REBOOT_TICKS;
            assert checkRep();
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Restores a failed cooling unit (failover to the backup chiller loop).
     *
     * @param zoneId existing zone
     * @throws IllegalArgumentException if unknown
     * @throws IllegalStateException    if the unit is not failed
     */
    public void restoreCooling(String zoneId) {
        writeLock();
        try {
            assert checkRep();
            ZoneNode z = zone(zoneId);
            if (!z.failed) throw new IllegalStateException(z.name + " cooling is not failed");
            z.failed = false; z.failedTicks = 0; z.failureLeft = 0;
            z.cooling = Math.max(z.cooling, 50);
            assert checkRep();
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Atomically selects the best target for one workload of {@code sourceId} using the recursive topology search
     * and moves it there.
     *
     * <p>Safety rules: the source must not be REBOOTING; an ONLINE source obeys a per-server cooldown; the target must
     * be ONLINE, cooler than {@code MIGRATE_TARGET_MAX_TEMP_C}, stay below {@code MIGRATE_TARGET_MAX_CPU} after the move and keep its rack
     * below {@code RACK_POWER_LIMIT_W}.</p>
     *
     * @param sourceId existing server id
     * @return result describing the move, or a rejection reason; never null
     * @throws IllegalArgumentException if the server does not exist
     * @post if moved: the workload belongs to exactly one server (the target); total workload count unchanged
     */
    public MigrationResult migrateOne(String sourceId) {
        writeLock();
        try {
            assert checkRep();
            ServerNode src = server(sourceId);
            if (src.status == ServerStatus.REBOOTING) return MigrationResult.rejected(sourceId, sourceId + " is rebooting");
            if (src.workloads.isEmpty()) return MigrationResult.rejected(sourceId, sourceId + " has no workloads to move");
            if (src.status == ServerStatus.ONLINE && tick - src.lastMigrateTick < Thresholds.MIGRATE_COOLDOWN_TICKS)
                return MigrationResult.rejected(sourceId, "migration cooldown on " + sourceId);
            List<WorkloadNode> candidates = new ArrayList<>(src.workloads);
            candidates.sort(Comparator.comparingDouble((WorkloadNode w) -> w.cpu).reversed());
            for (WorkloadNode w : candidates.subList(0, Math.min(3, candidates.size()))) {
                Optional<Route> route = TopologyRouter.findBestRoute(topology, sourceId, Thresholds.MIGRATE_MAX_ROUTE_COST,
                        id -> {
                            ServerNode n = servers.get(id);
                            return n.status == ServerStatus.ONLINE
                                    && n.temp < Thresholds.MIGRATE_TARGET_MAX_TEMP_C
                                    && demand(n) + w.cpu <= Thresholds.MIGRATE_TARGET_MAX_CPU
                                    && projectedRackPower(racks.get(n.rackId), id, w.cpu) <= Thresholds.RACK_POWER_LIMIT_W;
                        },
                        id -> servers.get(id).temp * 0.3 + demand(servers.get(id)) * 0.2);
                if (route.isPresent()) {
                    Route r = route.get();
                    ServerNode dst = servers.get(r.target());
                    src.workloads.remove(w);
                    dst.workloads.add(w);
                    src.lastMigrateTick = tick;
                    dst.lastMigrateTick = tick;
                    assert checkRep();
                    return new MigrationResult(true, "moved " + w.name + " (" + Math.round(w.cpu) + "% cpu) " + sourceId + " → " + dst.id,
                            w.id, w.name, sourceId, dst.id, r.path(), r.cost());
                }
            }
            return MigrationResult.rejected(sourceId, "no eligible target within route budget (all candidates too hot / full)");
        } finally {
            lock.writeLock().unlock();
        }
    }

    // ------------------------------------------------------------------ event injection (environment, not agents)
    /**
     * Instantly raises a server's temperature (simulated hot spot).
     *
     * @param serverId existing server
     * @param deltaC   temperature increase, &gt; 0
     * @throws IllegalArgumentException if unknown server or deltaC &lt;= 0
     */
    public void injectSpike(String serverId, double deltaC) {
        writeLock();
        try {
            assert checkRep();
            if (!(deltaC > 0)) throw new IllegalArgumentException("deltaC must be > 0");
            ServerNode s = server(serverId);
            s.temp = clamp(s.temp + deltaC, 15, 150);
            assert checkRep();
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Adds a temporary burst workload to a server (simulated traffic surge).
     *
     * @param serverId existing ONLINE server
     * @param cpu      burst CPU demand in (0,100]
     * @param ticks    duration in ticks, &gt;= 1
     * @return id of the created burst workload
     * @throws IllegalArgumentException on unknown server or invalid numbers
     * @throws IllegalStateException    if the server is not ONLINE
     */
    public String injectSurge(String serverId, double cpu, int ticks) {
        writeLock();
        try {
            assert checkRep();
            if (!(cpu > 0 && cpu <= 100) || ticks < 1) throw new IllegalArgumentException("invalid surge parameters");
            ServerNode s = server(serverId);
            if (s.status != ServerStatus.ONLINE) throw new IllegalStateException(serverId + " is " + s.status);
            WorkloadNode w = new WorkloadNode(String.format("B%03d", ++burstCounter), "traffic-burst", cpu, 10);
            w.burst = true; w.burstLeft = ticks;
            s.workloads.add(w);
            assert checkRep();
            return w.id;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Fails a server immediately; its workloads stay assigned (orphaned) until migrated.
     *
     * @param serverId existing server
     * @throws IllegalArgumentException if unknown
     * @throws IllegalStateException    if already FAILED
     */
    public void failServer(String serverId) {
        writeLock();
        try {
            assert checkRep();
            ServerNode s = server(serverId);
            if (s.status == ServerStatus.FAILED) throw new IllegalStateException(serverId + " already failed");
            s.status = ServerStatus.FAILED; s.cpu = 0; s.mem = 0; s.power = 15; s.downtime = 0;
            assert checkRep();
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Fails the cooling unit of a zone for a number of ticks (a technician repairs it afterwards).
     *
     * @param zoneId existing zone
     * @param ticks  repair time, &gt;= 1
     * @throws IllegalArgumentException if unknown zone or ticks &lt; 1
     * @throws IllegalStateException    if already failed
     */
    public void failCooling(String zoneId, int ticks) {
        writeLock();
        try {
            assert checkRep();
            if (ticks < 1) throw new IllegalArgumentException("ticks < 1");
            ZoneNode z = zone(zoneId);
            if (z.failed) throw new IllegalStateException(z.name + " already failed");
            z.failed = true; z.failedTicks = 0; z.failureLeft = ticks;
            assert checkRep();
        } finally {
            lock.writeLock().unlock();
        }
    }
}
