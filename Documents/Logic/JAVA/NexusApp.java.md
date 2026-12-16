# NexusApp – entry point

## Purpose
Starts the simulation engine and the embedded web dashboard.

## Logic
```
main(args):
    port = 8080, seed = 42, tick = 1000 ms, paused = false, events = true, browser = true
    for each arg: --port N | --seed N | --tick MS | --paused | --no-events | --no-browser
                  unknown option -> print error, exit(2)
    engine = new SimulationEngine(seed, tick, events)
    server = new NexusServer(engine, port); server.start()
    if not paused: engine.start()
    add shutdown hook: server.close(); engine.close()
    print dashboard URL and whether assertions are ON (DataCenter.assertionsEnabled())
    if browser supported: open URL
    join forever (daemon threads do the work)
```
