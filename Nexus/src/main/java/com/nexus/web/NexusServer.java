package com.nexus.web;

import com.nexus.model.ActionKind;
import com.nexus.model.ActionOutcome;
import com.nexus.dsl.ParseResult;
import com.nexus.dsl.PolicyParser;
import com.nexus.sim.InjectionType;
import com.nexus.sim.SimulationEngine;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * Embedded HTTP server (JDK built-in, no framework) that serves the dashboard and a small JSON API.
 * Binds to the loopback interface only.
 */
public final class NexusServer implements AutoCloseable {
    private final SimulationEngine engine;
    private final HttpServer server;

    /**
     * @param engine simulation to expose
     * @param port   TCP port on localhost (0 = any free port)
     * @throws IOException if the port cannot be bound
     */
    public NexusServer(SimulationEngine engine, int port) throws IOException {
        this.engine = engine;
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.createContext("/", this::handleStatic);
        server.createContext("/api/state", ex -> json(ex, 200, ApiState.state(engine)));
        server.createContext("/api/sim/", this::handleSim);
        server.createContext("/api/inject", this::handleInject);
        server.createContext("/api/command", this::handleCommand);
        server.createContext("/api/policy", this::handlePolicy);
        server.setExecutor(Executors.newFixedThreadPool(6, r -> {
            Thread t = new Thread(r, "nexus-http");
            t.setDaemon(true);
            return t;
        }));
    }

    /** Starts accepting requests. */
    public void start() { server.start(); }

    /** @return the bound port */
    public int port() { return server.getAddress().getPort(); }

    @Override
    public void close() { server.stop(0); }

    // ------------------------------------------------------------------ helpers
    private static Map<String, String> query(HttpExchange ex) {
        Map<String, String> q = new LinkedHashMap<>();
        String raw = ex.getRequestURI().getRawQuery();
        if (raw == null) return q;
        for (String part : raw.split("&")) {
            int i = part.indexOf('=');
            String k = i < 0 ? part : part.substring(0, i);
            String v = i < 0 ? "" : part.substring(i + 1);
            q.put(URLDecoder.decode(k, StandardCharsets.UTF_8), URLDecoder.decode(v, StandardCharsets.UTF_8));
        }
        return q;
    }

    private static void send(HttpExchange ex, int code, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, body.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(body); }
    }

    private static void json(HttpExchange ex, int code, Object body) throws IOException {
        send(ex, code, "application/json; charset=utf-8", Json.write(body).getBytes(StandardCharsets.UTF_8));
    }

    private static void error(HttpExchange ex, int code, String message) throws IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", false);
        m.put("error", message);
        json(ex, code, m);
    }

    private static boolean requirePost(HttpExchange ex) throws IOException {
        if (!ex.getRequestMethod().equals("POST")) { error(ex, 405, "POST required"); return false; }
        return true;
    }

    // ------------------------------------------------------------------ handlers
    private void handleStatic(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        if (path.equals("/")) path = "/index.html";
        if (path.contains("..")) { error(ex, 400, "bad path"); return; }
        try (InputStream in = NexusServer.class.getResourceAsStream("/web" + path)) {
            if (in == null) { send(ex, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8)); return; }
            String type = path.endsWith(".html") ? "text/html; charset=utf-8"
                    : path.endsWith(".css") ? "text/css; charset=utf-8"
                    : path.endsWith(".js") ? "application/javascript; charset=utf-8"
                    : path.endsWith(".svg") ? "image/svg+xml" : "application/octet-stream";
            send(ex, 200, type, in.readAllBytes());
        }
    }

    private void handleSim(HttpExchange ex) throws IOException {
        if (!requirePost(ex)) return;
        String action = ex.getRequestURI().getPath().substring("/api/sim/".length());
        Map<String, String> q = query(ex);
        try {
            switch (action) {
                case "start" -> engine.start();
                case "pause" -> engine.pause();
                case "resume" -> engine.resume();
                case "stop" -> engine.stop();
                case "reset" -> engine.reset();
                case "step" -> { engine.pause(); engine.step(); }
                case "speed" -> engine.setTickMillis(Long.parseLong(q.getOrDefault("ms", "1000")));
                case "auto" -> engine.setAutoEvents(Boolean.parseBoolean(q.getOrDefault("on", "true")));
                case "gap" -> engine.setEventGapTicks(Integer.parseInt(q.getOrDefault("ticks", "10")));
                default -> { error(ex, 404, "unknown action " + action); return; }
            }
            Map<String, Object> ok = new LinkedHashMap<>();
            ok.put("ok", true);
            ok.put("state", engine.state());
            json(ex, 200, ok);
        } catch (RuntimeException e) {
            error(ex, 400, e.getMessage());
        }
    }

    private void handleInject(HttpExchange ex) throws IOException {
        if (!requirePost(ex)) return;
        Map<String, String> q = query(ex);
        try {
            InjectionType type = InjectionType.valueOf(q.getOrDefault("type", "SPIKE").toUpperCase());
            String msg = engine.inject(type, q.get("target"));
            Map<String, Object> ok = new LinkedHashMap<>();
            ok.put("ok", true);
            ok.put("message", msg);
            json(ex, 200, ok);
        } catch (RuntimeException e) {
            error(ex, 400, e.getMessage());
        }
    }

    private void handleCommand(HttpExchange ex) throws IOException {
        if (!requirePost(ex)) return;
        Map<String, String> q = query(ex);
        try {
            ActionKind kind = ActionKind.valueOf(q.getOrDefault("kind", "").toUpperCase());
            double amount = Double.parseDouble(q.getOrDefault("amount", "0"));
            ActionOutcome o = engine.command(kind, q.getOrDefault("target", ""), amount);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ok", o.approved());
            m.put("message", o.detail());
            json(ex, 200, m);
        } catch (RuntimeException e) {
            error(ex, 400, e.getMessage());
        }
    }

    private void handlePolicy(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        try {
            if (ex.getRequestMethod().equals("GET")) { json(ex, 200, ApiState.policy(engine)); return; }
            if (!requirePost(ex)) return;
            String text = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (path.endsWith("/validate")) {
                ParseResult r = PolicyParser.parse(text);
                json(ex, 200, ApiState.parseResult(r, false, engine));
            } else {
                ParseResult r = engine.applyPolicy(text);
                json(ex, 200, ApiState.parseResult(r, r.ok(), engine));
            }
        } catch (RuntimeException e) {
            error(ex, 500, String.valueOf(e));
        }
    }
}
