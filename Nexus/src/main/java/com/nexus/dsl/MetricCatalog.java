package com.nexus.dsl;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Which metrics exist for each {@link Scope}, and whether they are numeric or textual. */
public final class MetricCatalog {
    private MetricCatalog() { }

    private static final Map<Scope, Map<String, Boolean>> METRICS = new EnumMap<>(Scope.class);

    static {
        // value = true when the metric is textual (compared with == / != against an identifier)
        METRICS.put(Scope.SERVER, mk("temp", false, "cpu", false, "mem", false, "power", false, "cap", false,
                "downtime", false, "workloads", false, "status", true));
        METRICS.put(Scope.ZONE, mk("temp", false, "maxtemp", false, "cooling", false, "power", false, "load", false,
                "downtime", false, "status", true));
        METRICS.put(Scope.RACK, mk("temp", false, "maxtemp", false, "cpu", false, "power", false, "failed", false));
        METRICS.put(Scope.DATACENTER, mk("temp", false, "maxtemp", false, "cpu", false, "power", false,
                "failed", false, "online", false));
    }

    private static Map<String, Boolean> mk(Object... kv) {
        Map<String, Boolean> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Boolean) kv[i + 1]);
        return Collections.unmodifiableMap(m);
    }

    /** @return true if {@code metric} is defined for {@code scope} */
    public static boolean isValid(Scope scope, String metric) { return METRICS.get(scope).containsKey(metric); }

    /** @return true if the metric is textual; @throws NullPointerException if the metric is not valid */
    public static boolean isText(Scope scope, String metric) { return METRICS.get(scope).get(metric); }

    /** @return names of all metrics of a scope (unmodifiable) */
    public static Set<String> metrics(Scope scope) { return METRICS.get(scope).keySet(); }
}
