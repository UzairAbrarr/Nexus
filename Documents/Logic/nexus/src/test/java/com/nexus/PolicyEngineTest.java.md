# PolicyEngineTest – interpreter (10)

- Healthy DC: only eco actions. Hot server: migrate + alert + more cooling. Failed server evacuated.
- OR / NOT / parentheses. Applicability filter (unthrottle only throttled, restart only failed).
- Scopes: rack policy hits every rack server; datacenter policy only for the global worker.
- Alert rate limit (8 ticks). Statistics counted. Priorities carried into requests.
- Parallel zone evaluation equals sequential evaluation.
