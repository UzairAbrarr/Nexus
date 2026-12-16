# NexusServer – embedded HTTP server

## Purpose
Serve the dashboard files and a JSON API using the JDK `HttpServer` (no framework). Binds to **localhost only**.

## Routes
```
/                      static files from classpath /web (index.html default; reject paths containing "..")
GET  /api/state        ApiState.state(engine)
POST /api/sim/{start|pause|resume|stop|reset|step|speed?ms|auto?on|gap?ticks}
POST /api/inject?type=&target=
POST /api/command?kind=&target=&amount=     -> {ok, message}
GET  /api/policy       active script + AST
POST /api/policy       apply script (body)
POST /api/policy/validate   parse only
```
Executor: fixed pool of 6 daemon threads "nexus-http". Errors → JSON `{ok:false, error}` with 400/404/405/500.
Responses carry `Cache-Control: no-store`.
