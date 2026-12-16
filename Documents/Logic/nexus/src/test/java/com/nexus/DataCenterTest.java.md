# DataCenterTest – ADT tests (16)

## Partitions / cases
- Initial model (5/10/3/30); assertions enabled check.
- RI over many random steps and commands (white-box).
- **Rep exposure:** try to modify every returned collection → UnsupportedOperationException, ADT unchanged.
- Snapshot frozen after later mutation.
- **BVA cooling:** 10 and 100 accepted; 9.99 and 100.01 rejected; unknown zone rejected.
- Failed cooling unit rejects commands until restored; loss of cooling heats the zone.
- **BVA throttle** 20/100 and state check (not ONLINE).
- Migration conserves workloads (RI6); cooldown, unknown and empty sources; no target when all others hot.
- Failure → min downtime → reboot → online; thermal trip at 98 °C; burst expiry; reinitialize.
