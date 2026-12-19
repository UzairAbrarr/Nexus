package com.nexus.dsl;

/** The policy script that is active when NEXUS starts. */
public final class DefaultPolicies {
    private DefaultPolicies() { }

    /** Default automation policies (also shown in the Policy Studio tab). */
    public static final String TEXT = """
            // NEXUS default automation policies
            // policy <Name> [priority N] on <server|zone|rack|datacenter>
            //     when <condition>  then <action>, <action>;

            // --- cooling ---------------------------------------------------
            policy CoolingBoost priority 10 on zone
                when maxtemp > 58 and cooling < 90
                then increase cooling by 12;

            policy CoolingEco priority 5 on zone
                when maxtemp < 40 and cooling > 30
                then decrease cooling by 5;

            policy CoolingFailover priority 40 on zone
                when status == FAILED and downtime > 3
                then restart, alert "Cooling unit failed - failing over to backup loop";

            // --- thermal protection ---------------------------------------
            policy HotServerMigrate priority 20 on server
                when temp > 66 and status == ONLINE
                then migrate workload, alert "Hot server - migrating workload";

            policy CriticalThrottle priority 30 on server
                when temp > 85 and status == ONLINE
                then throttle to 55;

            policy ReleaseThermalThrottle priority 8 on server
                when cap < 60 and temp < 50
                then unthrottle;

            // --- power -----------------------------------------------------
            policy RackPowerCap priority 15 on rack
                when power > 650
                then throttle to 70;

            policy RackPowerRelease priority 7 on rack
                when power < 560
                then unthrottle;

            // --- failure recovery ------------------------------------------
            policy EvacuateFailed priority 25 on server
                when status == FAILED
                then migrate workload;

            policy AutoRecover priority 12 on server
                when status == FAILED and downtime > 3
                then restart;
            """;
}
