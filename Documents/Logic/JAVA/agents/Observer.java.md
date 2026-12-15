# Observer – interface

```
List<ActionRequest> observe(DataCenterSnapshot snap, EventBus bus)
```
Look at an immutable snapshot, publish messages, optionally propose actions. Implemented by Monitoring, Power and
Recovery agents; called on the thread pool in stage 3.
