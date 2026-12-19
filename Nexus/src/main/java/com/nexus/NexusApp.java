package com.nexus;

import com.nexus.model.DataCenter;
import com.nexus.sim.SimulationEngine;
import com.nexus.web.NexusServer;

import java.awt.Desktop;
import java.net.URI;

/**
 * Entry point: starts the simulation engine and the embedded web dashboard.
 *
 * <pre>
 *   java -ea -jar target/nexus.jar [--port 8080] [--seed 42] [--tick 1000] [--paused] [--no-events] [--no-browser]
 * </pre>
 */
public final class NexusApp {
    private NexusApp() { }

    /** @param args command line options (see class comment) */
    public static void main(String[] args) throws Exception {
        int port = 8080;
        long seed = 42;
        long tick = 1000;
        boolean paused = false, events = true, browser = true;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--port" -> port = Integer.parseInt(args[++i]);
                case "--seed" -> seed = Long.parseLong(args[++i]);
                case "--tick" -> tick = Long.parseLong(args[++i]);
                case "--paused" -> paused = true;
                case "--no-events" -> events = false;
                case "--no-browser" -> browser = false;
                default -> { System.err.println("unknown option " + args[i]); System.exit(2); }
            }
        }
        SimulationEngine engine = new SimulationEngine(seed, tick, events);
        NexusServer server = new NexusServer(engine, port);
        server.start();
        if (!paused) engine.start();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> { server.close(); engine.close(); }));

        String url = "http://localhost:" + server.port() + "/";
        System.out.println();
        System.out.println("  NEXUS - Autonomous Data Center Cooling & Workload Management");
        System.out.println("  Dashboard : " + url);
        System.out.println("  Assertions: " + (DataCenter.assertionsEnabled() ? "ON (checkRep active)" : "OFF - start with  java -ea -jar ... to enable checkRep()"));
        System.out.println("  Press Ctrl+C to stop.");
        System.out.println();
        if (browser && Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            try { Desktop.getDesktop().browse(new URI(url)); } catch (Exception ignored) { /* user can open the URL manually */ }
        }
        Thread.currentThread().join();
    }
}
