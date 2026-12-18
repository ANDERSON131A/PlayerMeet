# Example fixtures

These are **specification examples**, not a functioning config format or executable scenario runner. Implement schema and runner according to CONTRACTS, CONFIGURATION and SITL. Routes use opaque endpoint aliases; namespace/instance/location expansion belongs to validated deployment mapping. Scenario setup can override the default policies (including enabling the disabled adaptive route). scenario emit implicitly uses alpha/community and a public scope by default; the runner should define this explicitly. Rows refer to source event IDs in trace, not necessarily raw UI strings. All time values are ISO-8601 durations except named daily rollover.

Scenarios illustrate only a subset of the full matrix. Implement all T01–T36; do not treat four example scenarios as complete coverage.
